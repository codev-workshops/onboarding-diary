import { describe, expect, it, vi, beforeEach } from 'vitest';
import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { ThemeProvider } from '@mui/material';
import { appTheme } from '../../theme/theme';
import { DashboardPage } from './DashboardPage';
import type { DashboardSummary, DashboardSystemCounters } from '../../api/dashboardApi';
import type { UserProfile } from '../../api/types';

const mockUseAuth = vi.fn();
vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => mockUseAuth(),
}));

const mockGetDashboard = vi.fn();
const mockGetDashboardTags = vi.fn().mockResolvedValue([]);
const mockGetDashboardCategories = vi.fn().mockResolvedValue({ totalTasks: 0, totalCategories: 0, items: [] });
const mockGetDashboardOverdueBuckets = vi.fn().mockResolvedValue({ totalOverdue: 0, buckets: [] });
const mockGetDashboardTrends = vi.fn().mockResolvedValue({
  granularity: 'WEEK',
  range: 'LAST_12_MONTHS',
  dateFrom: '2025-12-05',
  dateTo: '2026-12-04',
  taskCompletion: [],
  issueTrend: [],
  averageDaysToResolve: null,
  resolvedIssuesInRange: 0,
});
vi.mock('../../api/dashboardApi', () => ({
  getDashboard: (...args: unknown[]) => mockGetDashboard(...args),
  getDashboardTags: (...args: unknown[]) => mockGetDashboardTags(...args),
  getDashboardCategories: (...args: unknown[]) => mockGetDashboardCategories(...args),
  getDashboardOverdueBuckets: (...args: unknown[]) => mockGetDashboardOverdueBuckets(...args),
  getDashboardTrends: (...args: unknown[]) => mockGetDashboardTrends(...args),
}));

vi.mock('../../api/adminApi', () => ({
  listDepartments: vi.fn().mockResolvedValue([{ id: 'dept-1', name: 'Engineering' }]),
  listRecruits: vi.fn().mockResolvedValue([]),
}));

const recruitUser: UserProfile = {
  id: 'u-recruit',
  email: 'recruit@example.com',
  name: 'Rohan Recruit',
  role: 'RECRUIT',
  accountStatus: 'ACTIVE',
  departmentId: 'dept-1',
  departmentName: 'Engineering',
  managerId: 'u-mgr',
  managerName: 'Maya Manager',
  startDate: '2026-12-01',
  version: 0,
};

const summary: DashboardSummary = {
  tasks: {
    total: 3,
    completed: 1,
    completionPercent: 33,
    drafts: 1,
    blocked: 1,
    overdue: 2,
    byPriority: { HIGH: 2, MEDIUM: 1, LOW: 0 },
    blockedByPriority: { HIGH: 1, MEDIUM: 0, LOW: 0 },
  },
  issues: { total: 3, open: 2, drafts: 1, openBySeverity: { CRITICAL: 1, HIGH: 0, MEDIUM: 0, LOW: 1 } },
  feedback: { total: 1, drafts: 1 },
  notes: { total: 1, drafts: 2 },
  recentEntries: [
    {
      entryType: 'NOTE',
      id: 'note-1',
      title: 'Shared reflections',
      status: 'SHARED_WITH_MANAGER',
      entryDate: '2026-12-03',
      recruitId: 'u-recruit',
      recruitName: 'Rohan Recruit',
      updatedAt: '2026-12-03T10:00:00Z',
    },
    {
      entryType: 'TASK',
      id: 'task-1',
      title: 'Set up laptop',
      status: 'IN_PROGRESS',
      entryDate: '2026-12-02',
      recruitId: 'u-recruit',
      recruitName: 'Rohan Recruit',
      updatedAt: '2026-12-02T10:00:00Z',
    },
  ],
  system: null,
};

function withSystem(overrides: Partial<DashboardSystemCounters> = {}): DashboardSummary {
  return {
    ...summary,
    system: {
      pendingAccounts: 2,
      awaitingEmailVerification: 3,
      unacknowledgedNotifications: 5,
      smtpWarning: null,
      ...overrides,
    },
  };
}

