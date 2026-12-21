import type { Note } from '@onboarding-diary/shared';
import { focusManager } from '@tanstack/react-query';
import { act, cleanup, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import { clearAccessToken } from '../../lib/api';
import { localTodayIso } from '../../lib/dates';
import { mockApi, RECRUIT, signedIn } from '../../test/mock-api';
import { renderApp } from '../../test/render-app';
import { excerpt } from './note-format';
import { noteDraftKey } from './note-draft';

function makeNote(n: number, overrides: Partial<Note> = {}): Note {
  return {
    id: `cccccccc-cccc-4ccc-8ccc-${String(n).padStart(12, '0')}`,
    owner: { id: RECRUIT.id, name: RECRUIT.name },
    date: localTodayIso(),
    title: `Note number ${n}`,
    content: '## Heading\n\nSome **bold** text.',
    tags: ['team', 'til'],
    createdAt: '2026-12-01T10:00:00.000Z',
    updatedAt: '2026-12-01T10:00:00.000Z',
    ...overrides,
  };
}

const page = (data: Note[], total = data.length) =>
  Response.json({ data, page: 1, pageSize: 20, total });

const UNSAFE = [
  'Hello **world**',
  '',
  '<script>window.hacked = true</script>',
  '<img src="x" onerror="window.hacked = true">',
  '',
  '[click me](javascript:alert(1)) and [docs](https://example.com)',
].join('\n');

async function expectSanitized(root: HTMLElement) {
  // The renderer is lazy-loaded, so wait for it before inspecting the output.
  expect((await within(root).findByText('world')).tagName).toBe('STRONG');
  expect(root.querySelector('script, img[onerror], [onerror]')).toBeNull();
  expect(within(root).getByText('click me').closest('a')?.getAttribute('href') ?? '').not.toMatch(
    /javascript/i,
  );
  expect(within(root).getByRole('link', { name: 'docs' })).toHaveAttribute(
    'href',
    'https://example.com',
  );
}

beforeEach(() => localStorage.clear());

describe('note list', () => {
  it('shows tag chips and filters by tag and search text', async () => {
    const notes = [makeNote(1), makeNote(2, { tags: [] })];
    const api = mockApi({ ...signedIn(RECRUIT), 'GET /notes': () => page(notes) });
    const router = renderApp('/notes');
    const user = userEvent.setup();

    const first = await screen.findByRole('article', { name: 'Note number 1' });
    expect(within(first).getByText('Heading Some bold text.')).toBeInTheDocument();
    await user.click(within(first).getByRole('button', { name: 'Show notes tagged team' }));
    await waitFor(() => expect(router.state.location.search).toBe('?tag=team'));
    expect(screen.getAllByLabelText('Tag')[0]).toHaveValue('team');

    await user.type(screen.getAllByLabelText('Search')[0]!, '  VPN Setup ');
    await waitFor(() => expect(router.state.location.search).toBe('?tag=team&q=VPN+Setup'));
    await waitFor(() => expect(api.calls.at(-1)?.query).toBe('q=VPN+Setup&tag=team'));
    // Only the final text was sent, not one request per keystroke.
    expect(api.callsTo('GET /notes').filter((c) => c.query.startsWith('q=V'))).toHaveLength(1);

    await user.click(screen.getAllByRole('button', { name: 'Clear filters' })[0]!);
    await waitFor(() => expect(router.state.location.search).toBe(''));
    expect(screen.getAllByLabelText('Search')[0]).toHaveValue('');
  });

  it('says when no notes match', async () => {
    mockApi({ ...signedIn(RECRUIT), 'GET /notes': () => page([]) });
    renderApp('/notes?tag=nothing');
    expect(await screen.findByText('No notes match these filters.')).toBeInTheDocument();
  });

  it('applies search text typed in the filter sheet when it closes', async () => {
    mockApi({ ...signedIn(RECRUIT), 'GET /notes': () => page([makeNote(1)]) });
    const router = renderApp('/notes');
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Filters' }));
    const sheet = within(await screen.findByRole('dialog', { name: 'Filter notes' }));
    await user.type(sheet.getByLabelText('Search'), 'vpn');
    await user.click(sheet.getByRole('button', { name: 'Show results' }));
    await waitFor(() => expect(router.state.location.search).toBe('?q=vpn'));
  });
});

describe('note editor', () => {
  it('adds a note with Markdown preview and lowercased tag chips, then clears the draft', async () => {
    const api = mockApi({
      ...signedIn(RECRUIT),
      'GET /notes': () => page([]),
      'POST /notes': ({ body }) =>
        Response.json({ data: makeNote(9, body as Partial<Note>) }, { status: 201 }),
    });
    const router = renderApp('/notes/new');
    const user = userEvent.setup();

    await user.type(await screen.findByLabelText('Title'), 'Architecture overview');
    const content = screen.getByLabelText('Content');
    await user.click(content);
    await user.paste(UNSAFE);
    expect(localStorage.getItem(noteDraftKey(RECRUIT.id))).toContain('Architecture overview');

    await user.click(screen.getByRole('tab', { name: 'Preview' }));
    await expectSanitized(screen.getByRole('tabpanel', { name: 'Preview' }));
    await user.click(screen.getByRole('tab', { name: 'Write' }));

    const tags = screen.getByLabelText('Tags (optional)');
    await user.type(tags, 'Team{Enter}TIL,bad tag{Enter}');
    expect(screen.getByText('"bad tag": Use lowercase letters, numbers and hyphens')).toBeVisible();
    await user.clear(tags);
    await user.type(tags, 'tooling{Enter}team{Enter}');
    const chips = within(screen.getByRole('list', { name: 'Selected tags' }));
    expect(chips.getAllByRole('listitem').map((li) => li.textContent)).toEqual([
      'team',
      'til',
      'tooling',
    ]);
    await user.click(chips.getByRole('button', { name: 'Remove tag til' }));

    await user.click(screen.getByRole('button', { name: 'Add note' }));
    expect(await screen.findByText('Note added')).toBeInTheDocument();
    await waitFor(() => expect(router.state.location.pathname).toBe('/notes'));
    expect(api.callsTo('POST /notes')[0]?.body).toEqual({
      date: localTodayIso(),
      title: 'Architecture overview',
      content: UNSAFE,
      tags: ['team', 'tooling'],
    });
    expect(localStorage.getItem(noteDraftKey(RECRUIT.id))).toBeNull();
  });

  it('restores an autosaved draft and can discard it', async () => {
    mockApi({ ...signedIn(RECRUIT), 'GET /notes': () => page([]) });
    renderApp('/notes/new');
    const user = userEvent.setup();

    await user.type(await screen.findByLabelText('Title'), 'Half-written');
    await user.type(screen.getByLabelText('Tags (optional)'), 'wip{Enter}');
    expect(await screen.findByText('Draft saved on this device.')).toBeInTheDocument();
    cleanup();

    // A fresh page load: new session, same browser storage.
    clearAccessToken();
    mockApi({ ...signedIn(RECRUIT), 'GET /notes': () => page([]) });
    renderApp('/notes/new');
    expect(await screen.findByText(/Restored your unsaved draft/)).toBeInTheDocument();
    expect(screen.getByLabelText('Title')).toHaveValue('Half-written');
    expect(screen.getByRole('button', { name: 'Remove tag wip' })).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Discard draft' }));
    expect(screen.getByLabelText('Title')).toHaveValue('');
    expect(screen.queryByText(/Restored your unsaved draft/)).not.toBeInTheDocument();
    expect(localStorage.getItem(noteDraftKey(RECRUIT.id))).toBeNull();
  });

  it('removes the draft when every edit is undone', async () => {
    mockApi({ ...signedIn(RECRUIT), 'GET /notes': () => page([]) });
    renderApp('/notes/new');
    const user = userEvent.setup();

    const title = await screen.findByLabelText('Title');
    await user.type(title, 'Oops');
    expect(localStorage.getItem(noteDraftKey(RECRUIT.id))).toContain('Oops');
    await user.clear(title);
    await waitFor(() => expect(localStorage.getItem(noteDraftKey(RECRUIT.id))).toBeNull());
  });

  it("keeps another tab's draft when every edit is undone", async () => {
    mockApi({ ...signedIn(RECRUIT), 'GET /notes': () => page([]) });
    renderApp('/notes/new');
    const user = userEvent.setup();
    const key = noteDraftKey(RECRUIT.id);

    const title = await screen.findByLabelText('Title');
    await user.type(title, 'Oops');
    const other = {
      values: { date: '2026-12-01', title: 'Other tab', content: '', tags: [] },
      savedAt: '2026-12-01T09:00:00.000Z',
      baseUpdatedAt: null,
    };
    localStorage.setItem(key, JSON.stringify(other));
    await user.clear(title);
    await waitFor(() => expect(title).toHaveValue(''));
    expect(localStorage.getItem(key)).toContain('Other tab');
  });

  it('edits only the changed fields and ignores drafts of an older version', async () => {
    const note = makeNote(3);
    localStorage.setItem(
      noteDraftKey(RECRUIT.id, note.id),
      JSON.stringify({
        values: { ...note, title: 'Stale draft' },
        savedAt: '2026-11-30T10:00:00.000Z',
        baseUpdatedAt: '2026-11-30T09:00:00.000Z',
      }),
    );
    const api = mockApi({
      ...signedIn(RECRUIT),
      [`GET /notes/${note.id}`]: () => Response.json({ data: note }),
      [`PATCH /notes/${note.id}`]: ({ body }) =>
        Response.json({ data: { ...note, ...(body as object) } }),
      'GET /notes': () => page([note]),
    });
    const router = renderApp(`/notes/${note.id}/edit`);
    const user = userEvent.setup();

    expect(await screen.findByLabelText('Title')).toHaveValue('Note number 3');
    expect(screen.queryByText(/Restored your unsaved draft/)).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Save changes' })).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Remove tag team' }));
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    expect(await screen.findByText('Note saved')).toBeInTheDocument();
    await waitFor(() => expect(router.state.location.pathname).toBe('/notes'));
    expect(api.callsTo(`PATCH /notes/${note.id}`)[0]?.body).toEqual({ tags: ['til'] });
    expect(localStorage.getItem(noteDraftKey(RECRUIT.id, note.id))).toBeNull();
  });

  it('keeps fields edited elsewhere after the note is refetched', async () => {
    const note = makeNote(5);
    let current = note;
    const api = mockApi({
      ...signedIn(RECRUIT),
      [`GET /notes/${note.id}`]: () => Response.json({ data: current }),
      [`PATCH /notes/${note.id}`]: ({ body }) =>
        Response.json({ data: { ...current, ...(body as object) } }),
      'GET /notes': () => page([note]),
    });
    renderApp(`/notes/${note.id}/edit`);
    const user = userEvent.setup();

    const title = await screen.findByLabelText('Title');
    // Another tab changes the content; this tab picks it up on refocus.
    current = { ...note, content: 'Edited in another tab', updatedAt: '2026-12-02T10:00:00.000Z' };
    act(() => {
      focusManager.setFocused(false);
      focusManager.setFocused(true);
    });
    focusManager.setFocused(undefined);
    await waitFor(() => expect(api.callsTo(`GET /notes/${note.id}`).length).toBeGreaterThan(1));

    await user.clear(title);
    await user.type(title, 'Renamed');
    await user.click(screen.getByRole('button', { name: 'Save changes' }));
    await waitFor(() =>
      expect(api.callsTo(`PATCH /notes/${note.id}`)[0]?.body).toEqual({ title: 'Renamed' }),
    );
  });

  it('does not save while an invalid tag is left in the tag field', async () => {
    const api = mockApi({ ...signedIn(RECRUIT), 'GET /notes': () => page([]) });
    renderApp('/notes/new');
    const user = userEvent.setup();

    await user.type(await screen.findByLabelText('Title'), 'Tagged');
    await user.type(screen.getByLabelText('Content'), 'Body');
    await user.type(screen.getByLabelText('Tags (optional)'), 'bad tag');
    await user.click(screen.getByRole('button', { name: 'Add note' }));
    expect(screen.getByText('"bad tag": Use lowercase letters, numbers and hyphens')).toBeVisible();
    expect(api.callsTo('POST /notes')).toHaveLength(0);
  });

  it('requires a title and content', async () => {
    const api = mockApi(signedIn(RECRUIT));
    renderApp('/notes/new');
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Add note' }));
    expect(await screen.findAllByText('Required')).toHaveLength(2);
    expect(api.callsTo('POST /notes')).toHaveLength(0);
  });
});

describe('note detail', () => {
  it('renders Markdown sanitized and deletes the note', async () => {
    const note = makeNote(4, { content: UNSAFE });
    const api = mockApi({
      ...signedIn(RECRUIT),
      [`GET /notes/${note.id}`]: () => Response.json({ data: note }),
      [`DELETE /notes/${note.id}`]: () => new Response(null, { status: 204 }),
      'GET /notes': () => page([]),
    });
    const router = renderApp(`/notes/${note.id}`);
    const user = userEvent.setup();

    expect(await screen.findByRole('heading', { name: 'Note number 4' })).toBeInTheDocument();
    await expectSanitized(document.body);
    expect(screen.getByText('#team')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Delete' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Delete' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/notes'));
    expect(api.callsTo(`DELETE /notes/${note.id}`)).toHaveLength(1);
  });
});

describe('excerpt', () => {
  it('strips Markdown syntax', () => {
    expect(excerpt('# Title\n\n- **one** and [a link](https://x.y)\n> `code`')).toBe(
      'Title one and a link code',
    );
  });

  it('drops raw HTML tags, which the renderer never shows', () => {
    expect(excerpt('Hi <script>x</script><img src=x onerror=y> there')).toBe('Hi x there');
  });
});
