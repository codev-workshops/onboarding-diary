import { describe, it, expect, beforeAll, afterAll, afterEach } from 'vitest';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ThemeProvider } from '@mui/material';
import { setupServer } from 'msw/node';
import { http, HttpResponse } from 'msw';
import { appTheme } from '../../theme/theme';
import { AuthProvider } from '../../auth/AuthContext';
import { AppRoutes } from '../../App';
import { getLoginChallenge, setLoginChallenge } from '../../auth/loginChallenge';
import type { UserProfile } from '../../api/types';

const codes = Array.from({ length: 10 }, (_, i) => `AAAA${i}-BBBB${i}`);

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
  twoFactor: { policy: 'OPTIONAL', enrolled: false, enrolledAt: null, recoveryCodesRemaining: 0 },
};

const enrolledUser: UserProfile = {
  ...pendingUser,
  twoFactor: { policy: 'OPTIONAL', enrolled: true, enrolledAt: '2026-11-28T10:00:00Z', recoveryCodesRemaining: 8 },
};

const setup = {
  otpauthUri: 'otpauth://totp/Onboarding-Diary:alex%40example.com?secret=JBSWY3DPEHPK3PXP&issuer=Onboarding-Diary',
  manualKey: 'JBSWY3DPEHPK3PXP',
  expiresAt: '2026-12-01T10:10:00Z',
};

function apiError(status: number, code: string, message: string) {
  return HttpResponse.json(
    { error: { code, message, details: [], timestamp: new Date().toISOString(), path: '/api' } },
    { status },
  );
}

const server = setupServer(
  http.get('/api/auth/options', () => HttpResponse.json({ passwordResetAvailable: false })),
);
const requests: Array<{ path: string; body: unknown }> = [];

beforeAll(() => server.listen({ onUnhandledRequest: 'error' }));
afterEach(() => {
  server.resetHandlers();
  localStorage.clear();
  setLoginChallenge(null);
  requests.length = 0;
});
afterAll(() => server.close());

function renderApp(path: string, initialUser: UserProfile | null = null) {
  return render(
    <ThemeProvider theme={appTheme}>
      <MemoryRouter initialEntries={[path]}>
        <AuthProvider initialUser={initialUser} initialToken={initialUser ? 'jwt-test' : null}>
          <AppRoutes />
        </AuthProvider>
      </MemoryRouter>
    </ThemeProvider>,
  );
}

async function signIn(user: ReturnType<typeof userEvent.setup>) {
  await user.type(screen.getByLabelText(/email/i), 'alex@example.com');
  await user.type(screen.getByLabelText(/^password/i), 'Welcome1');
  await user.click(screen.getByRole('button', { name: /sign in/i }));
}

