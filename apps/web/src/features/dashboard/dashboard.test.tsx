import type { DashboardSummary, RecruitSummary } from '@onboarding-diary/shared';
import { shiftIsoDate } from '@onboarding-diary/shared';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { localTodayIso } from '../../lib/dates';
import { type ApiCall, MANAGER, mockApi, RECRUIT, signedIn } from '../../test/mock-api';
import { renderApp } from '../../test/render-app';

const TASK_ID = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa';
const NOTE_ID = 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb';
const owner = { id: RECRUIT.id, name: RECRUIT.name };

const SUMMARY: DashboardSummary = {
  counts: { tasks: 24, issues: 6, feedback: 5, notes: 9 },
  taskCompletion: { done: 15, total: 24, pct: 62.5 },
  openIssues: { total: 3, bySeverity: { LOW: 1, MEDIUM: 0, HIGH: 2, CRITICAL: 0 } },
  recent: [
    { type: 'task', id: TASK_ID, date: '2026-12-18', title: 'Write unit tests', owner },
    { type: 'note', id: NOTE_ID, date: '2026-12-17', title: 'Week two reflections', owner },
  ],
};
const EMPTY: DashboardSummary = {
  counts: { tasks: 0, issues: 0, feedback: 0, notes: 0 },
  taskCompletion: { done: 0, total: 0, pct: 0 },
  openIssues: { total: 0, bySeverity: { LOW: 0, MEDIUM: 0, HIGH: 0, CRITICAL: 0 } },
  recent: [],
};
const NIMAL: RecruitSummary = {
  ...RECRUIT,
  daysSinceStart: 14,
  taskCompletion: { done: 15, total: 24, pct: 63 },
  openIssues: 3,
  lastActivityAt: null,
};

function setup(user = RECRUIT, summary = SUMMARY, extra: Parameters<typeof mockApi>[0] = {}) {
  const api = mockApi({
    ...signedIn(user),
    'GET /dashboard': () => Response.json({ data: summary }),
    'GET /recruits': () => Response.json({ data: [NIMAL], page: 1, pageSize: 100, total: 1 }),
    ...extra,
  });
  const lastQuery = () => api.callsTo('GET /dashboard').at(-1)?.query;
  return { api, lastQuery, user: userEvent.setup() };
}

const queryOf = (call?: ApiCall) => Object.fromEntries(new URLSearchParams(call?.query));

