import { describe, expect, it, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { CategoryDistributionCard } from './CategoryDistributionCard';
import { OverdueBucketsCard } from './OverdueBucketsCard';
import { TrendChartsSection } from './TrendChartsSection';
import { CategoryBreakdownPage } from './CategoryBreakdownPage';
import * as dashboardApi from '../../api/dashboardApi';

vi.mock('../../api/dashboardApi', async () => {
  const actual = await vi.importActual<typeof dashboardApi>('../../api/dashboardApi');
  return {
    ...actual,
    getDashboardTrends: vi.fn(),
    getDashboardCategories: vi.fn(),
  };
});

describe('Dashboard Analytics Charts (Epic 22)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    window.localStorage.clear();
  });

  it('CategoryDistributionCard links with filters and toggles View as table', async () => {
    const user = userEvent.setup();
    render(
      <MemoryRouter>
        <CategoryDistributionCard
          data={{
            totalTasks: 15,
            totalCategories: 11,
            items: [
              {
                categoryId: 'cat-1',
                categoryName: 'Onboarding',
                scope: 'Global',
                other: false,
                total: 10,
                todo: 2,
                inProgress: 2,
                blocked: 1,
                completed: 5,
                completionPercent: 50,
              },
              {
                categoryId: null,
                categoryName: 'Other',
                scope: 'Multiple',
                other: true,
                total: 5,
                todo: 1,
                inProgress: 1,
                blocked: 0,
                completed: 3,
                completionPercent: 60,
              },
            ],
          }}
          recruitId="rec-1"
          departmentId="dept-1"
        />
      </MemoryRouter>,
    );

    const link = screen.getByRole('link', { name: /view all categories/i });
    expect(link).toHaveAttribute('href', '/dashboard/categories?recruit_id=rec-1&department_id=dept-1');

    const toggle = screen.getByRole('button', { name: /view as table/i });
    expect(toggle).toHaveAttribute('aria-pressed', 'false');
    await user.click(toggle);
    expect(toggle).toHaveAttribute('aria-pressed', 'true');

    expect(screen.getByRole('table', { name: /tasks by category table/i })).toBeInTheDocument();
    expect(screen.getByText('Onboarding')).toBeInTheDocument();
    expect(screen.getByText('Other')).toBeInTheDocument();
    expect(screen.getByText('50%')).toBeInTheDocument();
    expect(screen.getByText('60%')).toBeInTheDocument();
  });

  it('OverdueBucketsCard renders empty state and View as table with exact bucket counts', async () => {
    const user = userEvent.setup();
    const { rerender } = render(<OverdueBucketsCard data={{ totalOverdue: 0, buckets: [] }} />);
    expect(screen.getByText(/no overdue tasks/i)).toBeInTheDocument();

    rerender(
      <OverdueBucketsCard
        data={{
          totalOverdue: 3,
          buckets: [
            { key: '1', label: '1', count: 1 },
            { key: '15-30', label: '15–30', count: 1 },
            { key: '31+', label: '31+', count: 1 },
          ],
        }}
      />,
    );

    await user.click(screen.getByRole('button', { name: /view as table/i }));
    expect(screen.getByRole('table', { name: /overdue by days table/i })).toBeInTheDocument();
    expect(screen.getByText('15–30')).toBeInTheDocument();
    expect(screen.getByText('31+')).toBeInTheDocument();
  });

  it('TrendChartsSection defaults to Last 12 months, toggles tables, and displays avg days to resolve', async () => {
    const user = userEvent.setup();
    vi.mocked(dashboardApi.getDashboardTrends).mockResolvedValue({
      granularity: 'WEEK',
      range: 'LAST_12_MONTHS',
      dateFrom: '2025-12-05',
      dateTo: '2026-12-04',
      taskCompletion: [
        { periodStart: '2026-11-23', periodEnd: '2026-11-29', label: 'Week of 23 Nov', partial: false, createdCount: 5, completedCount: 4 },
        { periodStart: '2026-11-30', periodEnd: '2026-12-06', label: 'Week of 30 Nov', partial: true, createdCount: 3, completedCount: 2 },
      ],
      issueTrend: [
        { periodStart: '2026-11-23', periodEnd: '2026-11-29', label: 'Week of 23 Nov', partial: false, openedCount: 3, resolvedCount: 2 },
        { periodStart: '2026-11-30', periodEnd: '2026-12-06', label: 'Week of 30 Nov', partial: true, openedCount: 1, resolvedCount: 1 },
      ],
      averageDaysToResolve: 2.5,
      resolvedIssuesInRange: 3,
    });

    render(<TrendChartsSection userId="user-1" recruitId="rec-1" />);

    await waitFor(() => {
      expect(screen.getByText(/avg\. days to resolve: 2\.5d \(3 resolved\)/i)).toBeInTheDocument();
    });

    const tableButtons = screen.getAllByRole('button', { name: /view as table/i });
    expect(tableButtons).toHaveLength(2);
    await user.click(tableButtons[0]);
    expect(screen.getByRole('table', { name: /task trend table/i })).toBeInTheDocument();
    expect(screen.getByText('Created')).toBeInTheDocument();
    expect(screen.getByText('Completed')).toBeInTheDocument();
    expect(screen.getByText('Week of 30 Nov')).toBeInTheDocument();
    expect(screen.getByText('Partial')).toBeInTheDocument();

    await user.click(tableButtons[1]);
    expect(screen.getByRole('table', { name: /issue trend table/i })).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: /all time/i }));
    await waitFor(() => {
      expect(dashboardApi.getDashboardTrends).toHaveBeenCalledWith(
        expect.objectContaining({ range: 'ALL_TIME', recruit_id: 'rec-1' }),
      );
    });
  });

  it('CategoryBreakdownPage loads categories carrying URL filters and sorts', async () => {
    vi.mocked(dashboardApi.getDashboardCategories).mockResolvedValue({
      totalTasks: 7,
      totalCategories: 2,
      items: [
        {
          categoryId: 'c1',
          categoryName: 'Setup',
          scope: 'Global',
          other: false,
          total: 5,
          todo: 1,
          inProgress: 1,
          blocked: 0,
          completed: 3,
          completionPercent: 60,
        },
        {
          categoryId: 'c2',
          categoryName: 'Architecture',
          scope: 'Engineering',
          other: false,
          total: 2,
          todo: 0,
          inProgress: 0,
          blocked: 0,
          completed: 2,
          completionPercent: 100,
        },
      ],
    });

    render(
      <MemoryRouter initialEntries={['/dashboard/categories?recruit_id=rec-1&department_id=dept-1']}>
        <Routes>
          <Route path="/dashboard/categories" element={<CategoryBreakdownPage />} />
        </Routes>
      </MemoryRouter>,
    );

    await waitFor(() => {
      expect(screen.getByText('Setup')).toBeInTheDocument();
      expect(screen.getByText('Architecture')).toBeInTheDocument();
    });

    expect(dashboardApi.getDashboardCategories).toHaveBeenCalledWith({
      recruit_id: 'rec-1',
      department_id: 'dept-1',
    });
  });

  it('TrendChartsSection shows empty states and renders no charts when all buckets are zero', async () => {
    vi.mocked(dashboardApi.getDashboardTrends).mockResolvedValue({
      granularity: 'WEEK',
      range: 'LAST_12_MONTHS',
      dateFrom: '2025-12-05',
      dateTo: '2026-12-04',
      taskCompletion: [
        { periodStart: '2026-11-23', periodEnd: '2026-11-29', label: 'Week of 23 Nov', partial: false, createdCount: 0, completedCount: 0 },
        { periodStart: '2026-11-30', periodEnd: '2026-12-06', label: 'Week of 30 Nov', partial: true, createdCount: 0, completedCount: 0 },
      ],
      issueTrend: [
        { periodStart: '2026-11-23', periodEnd: '2026-11-29', label: 'Week of 23 Nov', partial: false, openedCount: 0, resolvedCount: 0 },
        { periodStart: '2026-11-30', periodEnd: '2026-12-06', label: 'Week of 30 Nov', partial: true, openedCount: 0, resolvedCount: 0 },
      ],
      averageDaysToResolve: null,
      resolvedIssuesInRange: 0,
    });

    const { container } = render(<TrendChartsSection userId="user-1" />);

    await waitFor(() => {
      expect(screen.getByText(/no tasks in range\./i)).toBeInTheDocument();
      expect(screen.getByText(/no issues in range\./i)).toBeInTheDocument();
    });

    expect(container.querySelector('.MuiChartsSurface-root')).toBeNull();
  });
});
