import { describe, it, expect, beforeAll, afterAll, afterEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ThemeProvider } from '@mui/material';
import { setupServer } from 'msw/node';
import { http, HttpResponse } from 'msw';
import { appTheme } from '../../theme/theme';
import { AuthProvider } from '../../auth/AuthContext';
import { AppRoutes } from '../../App';
import type { UserProfile } from '../../api/types';

const pendingUser: UserProfile = {
  id: '11111111-1111-1111-1111-111111111111',
  email: 'alex@example.com',
  name: 'Alex Rivera',
  role: 'PENDING',
  accountStatus: 'ACTIVE',
  departmentId: null,
  departmentName: null,
  managerId: null,
  managerName: null,
  startDate: null,
  version: 0,
};

const recruitUser: UserProfile = {
  ...pendingUser,
  role: 'RECRUIT',
  departmentId: '10000000-0000-0000-0000-000000000001',
  departmentName: 'Engineering',
  managerId: '22222222-2222-2222-2222-222222222222',
  managerName: 'Jordan Lee',
};

const server = setupServer(
  http.get('/api/auth/options', () => HttpResponse.json({ passwordResetAvailable: true })),
  http.post('/api/auth/login', async ({ request }) => {
    const body = (await request.json()) as { email: string; password: string };
    if (body.email === 'disabled@example.com') {
      return HttpResponse.json(
        {
          error: {
            code: 'ACCOUNT_DISABLED',
            message: 'Your account has been disabled. Please contact an administrator.',
            details: [],
            timestamp: new Date().toISOString(),
            path: '/api/auth/login',
          },
        },
        { status: 403 },
      );
    }
    return HttpResponse.json({ token: 'jwt-recruit', user: recruitUser });
  }),
  http.post('/api/auth/signup', () => {
    return HttpResponse.json({ token: 'jwt-pending', user: pendingUser }, { status: 201 });
  }),
  http.patch('/api/account/me', async ({ request }) => {
    const body = (await request.json()) as { name: string; startDate: string | null; version: number };
    if (body.version === 99) {
      return HttpResponse.json(
        {
          error: {
            code: 'OPTIMISTIC_LOCK_CONFLICT',
            message: 'This record was updated elsewhere. Reload the latest version before saving.',
            details: [],
            timestamp: new Date().toISOString(),
            path: '/api/account/me',
          },
        },
        { status: 409 },
      );
    }
    return HttpResponse.json({ ...pendingUser, name: body.name, startDate: body.startDate, version: body.version + 1 });
  }),
  http.post('/api/account/change-password', () => {
    return HttpResponse.json({ token: 'jwt-rotated', user: recruitUser });
  }),
  http.post('/api/account/revoke-sessions', () => {
    return new HttpResponse(null, { status: 204 });
  }),
);

beforeAll(() => server.listen({ onUnhandledRequest: 'error' }));
afterEach(() => {
  server.resetHandlers();
  localStorage.clear();
});
afterAll(() => server.close());

function renderWithAuth(initialPath: string, initialUser: UserProfile | null = null) {
  return render(
    <ThemeProvider theme={appTheme}>
      <MemoryRouter initialEntries={[initialPath]}>
        <AuthProvider initialUser={initialUser} initialToken={initialUser ? 'jwt-test' : null}>
          <AppRoutes />
        </AuthProvider>
      </MemoryRouter>
    </ThemeProvider>,
  );
}

describe('Auth & Account flows (US-01..US-05)', () => {
  it('validates login fields and displays disabled account server error', async () => {
    const user = userEvent.setup();
    renderWithAuth('/login');

    await user.click(screen.getByRole('button', { name: 'Sign In' }));
    expect(await screen.findByText('Email is required')).toBeInTheDocument();

    await user.type(screen.getByLabelText('Email'), 'disabled@example.com');
    await user.type(screen.getByLabelText('Password'), 'Password1');
    await user.click(screen.getByRole('button', { name: 'Sign In' }));

    expect(
      await screen.findByText('Your account has been disabled. Please contact an administrator.'),
    ).toBeInTheDocument();
  });

  it('signs up a new PENDING user and lands on /account with awaiting-activation banner', async () => {
    const user = userEvent.setup();
    renderWithAuth('/signup');

    await user.type(screen.getByLabelText('Full Name'), 'Alex Rivera');
    await user.type(screen.getByLabelText('Email'), 'alex@example.com');
    await user.type(screen.getByLabelText('Password'), 'Welcome1');
    await user.type(screen.getByLabelText('Confirm Password'), 'Welcome1');
    await user.click(screen.getByRole('button', { name: 'Create Account' }));

    expect(await screen.findByText(/Account Awaiting Activation/i)).toBeInTheDocument();
  });

  it('shows optimistic-lock reload banner on 409 conflict during profile save', async () => {
    const user = userEvent.setup();
    renderWithAuth('/account', { ...pendingUser, version: 99 });

    await user.click(screen.getByRole('button', { name: 'Save Profile' }));

    expect(
      await screen.findByText(/This record was updated elsewhere/i),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Reload Latest' })).toBeInTheDocument();
  });

  it('allows changing password and revoking all sessions with confirmation', async () => {
    const user = userEvent.setup();
    renderWithAuth('/account', recruitUser);

    await user.type(screen.getByLabelText('Current Password'), 'OldPass123');
    await user.type(screen.getByLabelText('New Password'), 'NewPass456');
    await user.type(screen.getByLabelText('Confirm New Password'), 'NewPass456');
    await user.click(screen.getByRole('button', { name: 'Update Password' }));

    expect(
      await screen.findByText(/Password updated\. All older sessions have been signed out\./i),
    ).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Sign Out All Sessions' }));
    await user.click(await screen.findByRole('button', { name: 'Sign Out All' }));

    await waitFor(() => {
      expect(screen.getByText('Sign in to your account')).toBeInTheDocument();
    });
  });
});
