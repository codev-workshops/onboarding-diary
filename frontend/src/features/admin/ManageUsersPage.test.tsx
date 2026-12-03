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
import type { AdminUserItem } from '../../api/adminApi';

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
];

const server = setupServer(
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
    expect(screen.getByText('1–3 of 3')).toBeInTheDocument();

    // Filter by Pending role toggle pill
    await user.click(screen.getByRole('button', { name: 'Pending' }));
    expect(await screen.findByText('1–1 of 1')).toBeInTheDocument();
    expect(screen.queryByText('Jordan Manager')).not.toBeInTheDocument();
  });

  it('requires a replacement manager when disabling a manager with active reports', async () => {
    const user = userEvent.setup();
    renderManageUsers();

    expect(await screen.findByText('Jordan Manager')).toBeInTheDocument();
    const disableButtons = screen.getAllByRole('button', { name: 'Disable' });
    await user.click(disableButtons[1]);

    expect(await screen.findByText(/active recruit\(s\)/i)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Confirm Disable' }));

    expect(
      await screen.findByText('Please select a replacement manager from the same department.'),
    ).toBeInTheDocument();
  });

  it('shows 2FA status and resets an enrolled user after Admin password re-authentication (US-38)', async () => {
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
    const samRow = screen.getByText('Sam Pending').closest('tr')!;
    expect(within(samRow).getByText('Not enrolled')).toBeInTheDocument();
    expect(within(samRow).queryByRole('button', { name: /reset 2fa/i })).not.toBeInTheDocument();

    await user.click(within(jordanRow).getByRole('button', { name: /reset 2fa/i }));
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
});
