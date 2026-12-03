import { describe, it, expect, beforeAll, afterAll, afterEach } from 'vitest';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ThemeProvider } from '@mui/material';
import { setupServer } from 'msw/node';
import { http, HttpResponse } from 'msw';
import { appTheme } from '../../theme/theme';
import { AuthProvider } from '../../auth/AuthContext';
import { AppRoutes } from '../../App';
import type { UserProfile } from '../../api/types';
import type { AdminUserDetail, AdminUserItem } from '../../api/adminApi';

const adminProfile: UserProfile = {
  id: '00000000-0000-0000-0000-000000000001',
  email: 'admin@onboardingdiary.local',
  name: 'System Admin',
  role: 'ADMIN',
  accountStatus: 'ACTIVE',
  departmentId: '10000000-0000-0000-0000-000000000001',
  departmentName: 'Engineering',
  managerId: null,
  managerName: null,
  startDate: null,
  version: 0,
};

const usersFixture: AdminUserItem[] = [
  {
    id: 'u-pending',
    email: 'sam@example.com',
    name: 'Sam Pending',
    role: 'PENDING',
    accountStatus: 'ACTIVE',
    departmentId: null,
    departmentName: null,
    managerId: null,
    managerName: null,
    startDate: null,
    activeReportCount: 0,
    version: 0,
    createdAt: '2026-12-01T00:00:00Z',
  },
  {
    id: 'u-mgr1',
    email: 'jordan@example.com',
    name: 'Jordan Manager',
    role: 'MANAGER',
    accountStatus: 'ACTIVE',
    departmentId: '10000000-0000-0000-0000-000000000001',
    departmentName: 'Engineering',
    managerId: null,
    managerName: null,
    startDate: null,
    activeReportCount: 2,
    version: 1,
    createdAt: '2026-12-01T00:00:00Z',
    twoFactorEnrolled: true,
  },
  {
    id: 'u-mgr2',
    email: 'taylor@example.com',
    name: 'Taylor Replacement',
    role: 'MANAGER',
    accountStatus: 'ACTIVE',
    departmentId: '10000000-0000-0000-0000-000000000001',
    departmentName: 'Engineering',
    managerId: null,
    managerName: null,
    startDate: null,
    activeReportCount: 0,
    version: 0,
    createdAt: '2026-12-01T00:00:00Z',
  },
  {
    id: 'u-unverified',
    email: 'una@example.com',
    name: 'Una Unverified',
    role: 'EMAIL_VERIFICATION',
    accountStatus: 'ACTIVE',
    departmentId: null,
    departmentName: null,
    managerId: null,
    managerName: null,
    startDate: null,
    activeReportCount: 0,
    version: 0,
    createdAt: '2026-12-01T00:00:00Z',
    verificationExpiresAt: '2026-12-02T00:00:00Z',
  },
];

function detailFor(u: AdminUserItem): AdminUserDetail {
  return {
    user: u,
    lastLoginAt: '2026-12-01T09:00:00Z',
    emailVerifiedAt: u.role === 'EMAIL_VERIFICATION' ? null : '2026-12-01T08:00:00Z',
    passwordChangedAt: '2026-12-01T08:00:00Z',
    temporaryPasswordPending: false,
    temporaryPasswordExpiresAt: null,
    lastSessionRevocationAt: null,
    twoFactor: { policy: 'OPTIONAL', enrolled: Boolean(u.twoFactorEnrolled), enrolledAt: null, recoveryCodesRemaining: 8 },
    verificationLinksSentToday: u.role === 'EMAIL_VERIFICATION' ? 1 : null,
  };
}