describe('Two-factor sign-in (US-32, US-33)', () => {
  it('asks for a code after the password, accepts a recovery code, and warns about remaining codes', async () => {
    let verifyCalls = 0;
    server.use(
      http.post('/api/auth/login', () =>
        HttpResponse.json({ status: 'TOTP_REQUIRED', challengeToken: 'ch-1', challengeExpiresAt: '2026-12-01T10:05:00Z' }),
      ),
      http.post('/api/auth/login/verify', async ({ request }) => {
        const body = (await request.json()) as Record<string, string>;
        requests.push({ path: 'verify', body });
        verifyCalls += 1;
        if (verifyCalls === 1) {
          return apiError(401, 'TOTP_CODE_INVALID', 'The verification code is invalid or has expired.');
        }
        return HttpResponse.json({
          status: 'AUTHENTICATED',
          token: 'jwt-after-2fa',
          user: enrolledUser,
          recoveryCodesRemaining: 7,
        });
      }),
    );
    const user = userEvent.setup();
    renderApp('/login');
    await signIn(user);

    expect(await screen.findByText(/two-factor verification/i)).toBeInTheDocument();
    expect(localStorage.getItem('onboarding_diary_jwt')).toBeNull();
    expect(JSON.stringify(localStorage)).not.toContain('ch-1');

    await user.click(screen.getByRole('button', { name: /^verify$/i }));
    expect(await screen.findByText('Enter the 6-digit code.')).toBeInTheDocument();

    await user.type(screen.getByLabelText(/authentication code/i), '123456');
    await user.click(screen.getByRole('button', { name: /^verify$/i }));
    expect(await screen.findByText(/invalid or has expired/i)).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /use a recovery code/i }));
    await user.type(screen.getByLabelText(/recovery code/i), 'AAAA0-BBBB0');
    await user.click(screen.getByRole('button', { name: /^verify$/i }));

    expect(await screen.findByText(/signed in with a recovery code\. 7 recovery codes left/i)).toBeInTheDocument();
    expect(localStorage.getItem('onboarding_diary_jwt')).toBe('jwt-after-2fa');
    expect(requests[0].body).toEqual({ challengeToken: 'ch-1', code: '123456' });
    expect(requests[1].body).toEqual({ challengeToken: 'ch-1', recoveryCode: 'AAAA0-BBBB0' });
  });

  it('returns to the password step when the challenge is no longer valid', async () => {
    server.use(
      http.post('/api/auth/login', () => HttpResponse.json({ status: 'TOTP_REQUIRED', challengeToken: 'ch-2' })),
      http.post('/api/auth/login/verify', () =>
        apiError(401, 'MFA_CHALLENGE_INVALID', 'Too many incorrect codes. Please sign in again.'),
      ),
    );
    const user = userEvent.setup();
    renderApp('/login');
    await signIn(user);
    await user.type(await screen.findByLabelText(/authentication code/i), '123456');
    await user.click(screen.getByRole('button', { name: /^verify$/i }));

    expect(await screen.findByText(/too many incorrect codes/i)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /sign in/i })).toBeInTheDocument();
  });

  it('forces enrollment at /login/enroll and requires saving recovery codes before continuing', async () => {
    server.use(
      http.post('/api/auth/login', () =>
        HttpResponse.json({ status: 'ENROLLMENT_REQUIRED', challengeToken: 'ch-enroll' }),
      ),
      http.post('/api/auth/login/enrollment/start', async ({ request }) => {
        requests.push({ path: 'start', body: await request.json() });
        return HttpResponse.json(setup);
      }),
      http.post('/api/auth/login/enrollment/confirm', async ({ request }) => {
        requests.push({ path: 'confirm', body: await request.json() });
        return HttpResponse.json({ status: 'AUTHENTICATED', token: 'jwt-enrolled', user: enrolledUser, recoveryCodes: codes });
      }),
    );
    const user = userEvent.setup();
    renderApp('/login');
    await signIn(user);

    expect(await screen.findByText(/set up two-factor authentication/i)).toBeInTheDocument();
    expect(await screen.findByRole('img', { name: /authenticator qr code/i })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /enter a setup key/i }));
    expect(screen.getByTestId('totp-manual-key')).toHaveTextContent('JBSW Y3DP EHPK 3PXP');
    expect(screen.getByText(/onboarding-diary \(alex@example.com\)/i)).toBeInTheDocument();

    await user.type(screen.getByLabelText(/code from your app/i), '654321');
    await user.click(screen.getByRole('button', { name: /^verify$/i }));

    const list = await screen.findByRole('list', { name: /recovery codes/i });
    expect(within(list).getAllByRole('listitem')).toHaveLength(10);
    expect(localStorage.getItem('onboarding_diary_jwt')).toBeNull();
    const continueButton = screen.getByRole('button', { name: /continue/i });
    expect(continueButton).toBeDisabled();
    await user.click(screen.getByLabelText(/saved these codes/i));
    await user.click(continueButton);

    expect(await screen.findByText(/account & profile/i)).toBeInTheDocument();
    expect(localStorage.getItem('onboarding_diary_jwt')).toBe('jwt-enrolled');
    expect(requests.map((r) => r.body)).toEqual([
      { challengeToken: 'ch-enroll' },
      { challengeToken: 'ch-enroll', code: '654321' },
    ]);
    expect(getLoginChallenge()).toBeNull();
  });

  it('redirects /login/enroll to sign-in without an in-memory challenge', async () => {
    renderApp('/login/enroll');
    expect(await screen.findByRole('button', { name: /sign in/i })).toBeInTheDocument();
  });

  it('shows a disallowed signup domain inline on the email field', async () => {
    server.use(
      http.post('/api/auth/signup', () =>
        apiError(400, 'EMAIL_DOMAIN_NOT_ALLOWED', 'Sign-up is limited to these email domains: acme.io.'),
      ),
    );
    const user = userEvent.setup();
    renderApp('/signup');
    await user.type(screen.getByLabelText(/full name/i), 'Alex');
    await user.type(screen.getByLabelText(/^email/i), 'alex@gmail.com');
    await user.type(screen.getByLabelText(/^password/i), 'Welcome1');
    await user.type(screen.getByLabelText(/confirm password/i), 'Welcome1');
    await user.click(screen.getByRole('button', { name: /create account/i }));

    const email = screen.getByLabelText(/^email/i);
    await waitFor(() => expect(email).toHaveAttribute('aria-invalid', 'true'));
    expect(screen.getByText(/limited to these email domains: acme\.io/i)).toBeInTheDocument();
  });
});

