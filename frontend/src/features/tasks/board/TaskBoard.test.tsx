import { describe, it, expect, beforeAll, afterAll, afterEach, vi } from 'vitest';
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router-dom';
import { ThemeProvider } from '@mui/material';
import { setupServer } from 'msw/node';
import { http, HttpResponse } from 'msw';
import { appTheme } from '../../../theme/theme';
import { AuthProvider } from '../../../auth/AuthContext';
import { AppRoutes } from '../../../App';
import type { UserProfile } from '../../../api/types';
import type { TaskBoardColumn, TaskItem, TaskStatus } from '../../../api/tasksApi';
import { dropAction } from './TaskBoardPage';

const recruit: UserProfile = {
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

const manager: UserProfile = { ...recruit, id: 'u-mgr', name: 'Jordan Manager', role: 'MANAGER', managerId: null };
const admin: UserProfile = { ...manager, id: 'u-admin', name: 'Ada Admin', role: 'ADMIN' };

function task(id: string, title: string, status: TaskStatus, extra: Partial<TaskItem> = {}): TaskItem {
  return {
    id,
    creatorId: 'u-recruit',
    creatorName: 'Alex Recruit',
    assigneeId: 'u-recruit',
    assigneeName: 'Alex Recruit',
    assigneeEmail: 'alex@example.com',
    entryDate: '2026-12-02',
    title,
    description: 'desc',
    categoryId: 'cat-1',
    categoryName: 'Training',
    priority: 'MEDIUM',
    status,
    departmentId: 'dept-eng',
    departmentName: 'Engineering',
    managerId: 'u-mgr',
    managerName: 'Jordan Manager',
    version: 3,
    createdAt: '2026-12-02T00:00:00Z',
    updatedAt: '2026-12-02T00:00:00Z',
    dueDate: null,
    estimateHours: null,
    timeSpentMinutes: 0,
    overdue: false,
    ...extra,
  };
}

const ORDER: TaskStatus[] = ['DRAFT', 'TODO', 'IN_PROGRESS', 'BLOCKED', 'COMPLETED'];

function boardOf(tasks: TaskItem[], statuses: TaskStatus[], totals: Partial<Record<TaskStatus, number>> = {}) {
  const columns: TaskBoardColumn[] = statuses.map((status) => {
    const inColumn = tasks.filter((t) => t.status === status);
    return { status, total: totals[status] ?? inColumn.length, tasks: inColumn };
  });
  return { columns };
}

const boardRequests: URLSearchParams[] = [];
const lastBoardRequest = () => boardRequests[boardRequests.length - 1];
const patches: { id: string; body: unknown }[] = [];
const links: { id: string; body: unknown }[] = [];

const recruitTasks = [
  task('t-draft', 'My draft', 'DRAFT'),
  task('t-todo', 'Read handbook', 'TODO', { dueDate: '2026-12-01', overdue: true }),
  task('t-prog', 'Pair on build', 'IN_PROGRESS'),
];

const server = setupServer(
  http.get('/api/task-categories', () => HttpResponse.json([{ id: 'cat-1', code: 'TRAINING', name: 'Training' }])),
  http.get('/api/recruits', () => HttpResponse.json([])),
  http.get('/api/departments', () =>
    HttpResponse.json([{ id: 'dept-ops', code: 'OPS', name: 'Operations', active: true }]),
  ),
  http.get('/api/tasks', () =>
    HttpResponse.json({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0, first: true, last: true }),
  ),
  http.get('/api/tasks/board', ({ request }) => {
    const params = new URL(request.url).searchParams;
    boardRequests.push(params);
    const status = params.get('status');
    return HttpResponse.json(boardOf(recruitTasks, status ? (status.split(',') as TaskStatus[]) : ORDER));
  }),
  http.get('/api/tasks/:id/issues', () => HttpResponse.json([])),
  http.get('/api/issues', () =>
    HttpResponse.json({
      content: [{ id: 'i-1', title: 'VPN broken', status: 'OPEN' }],
      page: 0,
      size: 100,
      totalElements: 1,
      totalPages: 1,
      first: true,
      last: true,
    }),
  ),
  http.patch('/api/tasks/:id', async ({ params, request }) => {
    const body = (await request.json()) as { status: TaskStatus };
    patches.push({ id: params.id as string, body });
    const found = recruitTasks.find((t) => t.id === params.id)!;
    return HttpResponse.json({ ...found, status: body.status, version: found.version + 1 });
  }),
  http.post('/api/tasks/:id/links', async ({ params, request }) => {
    links.push({ id: params.id as string, body: await request.json() });
    const found = recruitTasks.find((t) => t.id === params.id)!;
    return HttpResponse.json({ ...found, status: 'BLOCKED', version: found.version + 1 });
  }),
);

beforeAll(() => server.listen({ onUnhandledRequest: 'error' }));
afterEach(() => {
  server.resetHandlers();
  boardRequests.length = 0;
  patches.length = 0;
  links.length = 0;
  vi.restoreAllMocks();
});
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

/** Lays the board columns out side by side so dnd-kit can resolve the drop target in jsdom. */
function layOutColumns() {
  vi.spyOn(Element.prototype, 'getBoundingClientRect').mockImplementation(function (this: Element) {
    const section = this.closest('section[aria-label]');
    const sections = Array.from(document.querySelectorAll('section[aria-label]'));
    const index = section ? sections.indexOf(section) : 0;
    const isCard = this !== section;
    const left = index * 300;
    const width = isCard ? 240 : 260;
    const height = isCard ? 60 : 800;
    return { x: left, y: 0, left, top: 0, width, height, right: left + width, bottom: height, toJSON: () => ({}) } as DOMRect;
  });
}

function drag(card: HTMLElement, columns: number) {
  fireEvent.mouseDown(card, { button: 0, clientX: 100, clientY: 20 });
  fireEvent.mouseMove(document, { clientX: 110, clientY: 20 });
  fireEvent.mouseMove(document, { clientX: 100 + columns * 300, clientY: 20 });
  fireEvent.mouseUp(document, { clientX: 100 + columns * 300, clientY: 20 });
}

describe('dropAction (US-64 drag rules)', () => {
  it('follows the task state machine', () => {
    expect(dropAction('DRAFT', 'TODO')).toEqual({ kind: 'move' });
    expect(dropAction('TODO', 'IN_PROGRESS')).toEqual({ kind: 'move' });
    expect(dropAction('IN_PROGRESS', 'COMPLETED')).toEqual({ kind: 'move' });
    expect(dropAction('TODO', 'BLOCKED')).toEqual({ kind: 'link' });
    expect(dropAction('IN_PROGRESS', 'BLOCKED')).toEqual({ kind: 'link' });
    expect(dropAction('TODO', 'TODO')).toEqual({ kind: 'none' });
    expect(dropAction('TODO', 'COMPLETED')).toMatchObject({ kind: 'invalid', message: 'A To Do task cannot move to Completed.' });
    expect(dropAction('DRAFT', 'BLOCKED').kind).toBe('invalid');
    expect(dropAction('BLOCKED', 'IN_PROGRESS').kind).toBe('invalid');
    expect(dropAction('COMPLETED', 'IN_PROGRESS').kind).toBe('invalid');
    expect(dropAction('IN_PROGRESS', 'TODO').kind).toBe('invalid');
  });
});

describe('Task Board (US-64)', () => {
  it('shows the recruit board with Drafts and an Overdue badge, sharing filters with the Task Log', async () => {
    const user = userEvent.setup();
    renderAt('/tasks', recruit);
    await user.click(await screen.findByRole('button', { name: 'Overdue' }));
    await user.click(screen.getByRole('button', { name: 'Board view' }));

    expect(await screen.findByRole('heading', { name: 'Task Board' })).toBeInTheDocument();
    const todo = await screen.findByRole('region', { name: 'To Do' });
    expect(within(todo).getByText('Read handbook')).toBeInTheDocument();
    expect(within(todo).getByText('Overdue')).toBeInTheDocument();
    expect(within(screen.getByRole('region', { name: 'Drafts' })).getByText('My draft')).toBeInTheDocument();
    expect(lastBoardRequest()?.get('overdue')).toBe('true');
    expect(lastBoardRequest()?.get('limit')).toBe('50');
    expect(screen.getByRole('button', { name: 'Overdue' })).toHaveAttribute('aria-pressed', 'true');
    expect(screen.getByRole('button', { name: /Read handbook/ })).toHaveAttribute('aria-roledescription', 'Draggable task');
  });

  it('moves a card along the state machine and snaps back invalid drops', async () => {
    renderAt('/tasks/board', recruit);
    const card = await screen.findByRole('button', { name: /Read handbook/ });
    layOutColumns();

    drag(card, 1); // To Do -> In Progress
    await waitFor(() => expect(patches).toEqual([{ id: 't-todo', body: { status: 'IN_PROGRESS', version: 3 } }]));

    drag(await screen.findByRole('button', { name: /Read handbook/ }), 3); // To Do -> Completed
    expect(await screen.findByText('A To Do task cannot move to Completed.')).toBeInTheDocument();
    expect(patches).toHaveLength(1);
  });

  it('opens the link dialog when a card is dropped on Blocked', async () => {
    const user = userEvent.setup();
    renderAt('/tasks/board', recruit);
    const card = await screen.findByRole('button', { name: /Pair on build/ });
    layOutColumns();

    drag(card, 1); // In Progress -> Blocked
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText('Link an open issue to block "Pair on build".')).toBeInTheDocument();
    vi.restoreAllMocks();
    await user.click(within(dialog).getByLabelText('Issue'));
    await user.click(await screen.findByRole('option', { name: /VPN broken/ }));
    await user.click(within(dialog).getByRole('button', { name: 'Link issue' }));
    await waitFor(() => expect(links).toEqual([{ id: 't-prog', body: { issueId: 'i-1', version: 3 } }]));
    expect(await screen.findByText('"Pair on build" is now Blocked.')).toBeInTheDocument();
    expect(patches).toHaveLength(0);
  });

  it('is read-only for Managers and loads the next page of a column', async () => {
    const user = userEvent.setup();
    const many = Array.from({ length: 51 }, (_, i) => task(`m-${i}`, `Task ${i}`, 'TODO', { assigneeName: 'Riley' }));
    server.use(
      http.get('/api/tasks/board', ({ request }) => {
        const params = new URL(request.url).searchParams;
        boardRequests.push(params);
        const page = Number(params.get('page') ?? 0);
        const statuses = params.get('status')
          ? (params.get('status')!.split(',') as TaskStatus[])
          : (['TODO', 'IN_PROGRESS', 'BLOCKED', 'COMPLETED'] as TaskStatus[]);
        return HttpResponse.json(boardOf(many.slice(page * 50, page * 50 + 50), statuses, { TODO: 51 }));
      }),
    );
    renderAt('/tasks/board', manager);

    const todo = await screen.findByRole('region', { name: 'To Do' });
    expect(screen.queryByRole('region', { name: 'Drafts' })).not.toBeInTheDocument();
    expect(within(todo).getAllByText('Riley')).toHaveLength(50);
    expect(screen.queryByRole('button', { name: /Task 0/ })).not.toBeInTheDocument();

    await user.click(within(todo).getByRole('button', { name: 'Load more (1)' }));
    expect(await within(todo).findByText('Task 50')).toBeInTheDocument();
    expect(within(todo).getAllByText('Riley')).toHaveLength(51);
    expect(within(todo).queryByRole('button', { name: /Load more/ })).not.toBeInTheDocument();
    expect(lastBoardRequest()?.get('page')).toBe('1');
    expect(lastBoardRequest()?.get('limit')).toBe('50');
    expect(lastBoardRequest()?.get('status')).toBe('TODO');
  });

  it('lets Admins narrow the board to one department', async () => {
    const user = userEvent.setup();
    renderAt('/tasks/board', admin);
    await screen.findByRole('region', { name: 'To Do' });
    await user.click(screen.getByLabelText('Department'));
    await user.click(await screen.findByRole('option', { name: /Operations/ }));
    await waitFor(() => expect(lastBoardRequest()?.get('department_id')).toBe('dept-ops'));
  });
});
