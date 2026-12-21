import type { Task } from '@onboarding-diary/shared';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { shiftIsoDate } from '@onboarding-diary/shared';
import { localTodayIso } from '../../lib/dates';
import { apiError, MANAGER, mockApi, RECRUIT, signedIn } from '../../test/mock-api';
import { renderApp } from '../../test/render-app';

function makeTask(n: number, overrides: Partial<Task> = {}): Task {
  return {
    id: `aaaaaaaa-aaaa-4aaa-8aaa-${String(n).padStart(12, '0')}`,
    owner: { id: RECRUIT.id, name: RECRUIT.name },
    date: localTodayIso(),
    title: `Task number ${n}`,
    description: null,
    category: 'SETUP',
    status: 'TODO',
    priority: 'MEDIUM',
    createdAt: '2026-12-01T10:00:00.000Z',
    updatedAt: '2026-12-01T10:00:00.000Z',
    ...overrides,
  };
}

const page = (data: Task[], total = data.length, pageNo = 1) =>
  Response.json({ data, page: pageNo, pageSize: 20, total });

const table = () => within(screen.getByRole('table'));

describe('task list', () => {
  it('shows tasks and keeps filters and paging in the URL', async () => {
    const tasks = Array.from({ length: 20 }, (_, i) => makeTask(i + 1));
    const api = mockApi({
      ...signedIn(RECRUIT),
      'GET /tasks': ({ query }) =>
        page(tasks, 25, Number(new URLSearchParams(query).get('page') ?? 1)),
      [`GET /tasks/${tasks[1]!.id}`]: () => Response.json({ data: tasks[1] }),
    });
    const router = renderApp('/tasks');
    const user = userEvent.setup();

    expect(await screen.findByRole('table')).toBeInTheDocument();
    expect(table().getByRole('link', { name: 'Task number 1' })).toHaveAttribute(
      'href',
      `/tasks/${tasks[0]!.id}`,
    );
    expect(screen.getByText('Showing 1–20 of 25')).toBeInTheDocument();

    await user.selectOptions(screen.getByLabelText('Status'), 'DONE');
    await user.selectOptions(screen.getByLabelText('Category'), 'TRAINING');
    await waitFor(() =>
      expect(router.state.location.search).toBe('?status=DONE&category=TRAINING'),
    );
    await waitFor(() => expect(api.calls.at(-1)?.query).toBe('category=TRAINING&status=DONE'));

    await user.click(table().getByRole('link', { name: 'Edit Task number 2' }));
    await user.click(await screen.findByRole('link', { name: 'Cancel' }));
    await waitFor(() =>
      expect(router.state.location.search).toBe('?status=DONE&category=TRAINING'),
    );

    await user.click(await screen.findByRole('button', { name: /Next/ }));
    await waitFor(() => expect(router.state.location.search).toContain('page=2'));
    expect(await screen.findByText('Showing 21–40 of 25')).toBeInTheDocument();

    // Changing a filter goes back to the first page.
    await user.selectOptions(screen.getByLabelText('Priority'), 'HIGH');
    await waitFor(() => expect(router.state.location.search).not.toContain('page='));
  }, 15_000);

  it('offers to clear filters that match nothing or are invalid', async () => {
    mockApi({
      ...signedIn(RECRUIT),
      'GET /tasks': ({ query }) =>
        query.includes('NOPE')
          ? apiError(400, 'VALIDATION_ERROR', 'Invalid query', [
              { field: 'status.0', message: 'Invalid option' },
            ])
          : page([]),
    });
    const router = renderApp('/tasks?status=NOPE');
    const user = userEvent.setup();

    expect(await screen.findByText('Some filters in the address are invalid.')).toBeInTheDocument();
    await user.click(screen.getAllByRole('button', { name: 'Clear filters' })[0]!);
    await waitFor(() => expect(router.state.location.search).toBe(''));
    expect(await screen.findByText('No tasks yet. Log your first one!')).toBeInTheDocument();
  });

  it('moves to the last page when the current one is past the end', async () => {
    const tasks = Array.from({ length: 20 }, (_, i) => makeTask(i + 1));
    mockApi({
      ...signedIn(RECRUIT),
      'GET /tasks': ({ query }) => (query.includes('page=3') ? page([], 20, 3) : page(tasks, 20)),
    });
    const router = renderApp('/tasks?status=TODO&page=3');

    expect(await screen.findByText('Showing 1–20 of 20')).toBeInTheDocument();
    expect(router.state.location.search).toBe('?status=TODO');
  });

  it('keeps focus on a field in the mobile filter sheet', async () => {
    mockApi({ ...signedIn(RECRUIT), 'GET /tasks': () => page([makeTask(1)]) });
    renderApp('/tasks');
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Filters' }));
    const priority = within(screen.getByRole('dialog', { name: 'Filter tasks' })).getByLabelText(
      'Priority',
    );
    await user.selectOptions(priority, 'HIGH');
    await screen.findByRole('button', { name: 'Filters (1)' });
    expect(priority).toHaveFocus();

    await user.keyboard('{Escape}');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('changes a status from the list', async () => {
    const task = makeTask(1);
    const api = mockApi({
      ...signedIn(RECRUIT),
      'GET /tasks': () => page([task]),
      [`PATCH /tasks/${task.id}`]: ({ body }) =>
        Response.json({ data: { ...task, ...(body as object) } }),
    });
    renderApp('/tasks');
    const user = userEvent.setup();

    await screen.findByRole('table');
    await user.selectOptions(table().getByLabelText('Status of Task number 1'), 'IN_PROGRESS');
    expect(await screen.findByText('Marked "Task number 1" as in progress')).toBeInTheDocument();
    expect(api.callsTo(`PATCH /tasks/${task.id}`)[0]?.body).toEqual({ status: 'IN_PROGRESS' });
  });

  it('deletes a task only after confirmation', async () => {
    let tasks = [makeTask(1)];
    const api = mockApi({
      ...signedIn(RECRUIT),
      'GET /tasks': () => page(tasks),
      [`DELETE /tasks/${tasks[0]!.id}`]: () => {
        tasks = [];
        return new Response(null, { status: 204 });
      },
    });
    renderApp('/tasks');
    const user = userEvent.setup();

    await screen.findByRole('table');
    await user.click(table().getByRole('button', { name: 'Delete Task number 1' }));
    const dialog = screen.getByRole('dialog', { name: 'Delete task?' });
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    expect(api.callsTo(`DELETE /tasks/${makeTask(1).id}`)).toHaveLength(0);

    await user.click(table().getByRole('button', { name: 'Delete Task number 1' }));
    await user.click(screen.getByRole('button', { name: 'Delete' }));
    expect(await screen.findByText('Task deleted')).toBeInTheDocument();
    expect(await screen.findByText('No tasks yet. Log your first one!')).toBeInTheDocument();
  });

  it('is not available to managers', async () => {
    mockApi(signedIn(MANAGER));
    renderApp('/tasks');
    expect(await screen.findByRole('heading', { name: 'Access denied' })).toBeInTheDocument();
  });
});

describe('task form', () => {
  it('creates a task with the spec defaults and returns to the filtered list', async () => {
    const api = mockApi({
      ...signedIn(RECRUIT),
      'GET /tasks': () => page([]),
      'POST /tasks': ({ body }) =>
        Response.json({ data: makeTask(9, body as Partial<Task>) }, { status: 201 }),
    });
    const router = renderApp('/tasks?status=TODO');
    const user = userEvent.setup();

    await user.click((await screen.findAllByRole('link', { name: /New task/ }))[0]!);
    expect(await screen.findByRole('heading', { name: 'New task' })).toBeInTheDocument();
    expect(screen.getByLabelText('Date')).toHaveValue(localTodayIso());
    expect(screen.getByLabelText('Status')).toHaveValue('TODO');
    expect(screen.getByLabelText('Priority')).toHaveValue('MEDIUM');

    await user.type(screen.getByLabelText('Title'), 'ab');
    await user.click(screen.getByRole('button', { name: 'Add task' }));
    expect(await screen.findByText('Must be at least 3 characters')).toBeInTheDocument();
    expect(screen.getByText('Choose a category')).toBeInTheDocument();
    expect(api.callsTo('POST /tasks')).toHaveLength(0);

    await user.type(screen.getByLabelText('Title'), 'out the VPN');
    await user.selectOptions(screen.getByLabelText('Category'), 'SETUP');
    await user.type(screen.getByLabelText('Description (optional)'), 'Ticket IT-42');
    expect(screen.getByText('12 / 2000')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Add task' }));

    expect(await screen.findByText('Task added')).toBeInTheDocument();
    await waitFor(() => expect(router.state.location.pathname).toBe('/tasks'));
    expect(router.state.location.search).toBe('?status=TODO');
    expect(api.callsTo('POST /tasks')[0]?.body).toEqual({
      date: localTodayIso(),
      title: 'about the VPN',
      description: 'Ticket IT-42',
      category: 'SETUP',
      status: 'TODO',
      priority: 'MEDIUM',
    });
  });

  it('shows a server error on its field', async () => {
    mockApi({
      ...signedIn(RECRUIT),
      'POST /tasks': () =>
        apiError(400, 'VALIDATION_ERROR', 'Invalid request', [
          { field: 'date', message: 'Must be on or after 2026-11-01' },
        ]),
    });
    renderApp('/tasks/new');
    const user = userEvent.setup();

    await user.type(await screen.findByLabelText('Title'), 'Meet the team');
    await user.selectOptions(screen.getByLabelText('Category'), 'MEETING');
    await user.click(screen.getByRole('button', { name: 'Add task' }));
    expect(await screen.findByText('Must be on or after 2026-11-01')).toBeInTheDocument();
    expect(screen.getByLabelText('Date')).toHaveAttribute('aria-invalid', 'true');
  });

  it('edits only the changed fields', async () => {
    const task = makeTask(3, { description: 'Old notes', priority: 'HIGH' });
    const api = mockApi({
      ...signedIn(RECRUIT),
      [`GET /tasks/${task.id}`]: () => Response.json({ data: task }),
      [`PATCH /tasks/${task.id}`]: ({ body }) =>
        Response.json({ data: { ...task, ...(body as object) } }),
      'GET /tasks': () => page([task]),
    });
    const router = renderApp(`/tasks/${task.id}/edit`);
    const user = userEvent.setup();

    const description = await screen.findByLabelText('Description (optional)');
    expect(screen.getByRole('button', { name: 'Save changes' })).toBeDisabled();
    await user.clear(description);
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByText('Task saved')).toBeInTheDocument();
    await waitFor(() => expect(router.state.location.pathname).toBe('/tasks'));
    expect(api.callsTo(`PATCH /tasks/${task.id}`)[0]?.body).toEqual({ description: null });
  });
});

describe('task form with an old date', () => {
  it('saves other fields when the saved date is before the current window', async () => {
    const task = makeTask(5, { date: shiftIsoDate(RECRUIT.startDate, { days: -45 }) });
    const api = mockApi({
      ...signedIn(RECRUIT),
      [`GET /tasks/${task.id}`]: () => Response.json({ data: task }),
      [`PATCH /tasks/${task.id}`]: ({ body }) =>
        Response.json({ data: { ...task, ...(body as object) } }),
      'GET /tasks': () => page([task]),
    });
    renderApp(`/tasks/${task.id}/edit`);
    const user = userEvent.setup();

    await user.type(await screen.findByLabelText('Title'), ' (late)');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    await waitFor(() =>
      expect(api.callsTo(`PATCH /tasks/${task.id}`)[0]?.body).toEqual({
        title: 'Task number 5 (late)',
      }),
    );
  });
});

describe('task detail', () => {
  it('shows a task and deletes it', async () => {
    const task = makeTask(4, { description: 'Line one\nLine two', status: 'DONE' });
    const api = mockApi({
      ...signedIn(RECRUIT),
      [`GET /tasks/${task.id}`]: () => Response.json({ data: task }),
      [`DELETE /tasks/${task.id}`]: () => new Response(null, { status: 204 }),
      'GET /tasks': () => page([]),
    });
    const router = renderApp(`/tasks/${task.id}`);
    const user = userEvent.setup();

    expect(await screen.findByRole('heading', { name: 'Task number 4' })).toBeInTheDocument();
    expect(screen.getByText(/Line one/)).toHaveTextContent('Line one Line two');
    expect(screen.getByText('Done')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Delete' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Delete' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/tasks'));
    expect(api.callsTo(`DELETE /tasks/${task.id}`)).toHaveLength(1);
  });

  it('says when a task does not exist', async () => {
    mockApi(signedIn(RECRUIT));
    renderApp('/tasks/aaaaaaaa-aaaa-4aaa-8aaa-000000000999');
    expect(await screen.findByText('Task not found')).toBeInTheDocument();
  });
});
