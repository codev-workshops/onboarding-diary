import { describe, it, expect, beforeAll, afterAll, afterEach } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ThemeProvider } from '@mui/material';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { setupServer } from 'msw/node';
import { http, HttpResponse } from 'msw';
import { appTheme } from '../../theme/theme';
import { AuthProvider } from '../../auth/AuthContext';
import { AppRoutes } from '../../App';
import type { UserProfile } from '../../api/types';

const unverifiedUser: UserProfile = {
  id: '33333333-3333-3333-3333-333333333333',
  email: 'una@example.com',
  name: 'Una Unverified',
  role: 'EMAIL_VERIFICATION',
  accountStatus: 'ACTIVE',
  departmentId: null,
  departmentName: null,
  managerId: null,
  managerName: null,
  startDate: null,
  version: 0,
  emailVerificationExpiresAt: '2026-12-02T10:00:00Z',
};

const pendingUser: UserProfile = { ...unverifiedUser, role: 'PENDING', emailVerificationExpiresAt: null };

function apiError(code: string, message: string, status = 400) {
  return HttpResponse.json({ error: { code, message, details: [], timestamp: '', path: '' } }, { status });
}

const requests: Array<{ path: string; body: unknown }> = [];

const server = setupServer(
  http.get('/api/auth/options', () => HttpResponse.json({ passwordResetAvailable: true })),
);

beforeAll(() => server.listen({ onUnhandledRequest: 'error' }));
afterEach(() => {
  server.resetHandlers();
  localStorage.clear();
  requests.length = 0;
});
afterAll(() => server.close());

function renderApp(path: string, user: UserProfile | null = null) {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={queryClient}>
      <ThemeProvider theme={appTheme}>
        <MemoryRouter initialEntries={[path]}>
          <AuthProvider initialUser={user} initialToken={user ? 'jwt-test' : null}>
            <AppRoutes />
          </AuthProvider>
        </MemoryRouter>
      </ThemeProvider>
    </QueryClientProvider>,
  );
}

describe('Email verification (US-41..US-43)', () => {
  it('shows the verification banner, hides security sections and resends a link from Account', async () => {
    server.use(
      http.post('/api/account/resend-verification', () => new HttpResponse(null, { status: 204 })),
    );
    const user = userEvent.setup();
    renderApp('/account', unverifiedUser);

    expect(await screen.findByText(/check your email/i)).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Change Password' })).not.toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Session Security' })).not.toBeInTheDocument();
    expect(screen.queryByText('Task Log')).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Resend verification email' }));
    expect(await screen.findByText('We sent a new verification link to una@example.com.')).toBeInTheDocument();
  });

  it('sends signed-out link visitors to sign in and back to the link afterwards', async () => {
    server.use(
      http.post('/api/auth/login', () =>
        HttpResponse.json({ status: 'AUTHENTICATED', token: 'jwt-una', user: unverifiedUser }),
      ),
    );
    const user = userEvent.setup();
    renderApp('/verify-email?token=tok-1');

    expect(await screen.findByText('Sign in to your account')).toBeInTheDocument();
    await user.type(screen.getByLabelText('Email'), 'una@example.com');
    await user.type(screen.getByLabelText('Password'), 'Password123');
    await user.click(screen.getByRole('button', { name: 'Sign In' }));

    expect(await screen.findByText('Verify your email')).toBeInTheDocument();
  });

  it('confirms the password, reports a wrong password, and lands on Account as Pending', async () => {
    server.use(
      http.post('/api/account/verify-email', async ({ request }) => {
        const body = (await request.json()) as { token: string; password: string };
        requests.push({ path: 'verify', body });
        if (body.password === 'wrong') {
          return apiError('VERIFICATION_PASSWORD_INVALID', 'Incorrect password. 4 attempts left.');
        }
        return HttpResponse.json({ status: 'AUTHENTICATED', token: 'jwt-pending', user: pendingUser });
      }),
    );
    const user = userEvent.setup();
    renderApp('/verify-email?token=tok-1', unverifiedUser);

    await user.click(await screen.findByRole('button', { name: /verify email/i }));
    expect(await screen.findByText('Password is required')).toBeInTheDocument();

    await user.type(screen.getByLabelText('Password'), 'wrong');
    await user.click(screen.getByRole('button', { name: /verify email/i }));
    expect(await screen.findByText(/4 attempts left/i)).toBeInTheDocument();

    await user.clear(screen.getByLabelText('Password'));
    await user.type(screen.getByLabelText('Password'), 'Password123');
    await user.click(screen.getByRole('button', { name: /verify email/i }));

    expect(await screen.findByText(/account awaiting activation/i)).toBeInTheDocument();
    expect(localStorage.getItem('onboarding_diary_jwt')).toBe('jwt-pending');
    expect(requests[requests.length - 1]?.body).toEqual({ token: 'tok-1', password: 'Password123' });
  });

  it('shows an invalid-link state with resend when the link has expired or was superseded', async () => {
    server.use(
      http.post('/api/account/verify-email', () =>
        apiError('VERIFICATION_LINK_INVALID', 'This verification link is invalid or has expired.'),
      ),
    );
    const user = userEvent.setup();
    renderApp('/verify-email?token=old', unverifiedUser);

    await user.type(await screen.findByLabelText('Password'), 'Password123');
    await user.click(screen.getByRole('button', { name: /verify email/i }));
    expect(await screen.findByText('Verification link not valid')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Resend verification email' })).toBeInTheDocument();
  });
});

