import type { Issue } from '@onboarding-diary/shared';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { localTodayIso } from '../../lib/dates';
import { apiError, MANAGER, mockApi, RECRUIT, signedIn } from '../../test/mock-api';
import { renderApp } from '../../test/render-app';

function makeIssue(n: number, overrides: Partial<Issue> = {}): Issue {
  return {
    id: `bbbbbbbb-bbbb-4bbb-8bbb-${String(n).padStart(12, '0')}`,
    owner: { id: RECRUIT.id, name: RECRUIT.name },
    date: localTodayIso(),
    title: `Issue number ${n}`,
    description: 'Something is not working as expected.',
    severity: 'MEDIUM',
    status: 'OPEN',
    resolutionNotes: null,
    resolvedAt: null,
    createdAt: '2026-12-01T10:00:00.000Z',
    updatedAt: '2026-12-01T10:00:00.000Z',
    ...overrides,
  };
}

const page = (data: Issue[], total = data.length) =>
  Response.json({ data, page: 1, pageSize: 20, total });

const table = () => within(screen.getByRole('table'));
const NOTES = 'IT reset the VPN profile.';

describe('issue list', () => {
  it('filters by status and severity chips in the URL', async () => {
    const api = mockApi({ ...signedIn(RECRUIT), 'GET /issues': () => page([makeIssue(1)]) });
    const router = renderApp('/issues');
    const user = userEvent.setup();

    expect(await screen.findByRole('table')).toBeInTheDocument();
    const filters = within(screen.getByRole('region', { name: 'Filters' }));
    await user.click(filters.getByRole('button', { name: 'In progress' }));
    await user.click(filters.getByRole('button', { name: 'Open' }));
    await user.click(filters.getByRole('button', { name: 'Critical' }));
    await waitFor(() =>
      expect(router.state.location.search).toBe('?status=OPEN%2CIN_PROGRESS&severity=CRITICAL'),
    );
    expect(filters.getByRole('button', { name: 'Open' })).toHaveAttribute('aria-pressed', 'true');
    await waitFor(() =>
      expect(api.calls.at(-1)?.query).toBe('status=OPEN%2CIN_PROGRESS&severity=CRITICAL'),
    );

    await user.click(filters.getByRole('button', { name: 'Open' }));
    await waitFor(() =>
      expect(router.state.location.search).toBe('?status=IN_PROGRESS&severity=CRITICAL'),
    );
  });

  it('resolves an issue from the list with required notes', async () => {
    const issue = makeIssue(1);
    const api = mockApi({
      ...signedIn(RECRUIT),
      'GET /issues': () => page([issue]),
      [`PATCH /issues/${issue.id}`]: () =>
        Response.json({ data: { ...issue, status: 'RESOLVED', resolutionNotes: NOTES } }),
    });
    renderApp('/issues');
    const user = userEvent.setup();

    await screen.findByRole('table');
    await user.click(table().getByRole('button', { name: 'Resolve Issue number 1' }));
    const dialog = within(screen.getByRole('dialog', { name: 'Resolve issue' }));
    await user.click(dialog.getByRole('button', { name: 'Mark resolved' }));
    expect(await dialog.findByText(/Required when resolving/)).toBeInTheDocument();
    expect(api.callsTo(`PATCH /issues/${issue.id}`)).toHaveLength(0);

    await user.type(dialog.getByLabelText('Resolution notes'), NOTES);
    await user.click(dialog.getByRole('button', { name: 'Mark resolved' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(api.callsTo(`PATCH /issues/${issue.id}`)[0]?.body).toEqual({
      status: 'RESOLVED',
      resolutionNotes: NOTES,
    });
  });

  it('resolves with saved notes without resending them', async () => {
    const issue = makeIssue(2, { status: 'IN_PROGRESS', resolutionNotes: NOTES });
    const api = mockApi({
      ...signedIn(RECRUIT),
      'GET /issues': () => page([issue]),
      [`PATCH /issues/${issue.id}`]: () =>
        Response.json({ data: { ...issue, status: 'RESOLVED' } }),
    });
    renderApp('/issues');
    const user = userEvent.setup();

    await screen.findByRole('table');
    await user.click(table().getByRole('button', { name: 'Resolve Issue number 2' }));
    const dialog = within(screen.getByRole('dialog', { name: 'Resolve issue' }));
    expect(dialog.getByLabelText('Resolution notes')).toHaveValue(NOTES);
    await user.click(dialog.getByRole('button', { name: 'Mark resolved' }));
    await waitFor(() =>
      expect(api.callsTo(`PATCH /issues/${issue.id}`)[0]?.body).toEqual({ status: 'RESOLVED' }),
    );
  });

  it('hides Resolve for resolved issues and deletes after confirmation', async () => {
    const issue = makeIssue(1, { status: 'RESOLVED', resolutionNotes: NOTES });
    const api = mockApi({
      ...signedIn(RECRUIT),
      'GET /issues': () => page([issue]),
      [`DELETE /issues/${issue.id}`]: () => new Response(null, { status: 204 }),
    });
    renderApp('/issues');
    const user = userEvent.setup();

    await screen.findByRole('table');
    expect(table().queryByRole('button', { name: /Resolve/ })).not.toBeInTheDocument();
    await user.click(table().getByRole('button', { name: 'Delete Issue number 1' }));
    await user.click(
      within(screen.getByRole('dialog', { name: 'Delete issue?' })).getByRole('button', {
        name: 'Delete',
      }),
    );
    await waitFor(() => expect(api.callsTo(`DELETE /issues/${issue.id}`)).toHaveLength(1));
  });

  it('is not available to managers', async () => {
    mockApi(signedIn(MANAGER));
    renderApp('/issues');
    expect(await screen.findByRole('heading', { name: 'Access denied' })).toBeInTheDocument();
  });
});

describe('issue form', () => {
  it('reveals and requires resolution notes when status is Resolved', async () => {
    const api = mockApi({
      ...signedIn(RECRUIT),
      'GET /issues': () => page([]),
      'POST /issues': ({ body }) =>
        Response.json({ data: makeIssue(9, body as Partial<Issue>) }, { status: 201 }),
    });
    const router = renderApp('/issues/new');
    const user = userEvent.setup();

    await user.type(await screen.findByLabelText('Title'), 'Laptop will not boot');
    await user.type(screen.getByLabelText('Description'), 'Black screen after the BIOS logo.');
    await user.selectOptions(screen.getByLabelText('Severity'), 'CRITICAL');
    expect(screen.queryByLabelText(/Resolution notes/)).not.toBeInTheDocument();
    await user.selectOptions(screen.getByLabelText('Status'), 'RESOLVED');
    await user.click(screen.getByRole('button', { name: 'Log issue' }));
    expect(await screen.findByText(/Required when resolving/)).toBeInTheDocument();
    expect(api.callsTo('POST /issues')).toHaveLength(0);

    await user.type(screen.getByLabelText('Resolution notes'), NOTES);
    await user.click(screen.getByRole('button', { name: 'Log issue' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/issues'));
    expect(api.callsTo('POST /issues')[0]?.body).toEqual({
      date: localTodayIso(),
      title: 'Laptop will not boot',
      description: 'Black screen after the BIOS logo.',
      severity: 'CRITICAL',
      status: 'RESOLVED',
      resolutionNotes: NOTES,
    });
  });

  it('keeps typed resolution notes visible after leaving Resolved', async () => {
    mockApi({ ...signedIn(RECRUIT) });
    renderApp('/issues/new');
    const user = userEvent.setup();

    await user.selectOptions(await screen.findByLabelText('Status'), 'RESOLVED');
    await user.type(screen.getByLabelText('Resolution notes'), 'Draft');
    await user.selectOptions(screen.getByLabelText('Status'), 'OPEN');
    expect(screen.getByLabelText('Resolution notes (optional)')).toHaveValue('Draft');
  });

  it('requires a severity and shows server errors on their field', async () => {
    mockApi({
      ...signedIn(RECRUIT),
      'POST /issues': () =>
        apiError(400, 'VALIDATION_ERROR', 'Validation failed', [
          { field: 'date', message: 'Must be on or after 2026-01-01' },
        ]),
    });
    renderApp('/issues/new');
    const user = userEvent.setup();

    await user.type(await screen.findByLabelText('Title'), 'Laptop will not boot');
    await user.type(screen.getByLabelText('Description'), 'Black screen after the BIOS logo.');
    await user.click(screen.getByRole('button', { name: 'Log issue' }));
    expect(await screen.findByText('Choose a severity')).toBeInTheDocument();

    await user.selectOptions(screen.getByLabelText('Severity'), 'LOW');
    await user.click(screen.getByRole('button', { name: 'Log issue' }));
    expect(await screen.findByText('Must be on or after 2026-01-01')).toBeInTheDocument();
  });

  it('edits only the changed fields and keeps notes visible after reopening', async () => {
    const issue = makeIssue(3, { status: 'RESOLVED', resolutionNotes: NOTES });
    const api = mockApi({
      ...signedIn(RECRUIT),
      'GET /issues': () => page([issue]),
      [`GET /issues/${issue.id}`]: () => Response.json({ data: issue }),
      [`PATCH /issues/${issue.id}`]: () => Response.json({ data: issue }),
    });
    renderApp(`/issues/${issue.id}/edit`);
    const user = userEvent.setup();

    await user.selectOptions(await screen.findByLabelText('Status'), 'IN_PROGRESS');
    expect(screen.getByLabelText('Resolution notes (optional)')).toHaveValue(NOTES);
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    await waitFor(() =>
      expect(api.callsTo(`PATCH /issues/${issue.id}`)[0]?.body).toEqual({ status: 'IN_PROGRESS' }),
    );
  });
});

describe('issue detail', () => {
  it('shows the resolution and says when an issue does not exist', async () => {
    const issue = makeIssue(4, {
      status: 'RESOLVED',
      resolutionNotes: NOTES,
      resolvedAt: '2026-12-02T10:00:00.000Z',
    });
    mockApi({
      ...signedIn(RECRUIT),
      [`GET /issues/${issue.id}`]: () => Response.json({ data: issue }),
    });
    const router = renderApp(`/issues/${issue.id}`);

    expect(await screen.findByRole('heading', { name: 'Issue number 4' })).toBeInTheDocument();
    expect(screen.getByText(NOTES)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Resolve' })).not.toBeInTheDocument();

    await router.navigate('/issues/bbbbbbbb-bbbb-4bbb-8bbb-999999999999');
    expect(await screen.findByRole('heading', { name: 'Issue not found' })).toBeInTheDocument();
  });
});
