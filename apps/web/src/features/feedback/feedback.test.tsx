import type { Feedback } from '@onboarding-diary/shared';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { localTodayIso } from '../../lib/dates';
import { MANAGER, mockApi, RECRUIT, signedIn } from '../../test/mock-api';
import { renderApp } from '../../test/render-app';

function makeFeedback(n: number, overrides: Partial<Feedback> = {}): Feedback {
  return {
    id: `bbbbbbbb-bbbb-4bbb-8bbb-${String(n).padStart(12, '0')}`,
    owner: { id: RECRUIT.id, name: RECRUIT.name },
    date: localTodayIso(),
    subject: `Feedback number ${n}`,
    type: 'POSITIVE',
    details: 'The buddy system was very helpful.',
    createdAt: '2026-12-01T10:00:00.000Z',
    updatedAt: '2026-12-01T10:00:00.000Z',
    ...overrides,
  };
}

const page = (data: Feedback[], total = data.length) =>
  Response.json({ data, page: 1, pageSize: 20, total });

const table = () => within(screen.getByRole('table'));

describe('feedback list', () => {
  it('shows coloured type chips and filters by type in the URL', async () => {
    const items = [
      makeFeedback(1),
      makeFeedback(2, { type: 'SUGGESTION' }),
      makeFeedback(3, { type: 'CONCERN' }),
    ];
    const api = mockApi({ ...signedIn(RECRUIT), 'GET /feedback': () => page(items) });
    const router = renderApp('/feedback');
    const user = userEvent.setup();

    expect(await screen.findByRole('table')).toBeInTheDocument();
    expect(table().getByText('Positive')).toHaveClass('bg-emerald-50');
    expect(table().getByText('Suggestion')).toHaveClass('bg-sky-50');
    expect(table().getByText('Concern')).toHaveClass('bg-amber-50');
    expect(table().getByRole('link', { name: 'Feedback number 1' })).toHaveAttribute(
      'href',
      `/feedback/${items[0]!.id}`,
    );

    await user.selectOptions(screen.getByLabelText('Type'), 'CONCERN');
    await user.selectOptions(screen.getByLabelText('Sort by'), 'date:asc');
    await waitFor(() => expect(router.state.location.search).toBe('?type=CONCERN&sort=date%3Aasc'));
    await waitFor(() => expect(api.calls.at(-1)?.query).toBe('type=CONCERN&sort=date%3Aasc'));
  });

  it('deletes feedback only after confirmation', async () => {
    let items = [makeFeedback(1)];
    const api = mockApi({
      ...signedIn(RECRUIT),
      'GET /feedback': () => page(items),
      [`DELETE /feedback/${items[0]!.id}`]: () => {
        items = [];
        return new Response(null, { status: 204 });
      },
    });
    renderApp('/feedback');
    const user = userEvent.setup();

    await screen.findByRole('table');
    await user.click(table().getByRole('button', { name: 'Delete Feedback number 1' }));
    const dialog = screen.getByRole('dialog', { name: 'Delete feedback?' });
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    expect(api.callsTo(`DELETE /feedback/${makeFeedback(1).id}`)).toHaveLength(0);

    await user.click(table().getByRole('button', { name: 'Delete Feedback number 1' }));
    await user.click(screen.getByRole('button', { name: 'Delete' }));
    expect(await screen.findByText('Feedback deleted')).toBeInTheDocument();
    expect(
      await screen.findByText('No feedback yet. Share how onboarding is going!'),
    ).toBeInTheDocument();
  });

  it.each(['/feedback', '/feedback/new', '/notes', '/notes/new'])(
    'is not available to managers at %s',
    async (path) => {
      mockApi(signedIn(MANAGER));
      renderApp(path);
      expect(await screen.findByRole('heading', { name: 'Access denied' })).toBeInTheDocument();
    },
  );
});

