import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { UNSAVED_CHANGES_MESSAGE } from './lib/use-unsaved-changes';
import {
  apiError,
  MANAGER,
  mockApi,
  RECRUIT,
  signedIn,
  signedOut,
  tokenFor,
} from './test/mock-api';
import { renderApp } from './test/render-app';

const mainNav = () => within(screen.getByRole('navigation', { name: 'Main' }));

describe('authentication', () => {
  it('sends anonymous visitors to login and back to the page they wanted', async () => {
    const api = mockApi({
      ...signedOut,
      'POST /auth/login': () => Response.json({ accessToken: 'access-1', user: RECRUIT }),
    });
    const router = renderApp('/profile');

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeInTheDocument();
    expect(router.state.location.search).toBe('?next=%2Fprofile');

    const user = userEvent.setup();
    await user.type(screen.getByLabelText('Email'), ' Recruit@Onboarding.local ');
    await user.type(screen.getByLabelText('Password'), 'Demo-Recruit-Pass-2026');
    await user.click(screen.getByRole('button', { name: 'Log in' }));

    expect(await screen.findByRole('heading', { name: 'Profile' })).toBeInTheDocument();
    expect(api.callsTo('POST /auth/login')[0]?.body).toEqual({
      email: 'recruit@onboarding.local',
      password: 'Demo-Recruit-Pass-2026',
    });
  });

  it('ignores an off-site ?next= after login', async () => {
    mockApi({
      ...signedOut,
      'POST /auth/login': () => Response.json({ accessToken: 'access-1', user: RECRUIT }),
    });
    const router = renderApp('/login?next=//evil.example.com');
    const user = userEvent.setup();
    await user.type(await screen.findByLabelText('Email'), RECRUIT.email);
    await user.type(screen.getByLabelText('Password'), 'Demo-Recruit-Pass-2026');
    await user.click(screen.getByRole('button', { name: 'Log in' }));

    await waitFor(() => expect(router.state.location.pathname).toBe('/dashboard'));
  });

  it('shows the API message for bad credentials and rate limiting', async () => {
    let attempts = 0;
    mockApi({
      ...signedOut,
      'POST /auth/login': () =>
        ++attempts === 1
          ? apiError(401, 'UNAUTHENTICATED', 'Invalid email or password')
          : apiError(
              429,
              'RATE_LIMITED',
              'Too many failed login attempts. Try again in 15 minutes.',
            ),
    });
    renderApp('/login');
    const user = userEvent.setup();
    await user.type(await screen.findByLabelText('Email'), RECRUIT.email);
    await user.type(screen.getByLabelText('Password'), 'wrong-password');
    await user.click(screen.getByRole('button', { name: 'Log in' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Invalid email or password');

    await user.click(screen.getByRole('button', { name: 'Log in' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Too many failed login attempts');
  });

  it('validates the sign-up form and shows a taken email inline', async () => {
    const api = mockApi({
      ...signedOut,
      'POST /auth/signup': () =>
        apiError(409, 'EMAIL_TAKEN', 'Email is already registered', [
          { field: 'email', message: 'An account with this email already exists' },
        ]),
    });
    renderApp('/signup');
    const user = userEvent.setup();
    await user.type(await screen.findByLabelText('Full name'), 'Kasun Perera');
    await user.type(screen.getByLabelText('Email'), 'kasun@example.com');
    await user.type(screen.getByLabelText('Password'), 'a-long-enough-password');
    await user.type(screen.getByLabelText('Confirm password'), 'a-different-password');
    await user.type(screen.getByLabelText('Department'), 'Finance');
    await user.click(screen.getByRole('button', { name: 'Create account' }));

    expect(await screen.findByText('Passwords do not match')).toBeInTheDocument();
    expect(api.callsTo('POST /auth/signup')).toHaveLength(0);

    await user.clear(screen.getByLabelText('Confirm password'));
    await user.type(screen.getByLabelText('Confirm password'), 'a-long-enough-password');
    await user.click(screen.getByRole('button', { name: 'Create account' }));

    expect(
      await screen.findByText('An account with this email already exists'),
    ).toBeInTheDocument();
    expect(screen.getByLabelText('Email')).toHaveAttribute('aria-invalid', 'true');
    expect(api.callsTo('POST /auth/signup')[0]?.body).not.toHaveProperty('confirmPassword');
  });

  it('logs out to a plain /login', async () => {
    const api = mockApi({
      ...signedIn(RECRUIT),
      'POST /auth/logout': () => new Response(null, { status: 204 }),
    });
    const router = renderApp('/dashboard');
    await screen.findByRole('heading', { name: 'Welcome, Nimal' });

    await userEvent.setup().click(screen.getByRole('button', { name: 'Log out' }));

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeInTheDocument();
    expect(router.state.location.search).toBe('');
    expect(api.callsTo('POST /auth/logout')).toHaveLength(1);
  });
  it('stays logged in when the logout request fails', async () => {
    mockApi({
      ...signedIn(RECRUIT),
      'POST /auth/logout': () => Promise.reject(new TypeError('Failed to fetch')),
    });
    const router = renderApp('/dashboard');
    await screen.findByRole('heading', { name: 'Welcome, Nimal' });

    await userEvent.setup().click(screen.getByRole('button', { name: 'Log out' }));

    expect(await screen.findByText(/Couldn't log out/)).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/dashboard');
    expect(screen.getByRole('button', { name: 'Log out' })).toBeEnabled();
  });
});

describe('role-based navigation', () => {
  it('restores the session and shows recruit navigation', async () => {
    mockApi(signedIn(RECRUIT));
    renderApp('/');

    expect(await screen.findByRole('heading', { name: 'Welcome, Nimal' })).toBeInTheDocument();
    for (const link of [
      'Dashboard',
      'Tasks',
      'Issues',
      'Feedback',
      'Notes',
      'Reports',
      'Profile',
    ]) {
      expect(mainNav().getByRole('link', { name: link })).toBeInTheDocument();
    }
    expect(mainNav().queryByRole('link', { name: 'Recruits' })).not.toBeInTheDocument();
    expect(mainNav().queryByRole('link', { name: 'Users' })).not.toBeInTheDocument();
  });

  it('shows manager navigation and blocks recruit-only routes', async () => {
    const router = (mockApi(signedIn(MANAGER)), renderApp('/tasks/new'));

    expect(await screen.findByRole('heading', { name: 'Access denied' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/403');
    expect(mainNav().getByRole('link', { name: 'Recruits' })).toBeInTheDocument();
    expect(mainNav().queryByRole('link', { name: 'Tasks' })).not.toBeInTheDocument();
    expect(mainNav().queryByRole('link', { name: 'Users' })).not.toBeInTheDocument();
  });
});

describe('profile and token refresh', () => {
  it('refreshes an expired access token once and retries the request', async () => {
    let refreshes = 0;
    const api = mockApi({
      'POST /auth/refresh': () => Response.json({ accessToken: tokenFor(RECRUIT, ++refreshes) }),
      'GET /me': () => Response.json({ data: RECRUIT }),
      'PATCH /me': ({ auth, body }) =>
        auth === `Bearer ${tokenFor(RECRUIT, 1)}`
          ? apiError(401, 'UNAUTHENTICATED', 'Access token is invalid or expired')
          : Response.json({ data: { ...RECRUIT, ...(body as object) } }),
    });
    renderApp('/profile');
    const user = userEvent.setup();
    const name = await screen.findByLabelText('Full name');
    await user.clear(name);
    await user.type(name, 'Nimal Fernando');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByText('Profile saved')).toBeInTheDocument();
    expect(api.callsTo('PATCH /me').map((c) => c.auth)).toEqual([
      `Bearer ${tokenFor(RECRUIT, 1)}`,
      `Bearer ${tokenFor(RECRUIT, 2)}`,
    ]);
    expect(api.callsTo('PATCH /me')[1]?.body).toEqual({ name: 'Nimal Fernando' });
  });

  it('sends the user to login when the session can no longer be refreshed', async () => {
    let refreshes = 0;
    mockApi({
      'POST /auth/refresh': () =>
        ++refreshes === 1
          ? Response.json({ accessToken: 'access-1' })
          : apiError(401, 'UNAUTHENTICATED', 'Session expired'),
      'GET /me': () => Response.json({ data: RECRUIT }),
      'PATCH /me': () => apiError(401, 'UNAUTHENTICATED', 'Access token is invalid or expired'),
    });
    const router = renderApp('/profile');
    const user = userEvent.setup();
    await user.type(await screen.findByLabelText('Department'), ' Ops');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeInTheDocument();
    expect(router.state.location.search).toBe('?next=%2Fprofile');
  });

  it('does not retry as a different user who logged in from another tab', async () => {
    let refreshes = 0;
    const api = mockApi({
      'POST /auth/refresh': () =>
        Response.json({ accessToken: tokenFor(++refreshes === 1 ? RECRUIT : MANAGER) }),
      'GET /me': () => Response.json({ data: RECRUIT }),
      'PATCH /me': () => apiError(401, 'UNAUTHENTICATED', 'Access token is invalid or expired'),
    });
    const router = renderApp('/profile');
    const user = userEvent.setup();
    await user.type(await screen.findByLabelText('Department'), ' Ops');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByRole('heading', { name: 'Log in' })).toBeInTheDocument();
    expect(router.state.location.search).toBe('?next=%2Fprofile');
    expect(api.callsTo('PATCH /me')).toHaveLength(1);
  });

  it('changes the password and uses the new access token afterwards', async () => {
    const api = mockApi({
      ...signedIn(RECRUIT),
      'POST /me/password': () => Response.json({ accessToken: 'access-after-change' }),
      'PATCH /me': () => Response.json({ data: RECRUIT }),
    });
    renderApp('/profile');
    const user = userEvent.setup();
    await user.type(await screen.findByLabelText('Current password'), 'Demo-Recruit-Pass-2026');
    await user.type(screen.getByLabelText('New password'), 'a-brand-new-password');
    await user.type(screen.getByLabelText('Confirm new password'), 'a-brand-new-password');
    await user.click(screen.getByRole('button', { name: 'Change password' }));
    expect(await screen.findByText(/other devices have been signed out/)).toBeInTheDocument();
    expect(screen.getByLabelText('Current password')).toHaveValue('');

    await user.type(screen.getByLabelText('Department'), 's');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    await waitFor(() => expect(api.callsTo('PATCH /me')).toHaveLength(1));
    expect(api.callsTo('PATCH /me')[0]?.auth).toBe('Bearer access-after-change');
  });

  it('saves other fields when the saved start date is now outside the allowed window', async () => {
    const veteran = { ...RECRUIT, startDate: '2020-01-06' };
    const api = mockApi({
      ...signedIn(veteran),
      'PATCH /me': ({ body }) => Response.json({ data: { ...veteran, ...(body as object) } }),
    });
    renderApp('/profile');
    const user = userEvent.setup();
    await user.type(await screen.findByLabelText('Department'), ' Ops');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    await waitFor(() =>
      expect(api.callsTo('PATCH /me')[0]?.body).toEqual({ department: 'Engineering Ops' }),
    );
    await waitFor(() =>
      expect(screen.getByRole('button', { name: 'Save changes' })).toBeDisabled(),
    );

    await user.clear(screen.getByLabelText('Start date'));
    await user.type(screen.getByLabelText('Start date'), '2019-01-07');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    expect(
      await screen.findByText('Must be within the last year or the next 6 months'),
    ).toBeInTheDocument();
  });

  it('shows a wrong current password on its field', async () => {
    mockApi({
      ...signedIn(RECRUIT),
      'POST /me/password': () =>
        apiError(400, 'VALIDATION_ERROR', 'Validation failed', [
          { field: 'currentPassword', message: 'Current password is incorrect' },
        ]),
    });
    renderApp('/profile');
    const user = userEvent.setup();
    await user.type(await screen.findByLabelText('Current password'), 'not-my-password');
    await user.type(screen.getByLabelText('New password'), 'a-brand-new-password');
    await user.type(screen.getByLabelText('Confirm new password'), 'a-brand-new-password');
    await user.click(screen.getByRole('button', { name: 'Change password' }));

    expect(await screen.findByText('Current password is incorrect')).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('asks before leaving a profile form with unsaved changes', async () => {
    mockApi(signedIn(RECRUIT));
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false);
    const router = renderApp('/profile');
    const user = userEvent.setup();
    await user.type(await screen.findByLabelText('Department'), ' Ops');
    await user.click(mainNav().getByRole('link', { name: 'Dashboard' }));

    expect(confirm).toHaveBeenCalledWith(UNSAVED_CHANGES_MESSAGE);
    expect(router.state.location.pathname).toBe('/profile');
  });

  it('asks before logging out with unsaved profile changes', async () => {
    const api = mockApi({
      ...signedIn(RECRUIT),
      'POST /auth/logout': () => new Response(null, { status: 204 }),
    });
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false);
    const router = renderApp('/profile');
    const user = userEvent.setup();
    await user.type(await screen.findByLabelText('Department'), ' Ops');
    await user.click(screen.getByRole('button', { name: 'Log out' }));

    expect(confirm).toHaveBeenCalledWith(UNSAVED_CHANGES_MESSAGE);
    expect(api.callsTo('POST /auth/logout')).toHaveLength(0);
    expect(router.state.location.pathname).toBe('/profile');
  });

  it('shows the not-found page for unknown routes', async () => {
    mockApi(signedOut);
    renderApp('/does-not-exist');
    expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument();
  });
});
