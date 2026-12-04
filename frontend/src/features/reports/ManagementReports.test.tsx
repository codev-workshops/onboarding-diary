import { describe, expect, it, vi, beforeEach } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { ThemeProvider } from '@mui/material';
import { appTheme } from '../../theme/theme';
import { ReportsPage } from './ReportsPage';
import { RecruitProgressSummaryPage } from './RecruitProgressSummaryPage';
import type { UserProfile } from '../../api/types';

const mockUseAuth = vi.fn();
vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => mockUseAuth(),
}));

const mockDownloadReportCsv = vi.fn().mockResolvedValue(undefined);
const mockGetRecruitProgressSummary = vi.fn();
const mockGetTeamRollup = vi.fn();
const mockGetOpenRisks = vi.fn();
const mockGetFeedbackThemes = vi.fn();

vi.mock('../../api/reportsApi', () => ({
  downloadReportCsv: (...args: unknown[]) => mockDownloadReportCsv(...args),
  getRecruitProgressSummary: (...args: unknown[]) => mockGetRecruitProgressSummary(...args),
  getTeamRollup: (...args: unknown[]) => mockGetTeamRollup(...args),
  getOpenRisks: (...args: unknown[]) => mockGetOpenRisks(...args),
  getFeedbackThemes: (...args: unknown[]) => mockGetFeedbackThemes(...args),
}));

vi.mock('../../api/adminApi', () => ({
  listDepartments: vi.fn().mockResolvedValue([{ id: 'dept-1', name: 'Engineering', active: true }]),
  listRecruits: vi.fn().mockResolvedValue([]),
  listAdminUsers: vi.fn().mockResolvedValue({ items: [] }),
}));

const managerUser: UserProfile = {
  id: 'u-mgr',
  email: 'mgr@example.com',
  name: 'Alice Manager',
  role: 'MANAGER',
  accountStatus: 'ACTIVE',
  departmentId: 'dept-1',
  departmentName: 'Engineering',
  managerId: null,
  managerName: null,
  startDate: null,
  version: 0,
};

const recruitUser: UserProfile = {
  id: 'u-rec',
  email: 'rec@example.com',
  name: 'Rohan Recruit',
  role: 'RECRUIT',
  accountStatus: 'ACTIVE',
  departmentId: 'dept-1',
  departmentName: 'Engineering',
  managerId: 'u-mgr',
  managerName: 'Alice Manager',
  startDate: '2026-10-15',
  version: 0,
};