describe('feedback form', () => {
  it('adds feedback with the segmented type control', async () => {
    const api = mockApi({
      ...signedIn(RECRUIT),
      'GET /feedback': () => page([]),
      'POST /feedback': ({ body }) =>
        Response.json({ data: makeFeedback(9, body as Partial<Feedback>) }, { status: 201 }),
    });
    const router = renderApp('/feedback?type=CONCERN');
    const user = userEvent.setup();

    await user.click((await screen.findAllByRole('link', { name: /New feedback/ }))[0]!);
    expect(await screen.findByRole('heading', { name: 'Add feedback' })).toBeInTheDocument();
    expect(screen.getByLabelText('Date')).toHaveValue(localTodayIso());
    const type = screen.getByRole('group', { name: 'Type' });
    expect(within(type).getAllByRole('radio')).toHaveLength(3);
    expect(within(type).getByRole('radio', { name: 'Positive' })).not.toBeChecked();

    await user.type(screen.getByLabelText('Subject'), 'ab');
    await user.type(screen.getByLabelText('Details'), 'too short');
    await user.click(screen.getByRole('button', { name: 'Add feedback' }));
    expect(await screen.findByText('Must be at least 3 characters')).toBeInTheDocument();
    expect(screen.getByText('Choose a type')).toBeInTheDocument();
    expect(screen.getByText('Must be at least 10 characters')).toBeInTheDocument();
    expect(api.callsTo('POST /feedback')).toHaveLength(0);

    await user.type(screen.getByLabelText('Subject'), 'out meetings');
    await user.type(screen.getByLabelText('Details'), ' in week one');
    await user.click(within(type).getByRole('radio', { name: 'Concern' }));
    expect(within(type).getByRole('radio', { name: 'Concern' })).toBeChecked();
    await user.click(screen.getByRole('button', { name: 'Add feedback' }));

    expect(await screen.findByText('Feedback added')).toBeInTheDocument();
    await waitFor(() => expect(router.state.location.pathname).toBe('/feedback'));
    expect(router.state.location.search).toBe('?type=CONCERN');
    expect(api.callsTo('POST /feedback')[0]?.body).toEqual({
      date: localTodayIso(),
      subject: 'about meetings',
      type: 'CONCERN',
      details: 'too short in week one',
    });
  });

  it('edits only the changed fields', async () => {
    const feedback = makeFeedback(3, { type: 'SUGGESTION' });
    const api = mockApi({
      ...signedIn(RECRUIT),
      [`GET /feedback/${feedback.id}`]: () => Response.json({ data: feedback }),
      [`PATCH /feedback/${feedback.id}`]: ({ body }) =>
        Response.json({ data: { ...feedback, ...(body as object) } }),
      'GET /feedback': () => page([feedback]),
    });
    const router = renderApp(`/feedback/${feedback.id}/edit`);
    const user = userEvent.setup();

    const positive = await screen.findByRole('radio', { name: 'Positive' });
    expect(screen.getByRole('radio', { name: 'Suggestion' })).toBeChecked();
    expect(screen.getByRole('button', { name: 'Save changes' })).toBeDisabled();
    await user.click(positive);
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByText('Feedback saved')).toBeInTheDocument();
    await waitFor(() => expect(router.state.location.pathname).toBe('/feedback'));
    expect(api.callsTo(`PATCH /feedback/${feedback.id}`)[0]?.body).toEqual({ type: 'POSITIVE' });
  });
});

describe('feedback detail', () => {
  it('shows feedback and deletes it', async () => {
    const feedback = makeFeedback(4, { type: 'CONCERN', details: 'Line one\nLine two' });
    const api = mockApi({
      ...signedIn(RECRUIT),
      [`GET /feedback/${feedback.id}`]: () => Response.json({ data: feedback }),
      [`DELETE /feedback/${feedback.id}`]: () => new Response(null, { status: 204 }),
      'GET /feedback': () => page([]),
    });
    const router = renderApp(`/feedback/${feedback.id}`);
    const user = userEvent.setup();

    expect(await screen.findByRole('heading', { name: 'Feedback number 4' })).toBeInTheDocument();
    expect(screen.getByText(/Line one/)).toHaveTextContent('Line one Line two');
    expect(screen.getByText('Concern')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Delete' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Delete' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/feedback'));
    expect(api.callsTo(`DELETE /feedback/${feedback.id}`)).toHaveLength(1);
  });

  it('says when feedback does not exist', async () => {
    mockApi(signedIn(RECRUIT));
    renderApp('/feedback/bbbbbbbb-bbbb-4bbb-8bbb-000000000999');
    expect(await screen.findByText('Feedback not found')).toBeInTheDocument();
  });
});