describe('dashboard', () => {
  it('shows counts, task progress, open issues and recent entries for all time', async () => {
    const { lastQuery } = setup();
    const router = renderApp('/dashboard');

    expect(await screen.findByText('24')).toBeInTheDocument();
    expect(screen.getByText('15/24 done')).toBeInTheDocument();
    expect(screen.getByRole('progressbar', { name: 'Tasks done' })).toHaveAttribute(
      'aria-valuenow',
      '62.5',
    );
    expect(screen.getByText('3 not resolved')).toBeInTheDocument();
    expect(lastQuery()).toBe('');
    expect(screen.getByLabelText('Date range')).toHaveValue('all');
    expect(screen.queryByLabelText('Recruit')).not.toBeInTheDocument();

    await userEvent.setup().click(screen.getByRole('link', { name: /Write unit tests/ }));
    expect(router.state.location.pathname).toBe(`/tasks/${TASK_ID}`);
  });

  it('keeps range presets in the URL and sends their dates', async () => {
    const { api, user } = setup();
    const router = renderApp('/dashboard');
    await screen.findByText('24');
    const today = localTodayIso();

    await user.selectOptions(screen.getByLabelText('Date range'), '30d');
    await waitFor(() =>
      expect(queryOf(api.callsTo('GET /dashboard').at(-1))).toEqual({
        from: shiftIsoDate(today, { days: -29 }),
        to: today,
      }),
    );
    expect(router.state.location.search).toBe('?range=30d');

    await user.selectOptions(screen.getByLabelText('Date range'), 'week');
    await waitFor(() => expect(queryOf(api.callsTo('GET /dashboard').at(-1)).to).toBe(today));
    const { from } = queryOf(api.callsTo('GET /dashboard').at(-1));
    expect(new Date(`${from}T00:00:00Z`).getUTCDay()).toBe(1);
  });

  it('starts a custom range from the current one and flags a reversed range', async () => {
    const { api, user } = setup();
    const today = localTodayIso();
    const router = renderApp('/dashboard?range=30d');
    await screen.findByText('24');

    await user.selectOptions(screen.getByLabelText('Date range'), 'custom');
    expect(screen.getByLabelText('From')).toHaveValue(shiftIsoDate(today, { days: -29 }));
    expect(screen.getByLabelText('To')).toHaveValue(today);

    const calls = api.callsTo('GET /dashboard').length;
    router.navigate(
      `/dashboard?range=custom&from=${today}&to=${shiftIsoDate(today, { days: -3 })}`,
    );
    expect(await screen.findByText('Must be on or after the start date')).toBeInTheDocument();
    expect(api.callsTo('GET /dashboard')).toHaveLength(calls);
  });

  it('lets managers pick a recruit and links entries to the recruit’s tabs', async () => {
    const { api, user } = setup(MANAGER);
    const router = renderApp('/dashboard');
    await screen.findByText('24');
    const select = screen.getByLabelText('Recruit');
    expect(within(select).getByRole('option', { name: 'All my recruits' })).toBeInTheDocument();
    expect(screen.getAllByText(new RegExp(RECRUIT.name)).length).toBeGreaterThan(0);

    await waitFor(() => expect(select).toBeEnabled());
    await user.selectOptions(select, RECRUIT.id);
    await waitFor(() =>
      expect(queryOf(api.callsTo('GET /dashboard').at(-1))).toEqual({ ownerId: RECRUIT.id }),
    );
    await user.click(screen.getByRole('link', { name: /Week two reflections/ }));
    expect(router.state.location.pathname).toBe(`/recruits/${RECRUIT.id}/notes/${NOTE_ID}`);
  });

  it('offers recruits from every page', async () => {
    const recruit = (n: number) => ({
      ...NIMAL,
      id: `00000000-0000-4000-8000-${String(n).padStart(12, '0')}`,
      name: `Recruit ${n}`,
    });
    const { api } = setup(MANAGER, SUMMARY, {
      'GET /recruits': ({ query }) => {
        const page = Number(new URLSearchParams(query).get('page'));
        const data = Array.from({ length: page === 1 ? 100 : 1 }, (_, i) =>
          recruit((page - 1) * 100 + i + 1),
        );
        return Response.json({ data, page, pageSize: 100, total: 101 });
      },
    });
    renderApp('/dashboard');
    expect(await screen.findByRole('option', { name: 'Recruit 101' })).toBeInTheDocument();
    expect(api.callsTo('GET /recruits')).toHaveLength(2);
  });

  it('lets a manager clear a recruit who is no longer theirs', async () => {
    const gone = 'cccccccc-cccc-4ccc-8ccc-cccccccccccc';
    const { api, user } = setup(MANAGER, SUMMARY, {
      'GET /dashboard': ({ query }) =>
        query.includes(gone)
          ? Response.json(
              { error: { code: 'NOT_FOUND', message: 'User not found' } },
              { status: 404 },
            )
          : Response.json({ data: SUMMARY }),
    });
    const router = renderApp(`/dashboard?ownerId=${gone}`);
    expect(await screen.findByText('User not found')).toBeInTheDocument();
    const select = screen.getByLabelText('Recruit');
    await waitFor(() => expect(select).toHaveValue(gone));
    expect(within(select).getByRole('option', { name: 'Recruit not found' })).toBeInTheDocument();

    await user.selectOptions(select, '');
    expect(await screen.findByText('24')).toBeInTheDocument();
    expect(router.state.location.search).toBe('');
    expect(queryOf(api.callsTo('GET /dashboard').at(-1))).toEqual({});
  });

  it('shows empty states', async () => {
    setup(RECRUIT, EMPTY);
    renderApp('/dashboard');
    expect(await screen.findByText('No entries in this range.')).toBeInTheDocument();
    expect(screen.getByText('No tasks in this range.')).toBeInTheDocument();
    expect(screen.getByText('No open issues.')).toBeInTheDocument();
  });
});
