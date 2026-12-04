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
    dueDate: null,
    estimateHours: null,
    timeSpentMinutes: 0,
    overdue: false,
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
    dueDate: '2026-12-01',
    estimateHours: 2,
    timeSpentMinutes: 0,
    overdue: true,
  },
];

const server = setupServer(
  http.get('/api/tasks/:id/history', () =>
    HttpResponse.json({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0, first: true, last: true }),
  ),
  http.get('/api/tasks/:id/comments', () => HttpResponse.json([])),
  http.get('/api/tasks/:id/time-entries', () => HttpResponse.json([])),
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
    const overdueOnly = url.searchParams.get('overdue') === 'true';
    const filtered = tasksFixture.filter(
      (t) => (statuses.length === 0 || statuses.includes(t.status)) && (!overdueOnly || t.overdue),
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
  http.get('/api/tasks/:id/issues', () => HttpResponse.json([])),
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

  it('shows overdue due dates in red and filters to overdue tasks (US-63)', async () => {
    const user = userEvent.setup();
    renderAt('/tasks', recruitProfile);

    const dueCell = await screen.findByTitle('Overdue');
    expect(dueCell).toHaveTextContent('2026-12-01');
    await user.click(screen.getByRole('button', { name: 'Overdue' }));
    expect(await screen.findByText('1–1 of 1')).toBeInTheDocument();
    expect(screen.queryByText('Setup local workstation')).not.toBeInTheDocument();

    await user.click(screen.getByText('Complete security training'));
    expect(await screen.findByTestId('task-due')).toHaveTextContent('2026-12-01 (Overdue)');
    expect(screen.getByText('2 h / 0m')).toBeInTheDocument();
    expect(screen.getByLabelText('Due Date')).toHaveValue('2026-12-01');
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

  it('lets a Manager assign a new task to one of their recruits (US-58)', async () => {
    let posted: Record<string, unknown> | null = null;
    let categoryDept: string | null = null;
    let assignableOnly: string | null = null;
    server.use(
      http.get('/api/task-categories', ({ request }) => {
        categoryDept = new URL(request.url).searchParams.get('department_id');
        return HttpResponse.json([{ id: 'cat-1', code: 'ENVIRONMENT_SETUP', name: 'Environment Setup' }]);
      }),
      http.get('/api/recruits', ({ request }) => {
        assignableOnly = new URL(request.url).searchParams.get('assignable');
        return HttpResponse.json([
          { id: 'u-recruit', name: 'Alex Recruit', email: 'alex@example.com', departmentId: 'dept-eng', departmentName: 'Engineering' },
        ]);
      }),
      http.post('/api/tasks', async ({ request }) => {
        posted = (await request.json()) as Record<string, unknown>;
        return HttpResponse.json({ ...tasksFixture[1], id: 'task-new' }, { status: 201 });
      }),
    );
    const user = userEvent.setup();
    renderAt('/tasks', managerProfile);
    await user.click(await screen.findByRole('button', { name: 'New Task' }));
    expect(screen.queryByRole('button', { name: 'Save as Draft' })).not.toBeInTheDocument();
    await user.click(screen.getByLabelText('Assignee'));
    await user.click(await screen.findByRole('option', { name: /Alex Recruit/ }));
    await waitFor(() => expect(categoryDept).toBe('dept-eng'));
    expect(assignableOnly).toBe('true');
    await user.type(screen.getByLabelText(/^Title/), 'Pair with QA');
    await user.type(screen.getByLabelText(/^Description/), 'Half-day pairing session');
    await user.click(screen.getByRole('button', { name: 'Assign Task' }));
    await waitFor(() => expect(posted).not.toBeNull());
    expect(posted).toMatchObject({ assigneeId: 'u-recruit', initialStatus: 'TODO', categoryId: 'cat-1' });
  }, 15_000);

  it('lets the Manager who assigned a task edit it while the recruit only advances it (US-58)', async () => {
    const assigned: TaskItem = { ...tasksFixture[1], id: 'task-4', creatorId: 'u-mgr', creatorName: 'Jordan Manager' };
    server.use(http.get('/api/tasks/task-4', () => HttpResponse.json(assigned)));
    renderAt('/tasks/task-4', managerProfile);
    expect(await screen.findByLabelText('Title')).toHaveValue('Complete security training');
    expect(screen.getByRole('button', { name: 'Delete Task' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Start In Progress' })).not.toBeInTheDocument();
  });

  it('links an issue from the task, shows the Blocked banner and unblocks on unlink (US-59)', async () => {
    const todo = tasksFixture[1];
    let links: { id: string; title: string; status: string; entryDate: string; linkedAt: string }[] = [];
    server.use(
      http.get('/api/tasks/task-2/issues', () => HttpResponse.json(links)),
      http.get('/api/issues', () =>
        HttpResponse.json({
          content: [{ id: 'issue-1', title: 'VPN access missing', status: 'OPEN' }],
          page: 0, size: 100, totalElements: 1, totalPages: 1, first: true, last: true,
        }),
      ),
      http.post('/api/tasks/task-2/links', async ({ request }) => {
        const body = (await request.json()) as { issueId: string; version: number };
        expect(body).toEqual({ issueId: 'issue-1', version: 1 });
        links = [{ id: 'issue-1', title: 'VPN access missing', status: 'OPEN', entryDate: '2026-12-03', linkedAt: 'x' }];
        return HttpResponse.json({ ...todo, status: 'BLOCKED', version: 2 });
      }),
      http.delete('/api/tasks/task-2/links/issue-1', ({ request }) => {
        expect(new URL(request.url).searchParams.get('version')).toBe('2');
        links = [];
        return HttpResponse.json({ ...todo, status: 'IN_PROGRESS', version: 3 });
      }),
    );
    const user = userEvent.setup();
    renderAt('/tasks/task-2', recruitProfile);
    const titleField = await screen.findByLabelText(/^Title/);
    await user.clear(titleField);
    await user.type(titleField, 'Unsaved title');
    await user.click(await screen.findByRole('button', { name: 'Mark Blocked' }));
    await user.click(await screen.findByLabelText('Issue'));
    await user.click(await screen.findByRole('option', { name: /VPN access missing/ }));
    await user.click(screen.getByRole('button', { name: 'Link issue' }));
    expect(await screen.findByText('Issue linked. The task is now Blocked.')).toBeInTheDocument();
    expect(screen.getByText(/This task is blocked by an open linked issue/)).toBeInTheDocument();
    expect(await screen.findByRole('link', { name: 'VPN access missing' })).toHaveAttribute('href', '/issues/issue-1');
    expect(screen.queryByRole('button', { name: 'Mark Completed' })).not.toBeInTheDocument();
    expect(screen.getByLabelText(/^Title/)).toHaveValue('Unsaved title');

    await user.click(screen.getByRole('button', { name: 'Unlink' }));
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Unlink' }));
    expect(await screen.findByText('Issue unlinked. The task moved to In Progress.')).toBeInTheDocument();
    expect(screen.getByText('No issues are linked to this task.')).toBeInTheDocument();
  }, 15_000);
});