describe('Verification link opened in another account', () => {
  it('offers to sign out and continue with the right account', async () => {
    server.use(http.post('/api/auth/logout', () => new HttpResponse(null, { status: 204 })));
    const user = userEvent.setup();
    renderApp('/verify-email?token=tok-9', pendingUser);

    expect(await screen.findByText('Email already verified')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Sign out and use another account' }));
    expect(await screen.findByText('Sign in to your account')).toBeInTheDocument();
    expect(localStorage.getItem('onboarding_diary_jwt')).toBeNull();
  });
});

describe('Password reset (US-49, US-50)', () => {
  it('links Forgot Password from sign-in and shows the same generic confirmation', async () => {
    server.use(
      http.post('/api/auth/password-reset/request', async ({ request }) => {
        requests.push({ path: 'request', body: await request.json() });
        return HttpResponse.json({ message: 'If an account exists for that email, we sent a reset link.' });
      }),
    );
    const user = userEvent.setup();
    renderApp('/login');

    await user.click(await screen.findByRole('link', { name: /forgot password/i }));
    expect(await screen.findByText('Reset your password')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Send reset link' }));
    expect(await screen.findByText('Email is required')).toBeInTheDocument();

    await user.type(screen.getByLabelText('Email'), 'nobody@example.com');
    await user.click(screen.getByRole('button', { name: 'Send reset link' }));
    expect(await screen.findByText(/if an account exists for that email/i)).toBeInTheDocument();
    expect(requests[0].body).toEqual({ email: 'nobody@example.com' });
  });

  it('hides Forgot Password when email is not configured', async () => {
    server.use(http.get('/api/auth/options', () => HttpResponse.json({ passwordResetAvailable: false })));
    renderApp('/login');
    expect(await screen.findByText('Sign in to your account')).toBeInTheDocument();
    await new Promise((r) => setTimeout(r, 50));
    expect(screen.queryByRole('link', { name: /forgot password/i })).not.toBeInTheDocument();
  });

  it('requires a two-factor code for enrolled accounts and confirms the new password', async () => {
    server.use(
      http.get('/api/auth/password-reset/:token', () => HttpResponse.json({ valid: true, totpRequired: true })),
      http.post('/api/auth/password-reset/confirm', async ({ request }) => {
        const body = (await request.json()) as { code?: string };
        requests.push({ path: 'confirm', body });
        if (body.code === '000000') {
          return apiError('VERIFICATION_FAILED', 'That code is invalid or has expired.');
        }
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const user = userEvent.setup();
    localStorage.setItem('onboarding_diary_jwt', 'jwt-test');
    renderApp('/reset-password?token=reset-1', pendingUser);

    expect(await screen.findByText('Choose a new password')).toBeInTheDocument();
    await user.type(screen.getByLabelText('New password'), 'NewPass123');
    await user.type(screen.getByLabelText('Confirm new password'), 'NewPass123');
    await user.type(screen.getByLabelText(/authentication code/i), '000000');
    await user.click(screen.getByRole('button', { name: 'Change password' }));
    expect(await screen.findByText(/invalid or has expired/i)).toBeInTheDocument();

    await user.clear(screen.getByLabelText(/authentication code/i));
    await user.type(screen.getByLabelText(/authentication code/i), '123456');
    await user.click(screen.getByRole('button', { name: 'Change password' }));
    expect(await screen.findByText('Password changed')).toBeInTheDocument();
    expect(localStorage.getItem('onboarding_diary_jwt')).toBeNull();
    expect(requests[requests.length - 1]?.body).toEqual({ token: 'reset-1', newPassword: 'NewPass123', code: '123456' });
  });

  it('shows the invalid-link state for used or expired reset links', async () => {
    server.use(
      http.get('/api/auth/password-reset/:token', () =>
        apiError('PASSWORD_RESET_LINK_INVALID', 'This password reset link is invalid or has expired.'),
      ),
    );
    renderApp('/reset-password?token=used');
    expect(await screen.findByText('Reset link not valid')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /request a new link/i })).toHaveAttribute('href', '/forgot-password');
  });
});

describe('Forced password change (US-52)', () => {
  it('requires a new password before any session is created', async () => {
    server.use(
      http.post('/api/auth/login', () =>
        HttpResponse.json({ status: 'PASSWORD_CHANGE_REQUIRED', challengeToken: 'ch-pw' }),
      ),
      http.post('/api/auth/login/password-change', async ({ request }) => {
        const body = (await request.json()) as { newPassword: string };
        requests.push({ path: 'change', body });
        if (body.newPassword === 'TempPass123') {
          return apiError('PASSWORD_REUSE', 'Choose a password different from the temporary one.');
        }
        return HttpResponse.json({ status: 'AUTHENTICATED', token: 'jwt-new', user: pendingUser });
      }),
    );
    const user = userEvent.setup();
    renderApp('/login');

    await user.type(await screen.findByLabelText('Email'), 'una@example.com');
    await user.type(screen.getByLabelText('Password'), 'TempPass123');
    await user.click(screen.getByRole('button', { name: 'Sign In' }));

    expect(await screen.findByText('Set a new password')).toBeInTheDocument();
    expect(localStorage.getItem('onboarding_diary_jwt')).toBeNull();
    expect(JSON.stringify(localStorage)).not.toContain('ch-pw');

    await user.type(screen.getByLabelText('New password'), 'TempPass123');
    await user.type(screen.getByLabelText('Confirm new password'), 'TempPass123');
    await user.click(screen.getByRole('button', { name: 'Set password and continue' }));
    expect(await screen.findByText(/different from the temporary one/i)).toBeInTheDocument();

    await user.clear(screen.getByLabelText('New password'));
    await user.clear(screen.getByLabelText('Confirm new password'));
    await user.type(screen.getByLabelText('New password'), 'MyOwnPass123');
    await user.type(screen.getByLabelText('Confirm new password'), 'MyOwnPass123');
    await user.click(screen.getByRole('button', { name: 'Set password and continue' }));

    expect(await screen.findByText(/account awaiting activation/i)).toBeInTheDocument();
    expect(localStorage.getItem('onboarding_diary_jwt')).toBe('jwt-new');
    expect(requests[requests.length - 1]?.body).toEqual({ challengeToken: 'ch-pw', newPassword: 'MyOwnPass123' });
  });

  it('redirects to sign-in when there is no in-memory challenge', async () => {
    renderApp('/login/change-password');
    expect(await screen.findByText('Sign in to your account')).toBeInTheDocument();
  });
});
