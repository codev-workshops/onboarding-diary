import type { PublicUser, RecruitSummary, ReportPreview } from '@onboarding-diary/shared';
import { shiftIsoDate } from '@onboarding-diary/shared';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { localTodayIso } from '../../lib/dates';
import { apiError, type ApiCall, MANAGER, mockApi, RECRUIT, signedIn } from '../../test/mock-api';
import { renderApp } from '../../test/render-app';
import { reportRange } from './report-range';

const NIMAL: RecruitSummary = {
  ...RECRUIT,
  daysSinceStart: 14,
  taskCompletion: { done: 15, total: 24, pct: 63 },
  openIssues: 3,
  lastActivityAt: null,
};

const ADMIN: PublicUser = {
  ...MANAGER,
  id: 'cccccccc-cccc-4ccc-8ccc-cccccccccccc',
  name: 'Admin User',
  email: 'admin@onboarding.local',
  role: 'ADMIN',
};

// Promoted to manager, so no longer in the recruit list; admins can still report on them.
const PROMOTED: RecruitSummary = {
  ...NIMAL,
  id: 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb',
  name: 'Kamal Perera',
  role: 'MANAGER',
};

const PREVIEW: ReportPreview = {
  owner: {
    id: RECRUIT.id,
    name: RECRUIT.name,
    department: RECRUIT.department,
    startDate: RECRUIT.startDate,
  },
  from: '2026-12-01',
  to: '2026-12-21',
  type: 'combined',
  includeNotes: false,
  summary: {
    counts: { tasks: 12, issues: 2, feedback: 1, notes: 0 },
    taskCompletion: { done: 6, total: 12, pct: 50 },
    openIssues: { total: 1, bySeverity: { LOW: 0, MEDIUM: 1, HIGH: 0, CRITICAL: 0 } },
  },
  sections: {
    tasks: {
      total: 12,
      rows: [
        {
          id: 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa',
          date: '2026-12-01',
          title: 'Set up laptop',
          description: null,
          category: 'SETUP',
          status: 'DONE',
          priority: 'HIGH',
          createdAt: '2026-12-01T09:00:00.000Z',
          updatedAt: '2026-12-01T09:00:00.000Z',
          owner: { id: RECRUIT.id, name: RECRUIT.name },
        },
      ],
    },
    issues: { total: 0, rows: [] },
    feedback: { total: 0, rows: [] },
  },
};

const queryOf = (call?: ApiCall) => Object.fromEntries(new URLSearchParams(call?.query));

function setup(user = RECRUIT, download: () => Response = () => new Response('a,b\n')) {
  const api = mockApi({
    ...signedIn(user),
    'GET /recruits': () => Response.json({ data: [NIMAL], page: 1, pageSize: 100, total: 1 }),
    [`GET /recruits/${NIMAL.id}`]: () => Response.json({ data: NIMAL }),
    [`GET /recruits/${PROMOTED.id}`]: () => Response.json({ data: PROMOTED }),
    'GET /reports': ({ query }) => {
      if (new URLSearchParams(query).get('format') === 'json')
        return Response.json({ data: PREVIEW });
      return download();
    },
  });
  return { api, user: userEvent.setup() };
}