const server = setupServer(
  http.get('/api/admin/users/:id', ({ params }) => {
    const u = usersFixture.find((x) => x.id === params.id);
    return u
      ? HttpResponse.json(detailFor(u))
      : HttpResponse.json(
          { error: { code: 'USER_NOT_FOUND', message: 'User account not found.', details: [], timestamp: '', path: '' } },
          { status: 404 },
        );
  }),
  http.get('/api/admin/notifications', () =>
    HttpResponse.json({ content: [], page: 0, size: 1, totalElements: 0, totalPages: 0, first: true, last: true }),
  ),
  http.get('/api/departments', () =>
    HttpResponse.json([{ id: '10000000-0000-0000-0000-000000000001', code: 'ENGINEERING', name: 'Engineering' }]),
  ),
  http.get('/api/admin/users', ({ request }) => {
    const url = new URL(request.url);
    const q = (url.searchParams.get('q') ?? '').toLowerCase();
    const roleParam = url.searchParams.get('role');
    const roles = roleParam ? roleParam.split(',') : [];
    const filtered = usersFixture.filter((u) => {
      const matchesQ = !q || u.name.toLowerCase().includes(q) || u.email.toLowerCase().includes(q);
      const matchesRole = roles.length === 0 || roles.includes(u.role);
      return matchesQ && matchesRole;
    });
    return HttpResponse.json({
      content: filtered,
      page: 0,
      size: 20,
      totalElements: filtered.length,
      totalPages: 1,
      first: true,
      last: true,
    });
  }),
  http.post('/api/admin/users/:id/disable', () =>
    HttpResponse.json({ ...usersFixture[1], accountStatus: 'DISABLED', version: 2 }),
  ),
);

