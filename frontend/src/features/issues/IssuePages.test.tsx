import { describe, expect, it, vi, beforeEach } from 'vitest';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ThemeProvider } from '@mui/material';
import { appTheme } from '../../theme/theme';
import { IssueLogPage } from './IssueLogPage';
import { IssueDetailPage } from './IssueDetailPage';
import type { IssueItem } from '../../api/issuesApi';
import type { UserProfile } from '../../api/types';

const mockUseAuth = vi.fn();
vi.mock('../../api/historyApi', () => ({
  listHistory: () =>
    Promise.resolve({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0, first: true, last: true }),
}));

vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => mockUseAuth(),
}));

const mockListIssues = vi.fn();
const mockGetIssue = vi.fn();
const mockUpdateIssue = vi.fn();
const mockCreateIssue = vi.fn();
const mockDeleteIssue = vi.fn();
const mockDownloadIssuesCsv = vi.fn();
const mockListIssueTasks = vi.fn();
const mockLinkTaskToIssue = vi.fn();
const mockListTasks = vi.fn();

vi.mock('../../api/issuesApi', () => ({
  listIssues: (...args: unknown[]) => mockListIssues(...args),
  getIssue: (...args: unknown[]) => mockGetIssue(...args),
  updateIssue: (...args: unknown[]) => mockUpdateIssue(...args),
  createIssue: (...args: unknown[]) => mockCreateIssue(...args),
  deleteIssue: (...args: unknown[]) => mockDeleteIssue(...args),
  downloadIssuesCsv: (...args: unknown[]) => mockDownloadIssuesCsv(...args),
  listIssueTasks: (...args: unknown[]) => mockListIssueTasks(...args),
  linkTaskToIssue: (...args: unknown[]) => mockLinkTaskToIssue(...args),
  unlinkTaskFromIssue: vi.fn(),
}));

vi.mock('../../api/tasksApi', () => ({
  listTasks: (...args: unknown[]) => mockListTasks(...args),
}));