describe('Management Reports & Progress Summary (Epic 23)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('shows Team Rollup preview for Manager with link to Progress Summary', async () => {
    mockUseAuth.mockReturnValue({ user: managerUser });
    mockGetTeamRollup.mockResolvedValue({
      dateFrom: null,
      dateTo: null,
      generatedAt: '2026-12-04T06:00:00Z',
      rows: [
        {
          recruitId: 'u-rec',
          recruitName: 'Rohan Recruit',
          recruitEmail: 'rec@example.com',
          departmentName: 'Engineering',
          managerName: 'Alice Manager',
          recruitSince: '2026-10-15',
          tasksPublished: 4,
          tasksCompleted: 3,
          completionPercent: 75,
          tasksBlocked: 1,
          tasksOverdue: 0,
          estimatedHours: 8,
          loggedHours: 6.5,
          openHighCriticalIssues: 1,
          feedbackPositive: 2,
          feedbackSuggestion: 1,
          feedbackConcern: 0,
          lastActivityDate: '2026-12-03',
        },
      ],
    });

    render(
      <ThemeProvider theme={appTheme}>
        <MemoryRouter>
          <ReportsPage />
        </MemoryRouter>
      </ThemeProvider>,
    );

    fireEvent.mouseDown(screen.getByLabelText('Report Type'));
    fireEvent.click(screen.getByRole('option', { name: 'Team / Manager Rollup' }));

    const recruitLink = await screen.findByRole('link', { name: 'Rohan Recruit' });
    expect(recruitLink).toHaveAttribute('href', '/reports/progress/u-rec');
    expect(screen.getByText('75%')).toBeInTheDocument();
  });

  it('shows Open Risks and Feedback Themes previews for Manager', async () => {
    mockUseAuth.mockReturnValue({ user: managerUser });
    mockGetOpenRisks.mockResolvedValue({
      dateFrom: null,
      dateTo: null,
      generatedAt: '2026-12-04T06:00:00Z',
      rows: [
        {
          issueId: 'iss-1',
          recruitId: 'u-rec',
          recruitName: 'Rohan Recruit',
          managerName: 'Alice Manager',
          title: 'VPN broken',
          severity: 'CRITICAL',
          status: 'OPEN',
          publishedDate: '2026-12-01',
          daysOpen: 3,
          blockedTaskCount: 1,
          blockedTaskTitles: ['Setup env'],
        },
      ],
    });
    mockGetFeedbackThemes.mockResolvedValue({
      dateFrom: null,
      dateTo: null,
      generatedAt: '2026-12-04T06:00:00Z',
      rows: [
        {
          cohort: '2026-10',
          departmentName: 'Engineering',
          recruitCount: 2,
          positiveCount: 3,
          positivePercent: 75,
          suggestionCount: 1,
          suggestionPercent: 25,
          concernCount: 0,
          concernPercent: 0,
          openCount: 2,
          closedCount: 2,
          totalFeedback: 4,
        },
      ],
    });

    render(
      <ThemeProvider theme={appTheme}>
        <MemoryRouter>
          <ReportsPage />
        </MemoryRouter>
      </ThemeProvider>,
    );

    fireEvent.mouseDown(screen.getByLabelText('Report Type'));
    fireEvent.click(screen.getByRole('option', { name: 'Open Blockers & High-Severity Issues' }));
    expect(await screen.findByText('VPN broken')).toBeInTheDocument();
    expect(screen.getByText('1: Setup env')).toBeInTheDocument();

    fireEvent.mouseDown(screen.getByLabelText('Report Type'));
    fireEvent.click(screen.getByRole('option', { name: 'Feedback Themes Summary' }));
    expect(await screen.findByText('2026-10')).toBeInTheDocument();
    expect(screen.getByText('3 (75%)')).toBeInTheDocument();
  });

  it('limits Recruit to own Progress Summary and renders RecruitProgressSummaryPage with PrintLayout', async () => {
    mockUseAuth.mockReturnValue({ user: recruitUser });
    mockGetRecruitProgressSummary.mockResolvedValue({
      recruitId: 'u-rec',
      recruitName: 'Rohan Recruit',
      recruitEmail: 'rec@example.com',
      departmentName: 'Engineering',
      managerName: 'Alice Manager',
      recruitSince: '2026-10-15',
      dateFrom: null,
      dateTo: null,
      generatedAt: '2026-12-04T06:00:00Z',
      totalTasks: 4,
      completedTasks: 2,
      completionPercent: 50,
      blockedTasks: 1,
      overdueTasks: 1,
      estimatedHours: 6.5,
      loggedHours: 3.25,
      tasksByCategory: [
        {
          categoryId: 'cat-1',
          categoryName: 'Setup',
          scope: 'Global',
          other: false,
          total: 4,
          todo: 1,
          inProgress: 0,
          blocked: 1,
          completed: 2,
          completionPercent: 50,
        },
      ],
      tasksByPriority: { HIGH: 2, MEDIUM: 1, LOW: 1 },
      issuesBySeverity: { CRITICAL: 1, HIGH: 0, MEDIUM: 0, LOW: 0 },
      issuesByStatus: { OPEN: 1, IN_PROGRESS: 0, RESOLVED: 1 },
      issuesByResolutionTime: { UNDER_1_DAY: 0, DAYS_1_3: 1, DAYS_4_7: 0, DAYS_8_PLUS: 0 },
      averageDaysToResolve: 2.5,
      resolvedIssuesCount: 1,
      feedbackByType: { POSITIVE: 2, SUGGESTION: 1, CONCERN: 0 },
      checklists: [
        {
          checklistRunId: 'run-1',
          checklistId: 'cl-1',
          checklistName: 'Engineering Basics',
          recruitId: 'u-rec',
          totalTasks: 4,
          completedTasks: 2,
          totalEstimateHours: 6.5,
          completedEstimateHours: 3.5,
          loggedHours: 3.25,
          overdueTasks: 1,
        },
      ],
    });

    const printSpy = vi.spyOn(window, 'print').mockImplementation(() => {});

    render(
      <ThemeProvider theme={appTheme}>
        <MemoryRouter initialEntries={['/reports/progress/u-rec']}>
          <Routes>
            <Route path="/reports/progress/:recruitId" element={<RecruitProgressSummaryPage />} />
          </Routes>
        </MemoryRouter>
      </ThemeProvider>,
    );

    expect(await screen.findByText(/Recruit Progress Summary — Rohan Recruit/)).toBeInTheDocument();
    expect(screen.getByText('50%')).toBeInTheDocument();
    expect(screen.getByText(/Avg\. days to resolve: 2\.5d \(1 resolved\)/)).toBeInTheDocument();
    expect(screen.getByRole('group', { name: /Issues by Status/i })).toBeInTheDocument();
    expect(screen.getByRole('group', { name: /Resolved Issues by Resolution Time/i })).toBeInTheDocument();
    expect(screen.getByRole('group', { name: /Feedback by Type/i })).toBeInTheDocument();
    expect(screen.getByText('Engineering Basics')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Export PDF' }));
    await waitFor(() => expect(printSpy).toHaveBeenCalledTimes(1));
    printSpy.mockRestore();
  });
});