describe('Account two-factor card (US-31, US-34..US-37)', () => {
  it('enables two-factor with QR, confirm code, and one-time recovery codes', async () => {
    server.use(
      http.post('/api/account/totp/enrollment/start', () => HttpResponse.json(setup)),
      http.post('/api/account/totp/enrollment/confirm', () =>
        HttpResponse.json({ token: 'jwt-fresh', user: enrolledUser, recoveryCodes: codes }),
      ),
      http.get('/api/account/me', () => HttpResponse.json(enrolledUser)),
    );
    const user = userEvent.setup();
    renderApp('/account', pendingUser);

    expect(screen.getByText(/protect your account with a second step/i)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: /enable two-factor authentication/i }));
    const dialog = await screen.findByRole('dialog');
    expect(await within(dialog).findByRole('img', { name: /authenticator qr code/i })).toBeInTheDocument();
    await user.type(within(dialog).getByLabelText(/code from your app/i), '111222');
    await user.click(within(dialog).getByRole('button', { name: /^verify$/i }));

    expect(await within(dialog).findByText('AAAA0-BBBB0')).toBeInTheDocument();
    expect(localStorage.getItem('onboarding_diary_jwt')).toBe('jwt-fresh');
    expect(within(dialog).getByRole('button', { name: /download \.txt/i })).toBeInTheDocument();
    expect(within(dialog).getByRole('button', { name: /done/i })).toBeDisabled();
    await user.click(within(dialog).getByLabelText(/saved these codes/i));
    await user.click(within(dialog).getByRole('button', { name: /done/i }));

    expect(await screen.findByText(/8 of 10 recovery codes left/i)).toBeInTheDocument();
  });

  it('disables turning off under MANDATORY and hides the card under NOT_AVAILABLE', async () => {
    const mandatory: UserProfile = {
      ...enrolledUser,
      twoFactor: { ...enrolledUser.twoFactor!, policy: 'MANDATORY' },
    };
    const { unmount } = renderApp('/account', mandatory);
    expect(screen.getByText(/required for your role/i)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /turn off/i })).toBeDisabled();
    unmount();

    renderApp('/account', { ...enrolledUser, twoFactor: { ...enrolledUser.twoFactor!, policy: 'NOT_AVAILABLE' } });
    expect(screen.queryByText(/two-factor authentication/i)).not.toBeInTheDocument();
    expect(screen.queryByLabelText(/authentication code/i)).not.toBeInTheDocument();
  });

  it('turns off optional two-factor after verifying a code', async () => {
    server.use(
      http.post('/api/account/totp/unenroll', async ({ request }) => {
        requests.push({ path: 'unenroll', body: await request.json() });
        return HttpResponse.json({ token: 'jwt-off', user: pendingUser });
      }),
    );
    const user = userEvent.setup();
    renderApp('/account', enrolledUser);
    await user.click(screen.getByRole('button', { name: /turn off/i }));
    const dialog = await screen.findByRole('dialog');
    await user.type(within(dialog).getByLabelText(/authentication code/i), '123 456');
    await user.click(within(dialog).getByRole('button', { name: /turn off/i }));

    expect(await screen.findByText(/two-factor authentication is off/i)).toBeInTheDocument();
    expect(requests[0].body).toEqual({ code: '123456' });
    expect(await screen.findByRole('button', { name: /enable two-factor authentication/i })).toBeInTheDocument();
  });

  it('change device verifies the current device and then confirms the new one', async () => {
    server.use(
      http.post('/api/account/totp/device-change/start', () => HttpResponse.json(setup)),
      http.post('/api/account/totp/device-change/confirm', () => HttpResponse.json({ token: 'jwt-dev', user: enrolledUser })),
    );
    const user = userEvent.setup();
    renderApp('/account', enrolledUser);
    await user.click(screen.getByRole('button', { name: /change device/i }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: /use a recovery code/i }));
    await user.type(within(dialog).getByLabelText(/recovery code/i), 'AAAA0-BBBB0');
    await user.click(within(dialog).getByRole('button', { name: /continue/i }));
    await user.type(await within(dialog).findByLabelText(/code from your app/i), '999000');
    await user.click(within(dialog).getByRole('button', { name: /^verify$/i }));

    expect(await screen.findByText(/new device is set up/i)).toBeInTheDocument();
    expect(localStorage.getItem('onboarding_diary_jwt')).toBe('jwt-dev');
  });

  it('change password requires a verification code when enrolled', async () => {
    server.use(
      http.post('/api/account/change-password', async ({ request }) => {
        const body = (await request.json()) as Record<string, string>;
        requests.push({ path: 'pw', body });
        if (body.code === '000000') {
          return apiError(400, 'VERIFICATION_FAILED', 'The verification code is invalid or has expired.');
        }
        return HttpResponse.json({ token: 'jwt-pw', user: enrolledUser });
      }),
    );
    const user = userEvent.setup();
    renderApp('/account', enrolledUser);
    await user.type(screen.getByLabelText(/current password/i), 'Welcome1');
    await user.type(screen.getByLabelText(/^new password/i), 'Welcome2');
    await user.type(screen.getByLabelText(/confirm new password/i), 'Welcome2');
    await user.click(screen.getByRole('button', { name: /update password/i }));
    expect(await screen.findByText(/enter the 6-digit code/i)).toBeInTheDocument();
    expect(requests).toHaveLength(0);

    await user.type(screen.getByLabelText(/authentication code/i), '000000');
    await user.click(screen.getByRole('button', { name: /update password/i }));
    expect(await screen.findByText(/invalid or has expired/i)).toBeInTheDocument();

    await user.clear(screen.getByLabelText(/authentication code/i));
    await user.type(screen.getByLabelText(/authentication code/i), '123456');
    await user.click(screen.getByRole('button', { name: /update password/i }));
    expect(await screen.findByText(/password updated/i)).toBeInTheDocument();
    expect(requests[1].body).toMatchObject({ currentPassword: 'Welcome1', newPassword: 'Welcome2', code: '123456' });
  });
});
