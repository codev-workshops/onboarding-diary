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
import type { UserProfile } from '../../api/types';
import type { AdminNotification } from '../../api/notificationsApi';

const adminProfile: UserProfile = {
  id: '00000000-0000-0000-0000-000000000001',
  email: 'admin@onboardingdiary.local',
  name: 'System Admin',
  role: 'ADMIN',
  accountStatus: 'ACTIVE',
  departmentId: null,
  departmentName: null,
  managerId: null,
  managerName: null,
  startDate: null,
  version: 0,
};

let store: AdminNotification[] = [];
const requests: string[] = [];

function seed() {
  store = [
    {
      id: 'n1',
      type: 'SMTP_CONNECTIVITY_FAILURE',
      description: 'Cannot connect to SMTP server smtp.company.com:587 (timeout)',
      createdAt: '2026-12-03T15:45:00Z',
      acknowledgedAt: null,
      acknowledgedById: null,
      acknowledgedByName: null,
    },
    {
      id: 'n2',
      type: 'EMAIL_DELIVERY_FAILURE',
      description: 'Verification email to nadia@company.com failed',
      createdAt: '2026-12-03T15:40:00Z',
      acknowledgedAt: null,
      acknowledgedById: null,
      acknowledgedByName: null,
    },
    {
      id: 'n3',
      type: 'EMAIL_DELIVERY_FAILURE',
      description: 'Password reset email to sam@company.com failed',
      createdAt: '2026-12-02T03:32:00Z',
      acknowledgedAt: '2026-12-02T04:00:00Z',
      acknowledgedById: 'a2',
      acknowledgedByName: 'Priya Nair',
    },
  ];
}

const server = setupServer(
  http.get('*/api/admin/notifications', ({ request }) => {
    const url = new URL(request.url);
    requests.push(url.search);
    const ack = url.searchParams.get('acknowledged');
    const page = Number(url.searchParams.get('page') ?? 0);
    const size = Number(url.searchParams.get('size') ?? 20);
    const filtered = store.filter((n) =>
      ack === 'false' ? !n.acknowledgedAt : ack === 'true' ? !!n.acknowledgedAt : true,
    );
    const content = filtered.slice(page * size, page * size + size);
    const totalPages = Math.ceil(filtered.length / size);
    return HttpResponse.json({
      content,
      page,
      size,
      totalElements: filtered.length,
      totalPages,
      first: page === 0,
      last: page + 1 >= totalPages,
    });
  }),
  http.post('*/api/admin/notifications/acknowledge-all', () => {
    let count = 0;
    store = store.map((n) => {
      if (n.acknowledgedAt) return n;
      count += 1;
      return { ...n, acknowledgedAt: '2026-12-03T16:00:00Z', acknowledgedById: adminProfile.id, acknowledgedByName: 'System Admin' };
    });
    return HttpResponse.json({ acknowledged: count });
  }),
  http.post('*/api/admin/notifications/:id/acknowledge', ({ params }) => {
    if (params.id === 'gone') {
      return HttpResponse.json({ error: { code: 'NOTIFICATION_NOT_FOUND', message: 'Notification not found.' } }, { status: 404 });
    }
    store = store.map((n) =>
      n.id === params.id && !n.acknowledgedAt
        ? { ...n, acknowledgedAt: '2026-12-03T16:00:00Z', acknowledgedById: adminProfile.id, acknowledgedByName: 'System Admin' }
        : n,
    );
    return HttpResponse.json(store.find((n) => n.id === params.id));
  }),
  http.delete('*/api/admin/notifications/:id', ({ params }) => {
    store = store.filter((n) => n.id !== params.id);
    return new HttpResponse(null, { status: 204 });
  }),
);

beforeAll(() => server.listen({ onUnhandledRequest: 'error' }));
afterEach(() => {
  server.resetHandlers();
  requests.length = 0;
});
afterAll(() => server.close());

function renderAt(path: string, user: UserProfile = adminProfile) {
  seed();
  return render(
    <ThemeProvider theme={appTheme}>
      <MemoryRouter initialEntries={[path]}>
        <AuthProvider initialUser={user} initialToken="fake-jwt">
          <AppRoutes />
        </AuthProvider>
      </MemoryRouter>
    </ThemeProvider>,
  );
}

// The nav renders in both the mobile and the permanent drawer.
function navBadge() {
  return screen.queryAllByLabelText(/unacknowledged$/)[0] ?? null;
}