function renderPage() {
  return render(
    <ThemeProvider theme={appTheme}>
      <MemoryRouter initialEntries={['/dashboard']}>
        <DashboardPage />
      </MemoryRouter>
    </ThemeProvider>
  );
}

describe('DashboardPage (US-23..US-25)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockGetDashboard.mockResolvedValue(summary);
  });

  it('shows recruit KPIs, completion %, breakdowns, and recent entries linking to detail pages', async () => {
    mockUseAuth.mockReturnValue({ user: recruitUser });
    renderPage();

    expect(await screen.findByText('1 of 3 completed (33%)')).toBeInTheDocument();
    expect(screen.getByLabelText('Tasks value')).toHaveTextContent('3');
    expect(screen.getByLabelText('Open Issues value')).toHaveTextContent('2');
    expect(screen.getByLabelText('Blocked value')).toHaveTextContent('1');
    expect(screen.getByLabelText('Overdue value')).toHaveTextContent('2');
    expect(screen.queryByRole('region', { name: 'System' })).not.toBeInTheDocument();
    expect(screen.getAllByText('1 draft(s)')).toHaveLength(2);
    expect(screen.getByText('Shared · 2 private')).toBeInTheDocument();
    expect(screen.getByLabelText('Tasks by Priority High')).toHaveTextContent('2');
    expect(screen.getByLabelText('Open Issues by Severity Critical')).toHaveTextContent('1');
    expect(screen.getByLabelText('Open Issues by Severity High')).toHaveTextContent('0');
    expect(
      screen.getByRole('group', { name: 'Tasks by Priority: High 2, Medium 1, Low 0' })
    ).toBeInTheDocument();
    expect(
      screen.getByRole('group', { name: 'Blocked Tasks by Priority: High 1, Medium 0, Low 0' })
    ).toBeInTheDocument();
    expect(
      screen.getByRole('group', { name: 'Open Issues by Severity: Critical 1, High 0, Medium 0, Low 1' })
    ).toBeInTheDocument();
    expect(screen.getByText('Total 3')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Shared reflections' })).toHaveAttribute('href', '/notes/note-1');
    expect(screen.getByRole('link', { name: 'Set up laptop' })).toHaveAttribute('href', '/tasks/task-1');
    expect(screen.getByText('Shared')).toBeInTheDocument();
    expect(screen.queryByText('Pending Accounts')).not.toBeInTheDocument();
    expect(screen.queryByLabelText('Recruit')).not.toBeInTheDocument();
    expect(mockGetDashboard).toHaveBeenCalledWith({ recruit_id: undefined, department_id: undefined });
  });

  it('shows manager recruit filter and recruit column without pending accounts', async () => {
    mockUseAuth.mockReturnValue({ user: { ...recruitUser, id: 'u-mgr', role: 'MANAGER' } });
    renderPage();

    expect(await screen.findByText('Published tasks')).toBeInTheDocument();
    expect(screen.getByLabelText('Recruit')).toBeInTheDocument();
    expect(screen.getByRole('columnheader', { name: 'Recruit' })).toBeInTheDocument();
    expect(screen.queryByLabelText('Department')).not.toBeInTheDocument();
    expect(screen.queryByText('Pending Accounts')).not.toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'System' })).not.toBeInTheDocument();
    expect(screen.getByLabelText('Blocked value')).toHaveTextContent('1');
  });

  it('shows the admin System row above the filters with links to the filtered lists', async () => {
    mockUseAuth.mockReturnValue({ user: { ...recruitUser, id: 'u-admin', role: 'ADMIN' } });
    mockGetDashboard.mockResolvedValue(withSystem());
    renderPage();

    expect(await screen.findByText('2 accounts are awaiting role activation.')).toBeInTheDocument();
    expect(screen.getByLabelText('Pending Accounts value')).toHaveTextContent('2');
    expect(screen.getByRole('link', { name: 'Review' })).toHaveAttribute('href', '/admin/users?role=PENDING');
    expect(screen.getByText('Pending Accounts').closest('a')).toHaveAttribute('href', '/admin/users?role=PENDING');
    expect(screen.getByLabelText('Awaiting Email Verification value')).toHaveTextContent('3');
    expect(screen.getByText('Awaiting Email Verification').closest('a')).toHaveAttribute(
      'href',
      '/admin/users?role=EMAIL_VERIFICATION',
    );
    expect(screen.getByLabelText('Unacknowledged Notifications value')).toHaveTextContent('5');
    expect(screen.getByText('Unacknowledged Notifications').closest('a')).toHaveAttribute('href', '/admin/notifications');
    expect(screen.queryByText('Email server unreachable')).not.toBeInTheDocument();
    const system = screen.getByRole('region', { name: 'System' });
    expect(within(system).getByText('Pending Accounts')).toBeInTheDocument();
    await waitFor(() => expect(screen.getByLabelText('Department')).toBeInTheDocument());
    expect(
      system.compareDocumentPosition(screen.getByLabelText('Department')) & Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();
    expect(within(system).queryByText('Tasks')).not.toBeInTheDocument();
  });

  it('shows the SMTP warning with the last check time and reason while the latest check failed', async () => {
    mockUseAuth.mockReturnValue({ user: { ...recruitUser, id: 'u-admin', role: 'ADMIN' } });
    mockGetDashboard.mockResolvedValue(
      withSystem({ smtpWarning: { lastCheckedAt: '2026-12-03T21:30:00Z', reason: 'Connection timed out' } }),
    );
    renderPage();

    expect(await screen.findByText('Email server unreachable')).toBeInTheDocument();
    expect(screen.getByText(/Last check .*Reason: Connection timed out/)).toBeInTheDocument();
  });

  it('hides the pending alert when no accounts are pending and shows server errors', async () => {
    mockUseAuth.mockReturnValue({ user: { ...recruitUser, id: 'u-admin', role: 'ADMIN' } });
    mockGetDashboard.mockResolvedValue({ ...withSystem({ pendingAccounts: 0 }), recentEntries: [] });
    const { unmount } = renderPage();
    expect(await screen.findByText('No entries yet.')).toBeInTheDocument();
    expect(screen.queryByText(/awaiting role activation\./)).not.toBeInTheDocument();
    unmount();

    mockGetDashboard.mockRejectedValue(new Error('Network down'));
    renderPage();
    expect(await screen.findByRole('alert')).toBeInTheDocument();
  });

  it('refreshes counts in the background when the window regains focus', async () => {
    mockUseAuth.mockReturnValue({ user: { ...recruitUser, id: 'u-admin', role: 'ADMIN' } });
    mockGetDashboard.mockResolvedValueOnce(withSystem({ pendingAccounts: 0 }));
    renderPage();
    expect(await screen.findByLabelText('Pending Accounts value')).toHaveTextContent('0');

    mockGetDashboard.mockResolvedValueOnce(withSystem({ pendingAccounts: 4 }));
    act(() => {
      fireEvent.focus(window);
    });
    // Previous numbers stay visible (no spinner) while refreshing.
    expect(screen.getByLabelText('Pending Accounts value')).toHaveTextContent('0');
    await waitFor(() => expect(screen.getByLabelText('Pending Accounts value')).toHaveTextContent('4'));
    expect(screen.getByText('4 accounts are awaiting role activation.')).toBeInTheDocument();
  });

  it('renders empty pie charts with zero legend counts when there is no data', async () => {
    mockUseAuth.mockReturnValue({ user: recruitUser });
    mockGetDashboard.mockResolvedValue({
      ...summary,
      tasks: {
        ...summary.tasks,
        total: 0,
        completed: 0,
        completionPercent: 0,
        byPriority: { HIGH: 0, MEDIUM: 0, LOW: 0 },
        blockedByPriority: { HIGH: 0, MEDIUM: 0, LOW: 0 },
      },
      issues: { ...summary.issues, open: 0, openBySeverity: {} },
    });
    renderPage();

    expect(await screen.findByRole('group', { name: 'Tasks by Priority: No tasks' })).toBeInTheDocument();
    expect(screen.getByRole('group', { name: 'Open Issues by Severity: No open issues' })).toBeInTheDocument();
    expect(screen.getByText('No tasks')).toBeInTheDocument();
    expect(screen.getByText('No open issues')).toBeInTheDocument();
    expect(screen.queryByText(/^Total/)).not.toBeInTheDocument();
    expect(screen.getByLabelText('Open Issues by Severity Critical')).toHaveTextContent('0');
  });
});
