import type { Issue, RecruitSummary, Task } from '@onboarding-diary/shared';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { localTodayIso } from '../../lib/dates';
import { apiError, MANAGER, mockApi, RECRUIT, signedIn } from '../../test/mock-api';
import { renderApp } from '../../test/render-app';

const NIMAL: RecruitSummary = {
  ...RECRUIT,
  daysSinceStart: 14,
  taskCompletion: { done: 3, total: 7, pct: 43 },
  openIssues: 2,
  lastActivityAt: '2026-12-01T10:00:00.000Z',
};
const KAMAL: RecruitSummary = {
  ...NIMAL,
  id: '33333333-3333-4333-8333-333333333333',
  email: 'kamal@onboarding.local',
  name: 'Kamal Perera',
  isActive: false,
  daysSinceStart: -3,
  taskCompletion: { done: 0, total: 0, pct: 0 },
  openIssues: 0,
  lastActivityAt: null,
};

const TASK: Task = {
  id: 'aaaaaaaa-aaaa-4aaa-8aaa-000000000001',
  owner: { id: NIMAL.id, name: NIMAL.name },
  date: localTodayIso(),
  title: 'Set up laptop',
  description: null,
  category: 'SETUP',
  status: 'IN_PROGRESS',
  priority: 'HIGH',
  createdAt: '2026-12-01T10:00:00.000Z',
  updatedAt: '2026-12-01T10:00:00.000Z',
};

const ISSUE: Issue = {
  id: 'bbbbbbbb-bbbb-4bbb-8bbb-000000000001',
  owner: { id: NIMAL.id, name: NIMAL.name },
  date: localTodayIso(),
  title: 'No VPN access',
  description: 'The VPN rejects my login.',
  severity: 'HIGH',
  status: 'OPEN',
  resolutionNotes: null,
  resolvedAt: null,
  createdAt: '2026-12-01T10:00:00.000Z',
  updatedAt: '2026-12-01T10:00:00.000Z',
};

const page = <T,>(data: T[]) => Response.json({ data, page: 1, pageSize: 20, total: data.length });

describe('recruit list', () => {
  it('shows summaries and searches by name', async () => {
    const api = mockApi({
      ...signedIn(MANAGER),
      'GET /recruits': ({ query }) => page(query.includes('q=kam') ? [KAMAL] : [NIMAL, KAMAL]),
    });
    const router = renderApp('/recruits');
    const user = userEvent.setup();

    const table = within(await screen.findByRole('table'));
    expect(table.getByRole('link', { name: 'Nimal Silva' })).toHaveAttribute(
      'href',
      `/recruits/${NIMAL.id}/tasks`,
    );
    expect(table.getByText('3/7 done')).toBeInTheDocument();
    expect(table.getByText('14 days')).toBeInTheDocument();
    expect(table.getByText('Starts in 3 days')).toBeInTheDocument();
    expect(table.getByText('No activity yet')).toBeInTheDocument();
    expect(table.getByText('Inactive')).toBeInTheDocument();
    expect(screen.getByText('Recruits assigned to you.')).toBeInTheDocument();

    await user.type(screen.getByLabelText('Search'), 'kam');
    await waitFor(() => expect(router.state.location.search).toBe('?q=kam'));
    await waitFor(() => expect(api.calls.at(-1)?.query).toBe('q=kam'));
    expect(await screen.findAllByRole('link', { name: 'Kamal Perera' })).not.toHaveLength(0);
  });

  it('says when a manager has no recruits, and denies recruits', async () => {
    mockApi({ ...signedIn(MANAGER), 'GET /recruits': () => page([]) });
    renderApp('/recruits');
    expect(await screen.findByText('No recruits are assigned to you yet.')).toBeInTheDocument();
  });

  it('is not available to recruits', async () => {
    mockApi(signedIn(RECRUIT));
    renderApp('/recruits');
    expect(await screen.findByRole('heading', { name: 'Access denied' })).toBeInTheDocument();
  });
});

describe('recruit detail', () => {
  it('shows the recruit’s tasks read-only, scoped by ownerId', async () => {
    const api = mockApi({
      ...signedIn(MANAGER),
      [`GET /recruits/${NIMAL.id}`]: () => Response.json({ data: NIMAL }),
      'GET /tasks': () => page([TASK]),
      [`GET /tasks/${TASK.id}`]: () => Response.json({ data: TASK }),
      'GET /issues': () => page([ISSUE]),
    });
    const router = renderApp(`/recruits/${NIMAL.id}`);
    const user = userEvent.setup();

    expect(await screen.findByRole('heading', { name: 'Nimal Silva' })).toBeInTheDocument();
    const table = within(await screen.findByRole('table'));
    expect(router.state.location.pathname).toBe(`/recruits/${NIMAL.id}/tasks`);
    expect(api.callsTo('GET /tasks')[0]?.query).toBe(`ownerId=${NIMAL.id}`);
    expect(table.getByText('In progress')).toBeInTheDocument();
    expect(screen.queryByRole('combobox', { name: /Status of/ })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /New task/ })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Edit/ })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Delete/ })).not.toBeInTheDocument();

    await user.selectOptions(screen.getAllByLabelText('Priority')[0]!, 'HIGH');
    await waitFor(() =>
      expect(api.callsTo('GET /tasks').at(-1)?.query).toBe(`ownerId=${NIMAL.id}&priority=HIGH`),
    );

    await user.click(table.getByRole('link', { name: 'Set up laptop' }));
    expect(await screen.findByRole('heading', { name: 'Set up laptop' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe(`/recruits/${NIMAL.id}/tasks/${TASK.id}`);
    expect(screen.queryByRole('link', { name: 'Edit' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Delete' })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'All tasks' })).toHaveAttribute(
      'href',
      `/recruits/${NIMAL.id}/tasks?priority=HIGH`,
    );

    await user.click(screen.getByRole('link', { name: 'Issues' }));
    expect(await screen.findAllByText('No VPN access')).not.toHaveLength(0);
    expect(api.callsTo('GET /issues')[0]?.query).toBe(`ownerId=${NIMAL.id}`);
    expect(screen.queryByRole('button', { name: /^Resolve( |$)/ })).not.toBeInTheDocument();
  });

  it('treats another recruit’s entry under this recruit as not found', async () => {
    mockApi({
      ...signedIn(MANAGER),
      [`GET /recruits/${KAMAL.id}`]: () => Response.json({ data: KAMAL }),
      [`GET /tasks/${TASK.id}`]: () => Response.json({ data: TASK }),
    });
    renderApp(`/recruits/${KAMAL.id}/tasks/${TASK.id}`);
    expect(await screen.findByText('Task not found')).toBeInTheDocument();
    expect(screen.getByText('Inactive')).toBeInTheDocument();
  });

  it('shows "Recruit not found" when the recruit is out of scope', async () => {
    mockApi({
      ...signedIn(MANAGER),
      [`GET /recruits/${KAMAL.id}`]: () => apiError(404, 'NOT_FOUND', 'Recruit not found'),
    });
    renderApp(`/recruits/${KAMAL.id}/notes`);
    expect(await screen.findByText('Recruit not found')).toBeInTheDocument();
  });
});