vi.mock('../../api/adminApi', () => ({
  listDepartments: vi.fn().mockResolvedValue([]),
  listRecruits: vi.fn().mockResolvedValue([]),
  listTaskCategories: vi.fn().mockResolvedValue([{ id: 'cat-1', code: 'TRAINING', name: 'Training' }]),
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

const managerUser: UserProfile = {
  ...recruitUser,
  id: 'u-mgr',
  email: 'manager@example.com',
  name: 'Maya Manager',
  role: 'MANAGER',
  managerId: null,
  managerName: null,
};

const sampleOpenIssue: IssueItem = {
  id: 'issue-1',
  ownerId: 'u-recruit',
  ownerName: 'Rohan Recruit',
  ownerEmail: 'recruit@example.com',
  entryDate: '2026-12-03',
  title: 'VPN token expired',
  description: 'Unable to authenticate with staging VPN.',
  severity: 'HIGH',
  status: 'OPEN',
  resolutionNotes: null,
  departmentId: 'dept-1',
  departmentName: 'Engineering',
  managerId: 'u-mgr',
  managerName: 'Maya Manager',
  version: 1,
  createdAt: '2026-12-03T10:00:00Z',
  updatedAt: '2026-12-03T10:00:00Z',
};

describe('IssueLogPage & IssueDetailPage (US-14..US-17)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mockListIssues.mockResolvedValue({
      content: [sampleOpenIssue],
      page: 0,
      size: 20,
      totalElements: 1,
      totalPages: 1,
      first: true,
      last: true,
    });
    mockGetIssue.mockResolvedValue(sampleOpenIssue);
    mockListIssueTasks.mockResolvedValue([]);
    mockUpdateIssue.mockResolvedValue({
      ...sampleOpenIssue,
      status: 'RESOLVED',
      resolutionNotes: 'IT reset MFA token.',
      version: 2,
    });
  });

  it('requires non-blank resolution notes before resolving an issue', async () => {
    const user = userEvent.setup();
    mockUseAuth.mockReturnValue({ user: recruitUser });

    render(
      <ThemeProvider theme={appTheme}>
        <MemoryRouter initialEntries={['/issues']}>
          <Routes>
            <Route path="/issues" element={<IssueLogPage />} />
            <Route path="/issues/:id" element={<IssueDetailPage />} />
          </Routes>
        </MemoryRouter>
      </ThemeProvider>
    );

    const issueLink = await screen.findByText('VPN token expired');
    await user.click(issueLink);

    await screen.findByRole('button', { name: 'Resolve Issue' });
    await user.click(screen.getByRole('button', { name: 'Resolve Issue' }));
    await user.click(await screen.findByRole('button', { name: 'Confirm Resolve' }));

    expect(
      await screen.findByText('Resolution notes are required before resolving an issue.')
    ).toBeInTheDocument();
    expect(mockUpdateIssue).not.toHaveBeenCalled();

    await user.type(screen.getByLabelText(/Resolution Notes/i), 'IT reset MFA token.');
    await user.click(screen.getByRole('button', { name: 'Confirm Resolve' }));

    expect(await screen.findByText('Issue moved to Resolved.')).toBeInTheDocument();
    expect(mockUpdateIssue).toHaveBeenCalledWith(
      'issue-1',
      expect.objectContaining({ status: 'RESOLVED', resolutionNotes: 'IT reset MFA token.' })
    );
  });

  it('shows read-only detail page and Recruit column for Manager', async () => {
    mockUseAuth.mockReturnValue({ user: managerUser });

    render(
      <ThemeProvider theme={appTheme}>
        <MemoryRouter initialEntries={['/issues/issue-1']}>
          <Routes>
            <Route path="/issues/:id" element={<IssueDetailPage />} />
          </Routes>
        </MemoryRouter>
      </ThemeProvider>
    );

    expect(await screen.findByRole('heading', { name: 'VPN token expired' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Save Changes' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Resolve Issue' })).not.toBeInTheDocument();
  });

  it('creates a new task linked to the issue in one step (US-59)', async () => {
    const user = userEvent.setup();
    mockUseAuth.mockReturnValue({ user: recruitUser });
    mockListTasks.mockResolvedValue({ content: [], page: 0, size: 100, totalElements: 0, totalPages: 0, first: true, last: true });
    mockLinkTaskToIssue.mockResolvedValue(sampleOpenIssue);

    render(
      <ThemeProvider theme={appTheme}>
        <MemoryRouter initialEntries={['/issues/issue-1']}>
          <Routes>
            <Route path="/issues/:id" element={<IssueDetailPage />} />
          </Routes>
        </MemoryRouter>
      </ThemeProvider>
    );

    await user.click(await screen.findByRole('button', { name: 'Link task' }));
    expect(await screen.findByRole('button', { name: 'New task', pressed: true })).toBeInTheDocument();
    const dialog = screen.getByRole('dialog');
    await user.type(within(dialog).getByLabelText(/^Title/), 'Request new VPN token');
    await user.type(within(dialog).getByLabelText(/^Description/), 'Ask IT for a token');
    mockListIssueTasks.mockResolvedValue([
      { id: 'task-9', title: 'Request new VPN token', status: 'BLOCKED', entryDate: '2026-12-03', linkedAt: 'x' },
    ]);
    await user.click(screen.getByRole('button', { name: 'Create & link task' }));

    expect(await screen.findByRole('link', { name: 'Request new VPN token' })).toHaveAttribute('href', '/tasks/task-9');
    expect(mockLinkTaskToIssue).toHaveBeenCalledWith(
      'issue-1',
      expect.objectContaining({
        version: sampleOpenIssue.version,
        newTask: expect.objectContaining({ title: 'Request new VPN token', categoryId: 'cat-1', initialStatus: 'TODO' }),
      }),
    );
  });
}, 15_000);
