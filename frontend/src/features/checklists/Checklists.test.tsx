import { describe, expect, it, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { ChecklistsListPage } from './ChecklistsListPage';
import { ChecklistDetailPage } from './ChecklistDetailPage';
import { ChecklistProgressSection } from './ChecklistProgressSection';
import * as checklistsApi from '../../api/checklistsApi';
import * as adminApi from '../../api/adminApi';
import type { UserProfile } from '../../api/types';

vi.mock('../../api/checklistsApi');
vi.mock('../../api/adminApi');

const mockAdmin: UserProfile = {
  id: 'admin-1',
  email: 'admin@test.local',
  name: 'Admin User',
  role: 'ADMIN',
  accountStatus: 'ACTIVE',
  departmentId: null,
  departmentName: null,
  managerId: null,
  managerName: null,
  startDate: null,
  version: 0,
};

vi.mock('../../auth/AuthContext', () => ({
  useAuth: () => ({ user: mockAdmin }),
}));

function renderWithQuery(ui: React.ReactNode, initialEntries = ['/checklists']) {
  const qc = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={qc}>
      <MemoryRouter initialEntries={initialEntries}>{ui}</MemoryRouter>
    </QueryClientProvider>,
  );
}

describe('Onboarding Checklists UI', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(adminApi.listDepartments).mockResolvedValue([
      { id: 'dept-eng', code: 'ENG', name: 'Engineering', active: true },
      { id: 'dept-prod', code: 'PROD', name: 'Product', active: true },
    ]);
    vi.mocked(adminApi.listTaskCategories).mockResolvedValue([
      { id: 'cat-1', code: 'SETUP', name: 'Setup', active: true },
    ]);
    vi.mocked(adminApi.listRecruits).mockResolvedValue([
      {
        id: 'rec-1',
        name: 'Alice Recruit',
        email: 'alice@test.local',
        departmentId: 'dept-eng',
        departmentName: 'Engineering',
      },
    ]);
  });

  it('lists checklists and opens Duplicate dialog for Admin', async () => {
    vi.mocked(checklistsApi.listChecklists).mockResolvedValue([
      {
        id: 'cl-1',
        departmentId: 'dept-eng',
        departmentName: 'Engineering',
        name: 'Engineering Basics',
        description: 'Week 1',
        creationMode: 'AUTO',
        enabled: true,
        itemCount: 3,
        runCount: 1,
        version: 1,
        createdAt: '2026-12-01T00:00:00Z',
        updatedAt: '2026-12-01T00:00:00Z',
      },
    ]);

    renderWithQuery(<ChecklistsListPage />);
    expect(await screen.findByText('Engineering Basics')).toBeInTheDocument();
    expect(screen.getByText('AUTO')).toBeInTheDocument();

    const dupBtn = screen.getByRole('button', { name: /duplicate to department/i });
    await userEvent.click(dupBtn);
    expect(await screen.findByText('Duplicate Checklist')).toBeInTheDocument();
    expect(
      screen.getByLabelText(/create missing department categories/i),
    ).toBeInTheDocument();
  });

  it('renders checklist detail and allows manual run generation', async () => {
    vi.mocked(checklistsApi.getChecklist).mockResolvedValue({
      id: 'cl-manual',
      departmentId: 'dept-eng',
      departmentName: 'Engineering',
      name: 'Security Training',
      description: 'Mandatory',
      creationMode: 'MANUAL',
      enabled: true,
      runCount: 0,
      version: 0,
      createdAt: '2026-12-01T00:00:00Z',
      updatedAt: '2026-12-01T00:00:00Z',
      items: [
        {
          id: 'item-1',
          sortOrder: 0,
          title: 'Take quiz',
          description: 'Pass 80%',
          categoryId: 'cat-1',
          categoryName: 'Setup',
          priority: 'HIGH',
          dueInDays: 5,
          estimateHours: 1.5,
        },
      ],
    });
    vi.mocked(checklistsApi.listChecklistRuns).mockResolvedValue([]);
    vi.mocked(checklistsApi.listEligibleChecklistRecruits).mockResolvedValue([
      {
        id: 'rec-1',
        name: 'Alice Recruit',
        email: 'alice@example.com',
        departmentId: 'dept-eng',
        departmentName: 'Engineering',
      },
    ]);
    vi.mocked(checklistsApi.runChecklistManually).mockResolvedValue({
      runId: 'run-1',
      checklistId: 'cl-manual',
      checklistName: 'Security Training',
      recruitId: 'rec-1',
      recruitName: 'Alice Recruit',
      mode: 'MANUAL',
      generatedByName: 'Admin User',
      generatedAt: '2026-12-04T00:00:00Z',
      totalTasks: 1,
      completedTasks: 0,
      totalEstimateHours: 1.5,
      completedEstimateHours: 0,
      loggedHours: 0,
      overdueTasks: 0,
    });

    renderWithQuery(
      <Routes>
        <Route path="/checklists/:id" element={<ChecklistDetailPage />} />
      </Routes>,
      ['/checklists/cl-manual'],
    );

    const genBtn = await screen.findByRole('button', { name: /generate for recruit/i });
    await userEvent.click(genBtn);
    expect(await screen.findByText('Generate Checklist Tasks')).toBeInTheDocument();

    const select = screen.getByLabelText('Recruit');
    await userEvent.click(select);
    await userEvent.click(await screen.findByText(/Alice Recruit/i));
    await userEvent.click(screen.getByRole('button', { name: /^generate$/i }));

    await waitFor(() => {
      expect(checklistsApi.runChecklistManually).toHaveBeenCalledWith('cl-manual', 'rec-1');
    });
  });

  it('renders checklist progress cards with counts, estimates, logged hours and overdue chip', () => {
    renderWithQuery(
      <ChecklistProgressSection
        items={[
          {
            runId: 'run-1',
            checklistId: 'cl-1',
            checklistName: 'Engineering Basics',
            recruitId: 'rec-1',
            recruitName: 'Alice Recruit',
            mode: 'AUTO',
            generatedByName: 'Manager Eng',
            generatedAt: '2026-12-01T00:00:00Z',
            totalTasks: 4,
            completedTasks: 2,
            totalEstimateHours: 8,
            completedEstimateHours: 3.5,
            loggedHours: 4.2,
            overdueTasks: 1,
          },
        ]}
      />,
    );

    expect(screen.getByText('Engineering Basics')).toBeInTheDocument();
    expect(screen.getByText('2/4')).toBeInTheDocument();
    expect(screen.getByText('Est: 3.5/8.0h')).toBeInTheDocument();
    expect(screen.getByText('Logged: 4.2h')).toBeInTheDocument();
    expect(screen.getByText('1 overdue')).toBeInTheDocument();
  });
});