describe('reports', () => {
  let clicked: HTMLAnchorElement[];
  beforeEach(() => {
    clicked = [];
    vi.stubGlobal(
      'URL',
      Object.assign(URL, { createObjectURL: vi.fn(() => 'blob:report'), revokeObjectURL: vi.fn() }),
    );
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (
      this: HTMLAnchorElement,
    ) {
      clicked.push(this);
    });
  });
  afterEach(() => vi.restoreAllMocks());

  it('previews a recruit’s own combined report for all time since their start date', async () => {
    const { api, user } = setup();
    renderApp('/reports');
    const today = localTodayIso();

    await user.click(await screen.findByRole('button', { name: 'Preview' }));
    expect(await screen.findByText('6/12 done (50%)')).toBeInTheDocument();
    expect(screen.getByText('Set up laptop')).toBeInTheDocument();
    expect(screen.getByText('First 10 of 12')).toBeInTheDocument();
    expect(screen.getAllByText('No entries in this range.')).toHaveLength(2);
    expect(queryOf(api.callsTo('GET /reports')[0])).toEqual({
      ...reportRange('all', today, RECRUIT.startDate),
      type: 'combined',
      format: 'json',
    });

    // Changing the form hides the now out-of-date preview.
    await user.click(screen.getByLabelText('Include notes'));
    expect(screen.queryByText('Set up laptop')).not.toBeInTheDocument();
    await user.selectOptions(screen.getByLabelText('Report type'), 'tasks');
    expect(screen.queryByLabelText('Include notes')).not.toBeInTheDocument();
  });

  it('downloads the file under the name the API gives it', async () => {
    const { api, user } = setup(
      RECRUIT,
      () =>
        new Response('%PDF-', {
          headers: {
            'Content-Type': 'application/pdf',
            'Content-Disposition': 'attachment; filename="onboarding-nimal-silva-tasks-x_y.pdf"',
          },
        }),
    );
    renderApp('/reports?type=tasks&range=30d');
    await user.click(await screen.findByRole('button', { name: 'Download PDF' }));

    await waitFor(() => expect(clicked).toHaveLength(1));
    expect(clicked[0]!.download).toBe('onboarding-nimal-silva-tasks-x_y.pdf');
    const today = localTodayIso();
    expect(queryOf(api.callsTo('GET /reports')[0])).toEqual({
      from: shiftIsoDate(today, { days: -29 }),
      to: today,
      type: 'tasks',
      format: 'pdf',
    });
  });

  it('shows download errors as a toast', async () => {
    const { user } = setup(RECRUIT, () =>
      apiError(429, 'RATE_LIMITED', 'Too many report downloads. Try again in a minute.'),
    );
    renderApp('/reports');
    await user.click(await screen.findByRole('button', { name: 'Download CSV' }));
    expect(
      await screen.findByText('Too many report downloads. Try again in a minute.'),
    ).toBeInTheDocument();
    expect(clicked).toHaveLength(0);
  });

  it('makes managers choose a recruit, pre-selected from the URL', async () => {
    const { api, user } = setup(MANAGER);
    const router = renderApp('/reports');
    expect(await screen.findByRole('button', { name: 'Preview' })).toBeDisabled();

    await waitFor(() => expect(screen.getByLabelText('Recruit')).toBeEnabled());
    await user.selectOptions(screen.getByLabelText('Recruit'), RECRUIT.id);
    expect(router.state.location.search).toBe(`?ownerId=${RECRUIT.id}`);
    await user.click(screen.getByRole('button', { name: 'Preview' }));
    await screen.findByText('6/12 done (50%)');
    expect(queryOf(api.callsTo('GET /reports')[0]).ownerId).toBe(RECRUIT.id);
  });

  it('lets admins report on a user promoted out of the recruit list', async () => {
    const { user } = setup(ADMIN);
    renderApp(`/reports?ownerId=${PROMOTED.id}`);
    await waitFor(() => expect(screen.getByRole('button', { name: 'Preview' })).toBeEnabled());
    expect(screen.getByLabelText('Recruit')).toHaveDisplayValue('Kamal Perera');
    await user.click(screen.getByRole('button', { name: 'Preview' }));
    expect(await screen.findByText('6/12 done (50%)')).toBeInTheDocument();
  });

  it('flags a reversed custom range and blocks the buttons', async () => {
    setup();
    const today = localTodayIso();
    renderApp(`/reports?range=custom&from=${today}&to=${shiftIsoDate(today, { days: -1 })}`);
    expect(await screen.findByText('Must be on or after the start date')).toBeInTheDocument();
    for (const name of ['Preview', 'Download PDF', 'Download CSV']) {
      expect(screen.getByRole('button', { name })).toBeDisabled();
    }
  });
});