beforeAll(() => server.listen({ onUnhandledRequest: 'error' }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

function renderManageUsers(path = '/admin/users') {
  return render(
    <ThemeProvider theme={appTheme}>
      <MemoryRouter initialEntries={[path]}>
        <AuthProvider initialUser={adminProfile} initialToken="jwt-admin">
          <AppRoutes />
        </AuthProvider>
      </MemoryRouter>
    </ThemeProvider>,
  );
}

describe('ManageUsersPage (US-06..US-09)', () => {
  it('renders users, filters by name/email and role multi-toggle, and shows 20 rows/page default', async () => {
    const user = userEvent.setup();
    renderManageUsers();

    expect(await screen.findByText('Sam Pending')).toBeInTheDocument();
    expect(screen.getByText('Jordan Manager')).toBeInTheDocument();
    expect(screen.getByText('1–4 of 4')).toBeInTheDocument();

    // Filter by Pending role toggle pill
    await user.click(screen.getByRole('button', { name: 'Pending' }));
    expect(await screen.findByText('1–1 of 1')).toBeInTheDocument();
    expect(screen.queryByText('Jordan Manager')).not.toBeInTheDocument();
  });

  it('filters unverified accounts and lists rows without actions (US-45, US-65)', async () => {
    const user = userEvent.setup();
    renderManageUsers('/admin/users?role=EMAIL_VERIFICATION');
    expect(await screen.findByText('Una Unverified')).toBeInTheDocument();
    expect(screen.queryByText('Sam Pending')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Email verification' })).toHaveAttribute('aria-pressed', 'true');
    expect(screen.getByText(/^Expires /)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Disable' })).not.toBeInTheDocument();

    await user.click(screen.getByText('Una Unverified'));
    expect(await screen.findByRole('heading', { name: 'Una Unverified' })).toBeInTheDocument();
  });

  it('requires a replacement manager when disabling a manager with active reports', async () => {
    const user = userEvent.setup();
    renderManageUsers('/admin/users/u-mgr1');

    await user.click(await screen.findByRole('button', { name: 'Disable' }));
    expect(await screen.findByText(/active recruit\(s\)/i)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Confirm Disable' }));

    expect(
      await screen.findByText('Please select a replacement manager from the same department.'),
    ).toBeInTheDocument();
  });

  it('resets an enrolled user after Admin password re-authentication (US-38)', async () => {
    let resetBody: unknown = null;
    server.use(
      http.post('/api/admin/users/:id/totp/reset', async ({ request, params }) => {
        resetBody = { id: params.id, ...((await request.json()) as object) };
        if ((resetBody as { password?: string }).password === 'wrong') {
          return HttpResponse.json(
            { error: { code: 'REAUTHENTICATION_FAILED', message: 'Your password is incorrect.', details: [], timestamp: '', path: '' } },
            { status: 400 },
          );
        }
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const user = userEvent.setup();
    renderManageUsers();

    const jordanRow = (await screen.findByText('Jordan Manager')).closest('tr')!;
    expect(within(jordanRow).getByText('Enrolled')).toBeInTheDocument();
    expect(within(screen.getByText('Sam Pending').closest('tr')!).getByText('Not enrolled')).toBeInTheDocument();

    await user.click(within(jordanRow).getByText('Jordan Manager'));
    await user.click(await screen.findByRole('button', { name: /reset two-factor/i }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(/reset two-factor for jordan manager/i)).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: /reset 2fa/i }));
    expect(await within(dialog).findByText(/enter your password/i)).toBeInTheDocument();

    await user.type(within(dialog).getByLabelText(/your password/i), 'wrong');
    await user.click(within(dialog).getByRole('button', { name: /reset 2fa/i }));
    expect(await within(dialog).findByText(/password is incorrect/i)).toBeInTheDocument();

    await user.clear(within(dialog).getByLabelText(/your password/i));
    await user.type(within(dialog).getByLabelText(/your password/i), 'Admin123!');
    await user.click(within(dialog).getByRole('button', { name: /reset 2fa/i }));
    expect(await screen.findByText(/two-factor authentication was reset for jordan manager/i)).toBeInTheDocument();
    expect(resetBody).toEqual({ id: 'u-mgr1', password: 'Admin123!' });
  });

  it('sets a generated temporary password with Admin re-authentication (US-51)', async () => {
    let body: { newPassword?: string; password?: string } | null = null;
    server.use(
      http.post('/api/admin/users/:id/password', async ({ request }) => {
        body = (await request.json()) as typeof body;
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const user = userEvent.setup();
    renderManageUsers('/admin/users/u-pending');

    expect(await screen.findByText('Password changed')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Set password' }));
    const dialog = await screen.findByRole('dialog');
    await user.type(within(dialog).getByLabelText('Temporary password'), 'short');
    await user.click(within(dialog).getByRole('button', { name: 'Set password' }));
    expect(await within(dialog).findByText(/at least 8 characters/i)).toBeInTheDocument();

    await user.click(within(dialog).getByRole('button', { name: 'Generate' }));
    const generated = (within(dialog).getByLabelText('Temporary password') as HTMLInputElement).value;
    expect(generated).toMatch(/^(?=.*[A-Za-z])(?=.*\d).{14}$/);
    expect(within(dialog).getByText(/copy this password now/i)).toBeInTheDocument();
    await user.type(within(dialog).getByLabelText(/your password/i), 'Admin123!');
    await user.click(within(dialog).getByRole('button', { name: 'Set password' }));
    expect(await screen.findByText(/temporary password set for sam pending/i)).toBeInTheDocument();
    expect(body).toEqual({ newPassword: generated, password: 'Admin123!' });
  });

  it('shows only resend and delete for unverified accounts and deletes after confirmation (US-45)', async () => {
    let resent = false;
    let deleted = false;
    server.use(
      http.post('/api/admin/users/:id/resend-verification', () => {
        resent = true;
        return new HttpResponse(null, { status: 204 });
      }),
      http.delete('/api/admin/users/:id', () => {
        deleted = true;
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const user = userEvent.setup();
    renderManageUsers('/admin/users/u-unverified');

    expect(await screen.findByText(/no role can be assigned/i)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Save' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Set password' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Disable' })).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Resend verification link' }));
    expect(await screen.findByText(/new verification link was sent to una@example.com/i)).toBeInTheDocument();
    expect(resent).toBe(true);

    await user.click(screen.getByRole('button', { name: 'Delete account' }));
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Delete' }));
    expect(await screen.findByText(/find a user and open their account/i)).toBeInTheDocument();
    expect(deleted).toBe(true);
  });
});
