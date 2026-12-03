import { describe, it, expect, beforeAll, afterAll, afterEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ThemeProvider } from '@mui/material';
import { setupServer } from 'msw/node';
import { http, HttpResponse } from 'msw';
import { appTheme } from '../../theme/theme';
import { AuthProvider } from '../../auth/AuthContext';
import { AppRoutes } from '../../App';
import type { UserProfile } from '../../api/types';
import type { TaskItem } from '../../api/tasksApi';

const recruitProfile: UserProfile = {
  id: 'u-recruit',
  email: 'alex@example.com',
  name: 'Alex Recruit',
  role: 'RECRUIT',
  accountStatus: 'ACTIVE',
  departmentId: 'dept-eng',
  departmentName: 'Engineering',
  managerId: 'u-mgr',
  managerName: 'Jordan Manager',
  startDate: '2026-12-01',
  version: 0,
};

const managerProfile: UserProfile = {
  ...recruitProfile,
  id: 'u-mgr',
  email: 'jordan@example.com',
  name: 'Jordan Manager',
  role: 'MANAGER',
  managerId: null,
  managerName: null,
};

const tasksFixture: TaskItem[] = [
  {
    id: 'task-1',
    creatorId: 'u-recruit',
    creatorName: 'Alex Recruit',
    assigneeId: 'u-recruit',
    assigneeName: 'Alex Recruit',
    assigneeEmail: 'alex@example.com',
    entryDate: '2026-12-03',
    title: 'Setup local workstation',
    description: 'Install Java 17, Node 24, and verify builds.',
    categoryId: 'cat-1',
    categoryName: 'Environment Setup',
    priority: 'HIGH',
    status: 'DRAFT',
    departmentId: null,
    departmentName: null,
    managerId: null,
    managerName: null,
    version: 0,
    createdAt: '2026-12-03T00:00:00Z',
    updatedAt: '2026-12-03T00:00:00Z',
  },
  {
    id: 'task-2',
    creatorId: 'u-recruit',
    creatorName: 'Alex Recruit',
    assigneeId: 'u-recruit',
    assigneeName: 'Alex Recruit',
    assigneeEmail: 'alex@example.com',
    entryDate: '2026-12-02',
    title: 'Complete security training',
    description: 'Finish annual infosec module.',
    categoryId: 'cat-1',
    categoryName: 'Environment Setup',
    priority: 'MEDIUM',
    status: 'TODO',
    departmentId: 'dept-eng',
    departmentName: 'Engineering',
    managerId: 'u-mgr',
    managerName: 'Jordan Manager',
    version: 1,
    createdAt: '2026-12-02T00:00:00Z',
    updatedAt: '2026-12-02T00:00:00Z',
  },
];