describe('NotificationsPage (US-48)', () => {
  it('defaults to Unacknowledged with newest first and shows the nav badge count', async () => {
    renderAt('/admin/notifications');
    expect(await screen.findByText(/smtp.company.com:587/)).toBeInTheDocument();
    expect(screen.getByText(/nadia@company.com/)).toBeInTheDocument();
    expect(screen.queryByText(/sam@company.com/)).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Unacknowledged' })).toHaveAttribute('aria-pressed', 'true');
    expect(screen.getByText('SMTP connectivity')).toBeInTheDocument();
    expect(screen.getByText('Email delivery')).toBeInTheDocument();
    expect(requests.some((q) => q.includes('acknowledged=false') && q.includes('size=20'))).toBe(true);
    await waitFor(() => expect(navBadge()).toHaveAttribute('aria-label', '2 unacknowledged'));
  });

  it('All filter shows acknowledged rows with who and when', async () => {
    renderAt('/admin/notifications');
    await screen.findByText(/smtp.company.com:587/);
    await userEvent.click(screen.getByRole('button', { name: 'All' }));
    expect(await screen.findByText(/sam@company.com/)).toBeInTheDocument();
    expect(screen.getByText(/By Priya Nair/)).toBeInTheDocument();
    const ackRow = screen.getByText(/sam@company.com/).closest('tr') as HTMLElement;
    expect(within(ackRow).queryByRole('button', { name: 'Acknowledge' })).not.toBeInTheDocument();
    expect(within(ackRow).getByRole('button', { name: 'Delete' })).toBeInTheDocument();
  });

  it('Acknowledge removes the row from Unacknowledged and lowers the badge', async () => {
    renderAt('/admin/notifications');
    const row = (await screen.findByText(/smtp.company.com:587/)).closest('tr') as HTMLElement;
    await waitFor(() => expect(navBadge()).toHaveAttribute('aria-label', '2 unacknowledged'));
    await userEvent.click(within(row).getByRole('button', { name: 'Acknowledge' }));
    await waitFor(() => expect(screen.queryByText(/smtp.company.com:587/)).not.toBeInTheDocument());
    await waitFor(() => expect(navBadge()).toHaveAttribute('aria-label', '1 unacknowledged'));
  });

  it('Acknowledge all clears the list and hides the badge', async () => {
    renderAt('/admin/notifications');
    await screen.findByText(/smtp.company.com:587/);
    await userEvent.click(screen.getByRole('button', { name: 'Acknowledge all' }));
    expect(await screen.findByText('No unacknowledged notifications.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Acknowledge all' })).toBeDisabled();
    await waitFor(() => expect(navBadge()).not.toBeInTheDocument());
  });

  it('Delete asks for confirmation; Cancel keeps the notification', async () => {
    renderAt('/admin/notifications');
    const row = (await screen.findByText(/nadia@company.com/)).closest('tr') as HTMLElement;
    await userEvent.click(within(row).getByRole('button', { name: 'Delete' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText('Delete notification?')).toBeInTheDocument();
    await userEvent.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(screen.getByText(/nadia@company.com/)).toBeInTheDocument();

    await userEvent.click(within(row).getByRole('button', { name: 'Delete' }));
    await userEvent.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Delete' }));
    await waitFor(() => expect(screen.queryByText(/nadia@company.com/)).not.toBeInTheDocument());
    expect(store.map((n) => n.id)).toEqual(['n1', 'n3']);
  });

  it('shows an API error when an action fails', async () => {
    renderAt('/admin/notifications');
    await screen.findByText(/smtp.company.com:587/);
    store = [{ ...store[0], id: 'gone' }];
    await userEvent.click(screen.getByRole('button', { name: 'All' }));
    const row = (await screen.findByText(/smtp.company.com:587/)).closest('tr') as HTMLElement;
    await userEvent.click(within(row).getByRole('button', { name: 'Acknowledge' }));
    expect(await screen.findByText('Notification not found.')).toBeInTheDocument();
  });

  it('is Admin-only: Managers have no nav item and are redirected away', async () => {
    renderAt('/admin/notifications', { ...adminProfile, role: 'MANAGER' });
    await waitFor(() => expect(screen.queryByRole('heading', { name: 'Notifications' })).not.toBeInTheDocument());
    expect(screen.queryByRole('button', { name: /Notifications/ })).not.toBeInTheDocument();
    expect(requests).toHaveLength(0);
  });
});
