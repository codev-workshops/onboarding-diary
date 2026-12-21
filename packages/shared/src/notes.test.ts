import { describe, expect, it } from 'vitest';
import { todayIso } from './dates.js';
import { CreateNoteRequest, NoteListQuery, UpdateNoteRequest } from './notes.js';

const VALID = {
  date: todayIso(),
  title: 'Payments architecture',
  content: '## Flow\n\nGateway → payments service',
  tags: ['architecture', 'til'],
};

const fields = (r: { success: boolean; error?: { issues: { path: PropertyKey[] }[] } }) =>
  r.error?.issues.map((i) => i.path.join('.')) ?? [];

describe('CreateNoteRequest', () => {
  it('accepts a one-character title, an empty tag list and 10 000 characters of content', () => {
    expect(
      CreateNoteRequest.safeParse({ ...VALID, title: 'x', tags: [], content: 'x'.repeat(10_000) })
        .success,
    ).toBe(true);
    expect(CreateNoteRequest.safeParse({ ...VALID, content: 'x'.repeat(10_001) }).success).toBe(
      false,
    );
  });

  it('requires a title, content and the tags field', () => {
    const r = CreateNoteRequest.safeParse({ date: VALID.date, title: ' ', content: '' });
    expect(fields(r).sort()).toEqual(['content', 'tags', 'title']);
  });

  it.each([
    [['Architecture'], 'tags.0'],
    [['two words'], 'tags.0'],
    [[''], 'tags.0'],
    [['x'.repeat(31)], 'tags.0'],
    [['team', 'team'], 'tags'],
    [Array.from({ length: 11 }, (_, i) => `tag-${i}`), 'tags'],
  ])('rejects tags %o on %s', (tags, field) => {
    expect(fields(CreateNoteRequest.safeParse({ ...VALID, tags }))).toContain(field);
  });

  it('allows partial updates', () => {
    expect(UpdateNoteRequest.parse({ tags: [] })).toEqual({ tags: [] });
  });
});

describe('NoteListQuery', () => {
  it('applies defaults and trims search text', () => {
    expect(NoteListQuery.parse({})).toEqual({ page: 1, pageSize: 20, sort: 'date:desc' });
    expect(NoteListQuery.parse({ q: ' kafka ', tag: 'til' })).toMatchObject({
      q: 'kafka',
      tag: 'til',
    });
  });

  it.each([
    [{ q: 'x'.repeat(51) }, 'q'],
    [{ q: '  ' }, 'q'],
    [{ tag: 'x'.repeat(51) }, 'tag'],
    [{ sort: 'title:asc' }, 'sort'],
    [{ type: 'POSITIVE' }, ''],
  ])('rejects %o on %s', (query, field) => {
    expect(fields(NoteListQuery.safeParse(query))).toContain(field);
  });
});