const server = setupServer(
  http.get('/api/task-categories', () =>
    HttpResponse.json([{ id: 'cat-1', code: 'ENVIRONMENT_SETUP', name: 'Environment Setup' }]),
  ),
  http.get('/api/recruits', () =>
    HttpResponse.json([
      {
        id: 'u-recruit',
        name: 'Alex Recruit',
        email: 'alex@example.com',
        departmentId: 'dept-eng',
        departmentName: 'Engineering',
      },
    ]),
  ),
  http.get('/api/tasks', ({ request }) => {
    const url = new URL(request.url);
    const statusParam = url.searchParams.get('status');
    const statuses = statusParam ? statusParam.split(',') : [];
    const filtered = tasksFixture.filter(
      (t) => statuses.length === 0 || statuses.includes(t.status),
    );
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
  http.get('/api/tasks/:id', ({ params }) => {
    const found = tasksFixture.find((t) => t.id === params.id);
    if (!found) return HttpResponse.json({ error: { code: 'TASK_NOT_FOUND', message: 'Not found' } }, { status: 404 });
    return HttpResponse.json(found);
  }),
  http.patch('/api/tasks/:id', async ({ params, request }) => {
    const found = tasksFixture.find((t) => t.id === params.id)!;
    const body = (await request.json()) as { status?: TaskItem['status']; title?: string };
    return HttpResponse.json({
      ...found,
      title: body.title ?? found.title,
      status: body.status ?? found.status,
      departmentId: 'dept-eng',
      departmentName: 'Engineering',
      managerId: 'u-mgr',
      managerName: 'Jordan Manager',
      version: found.version + 1,
    });
  }),
);

beforeAll(() => server.listen({ onUnhandledRequest: 'error' }));
afterEach(() => server.resetHandlers());
afterAll(() => server.close());

function renderAt(path: string, profile: UserProfile) {
  return render(
    <ThemeProvider theme={appTheme}>
      <MemoryRouter initialEntries={[path]}>
        <AuthProvider initialUser={profile} initialToken="jwt-token">
          <AppRoutes />
        </AuthProvider>
      </MemoryRouter>
    </ThemeProvider>,
  );
}

describe('TaskLogPage & TaskDetailPage (US-10..US-13)', () => {
  it('renders recruit tasks, filters by status pill, and navigates to detail page to publish draft', async () => {
    const user = userEvent.setup();
    renderAt('/tasks', recruitProfile);

    expect(await screen.findByText('Setup local workstation')).toBeInTheDocument();
    expect(screen.getByText('Complete security training')).toBeInTheDocument();

    // Multi-toggle filter to To Do
    await user.click(screen.getByRole('button', { name: 'To Do' }));
    expect(await screen.findByText('1–1 of 1')).toBeInTheDocument();
    expect(screen.queryByText('Setup local workstation')).not.toBeInTheDocument();

    // Reset filter and open draft detail page
    await user.click(screen.getByRole('button', { name: 'To Do' }));
    await user.click(await screen.findByText('Setup local workstation'));

    expect(await screen.findByRole('button', { name: 'Publish to To Do' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Publish to To Do' }));
    await user.click(await screen.findByRole('button', { name: 'Confirm' }));

    expect(await screen.findByText('Task moved to To Do.')).toBeInTheDocument();
  });

  it('shows read-only detail page and Recruit column for Manager', async () => {
    renderAt('/tasks/task-2', managerProfile);

    expect(
      await screen.findByRole('heading', { name: 'Complete security training' }),
    ).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Save Changes' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Start In Progress' })).not.toBeInTheDocument();
  });

  it('lets an assignee advance a task created by someone else but not edit its details (US-57)', async () => {
    const assigned: TaskItem = {
      ...tasksFixture[1],
      id: 'task-3',
      title: 'Shadow a senior engineer',
      creatorId: 'u-mgr',
      creatorName: 'Jordan Manager',
    };
    server.use(
      http.get('/api/tasks', () =>
        HttpResponse.json({ content: [assigned], page: 0, size: 20, totalElements: 1, totalPages: 1, first: true, last: true }),
      ),
      http.get('/api/tasks/task-3', () => HttpResponse.json(assigned)),
    );
    const user = userEvent.setup();
    renderAt('/tasks', recruitProfile);

    const row = (await screen.findByText('Shadow a senior engineer')).closest('tr')!;
    expect(row).toHaveTextContent('Jordan Manager');
    await user.click(screen.getByText('Shadow a senior engineer'));

    expect(await screen.findByRole('button', { name: 'Start In Progress' })).toBeInTheDocument();
    expect(screen.getByText('Created by')).toBeInTheDocument();
    expect(screen.queryByLabelText('Title')).not.toBeInTheDocument();
  });

  it('keeps an inactive current category visible with an Inactive label (US-56)', async () => {
    server.use(
      http.get('/api/task-categories', ({ request }) =>
        new URL(request.url).searchParams.get('include_inactive')
          ? HttpResponse.json([
              { id: 'cat-1', code: 'ENVIRONMENT_SETUP', name: 'Environment Setup', active: false, departmentId: null },
              { id: 'cat-2', code: 'TRAINING', name: 'Training', active: true, departmentId: null },
            ])
          : HttpResponse.json([{ id: 'cat-2', code: 'TRAINING', name: 'Training', active: true, departmentId: null }]),
      ),
    );
    const user = userEvent.setup();
    renderAt('/tasks/task-2', recruitProfile);

    const select = await screen.findByLabelText('Category');
    await waitFor(() => expect(select).toHaveTextContent('Environment Setup'));
    expect(select).toHaveTextContent('Inactive');
    await user.click(select);
    expect(screen.getByRole('option', { name: /Environment Setup/ })).toHaveAttribute('aria-disabled', 'true');
    expect(screen.getByRole('option', { name: 'Training' })).toBeInTheDocument();
  });
});
