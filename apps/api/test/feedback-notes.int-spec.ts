import { PostgreSqlContainer, type StartedPostgreSqlContainer } from '@testcontainers/postgresql';
import type { NestExpressApplication } from '@nestjs/platform-express';
import { Test } from '@nestjs/testing';
import {
  ApiErrorBody,
  AuthResponse,
  FeedbackListResponse,
  FeedbackResponse,
  NoteListResponse,
  NoteResponse,
  shiftIsoDate,
  todayIso,
} from '@onboarding-diary/shared';
import { execFileSync } from 'node:child_process';
import request, { type Response } from 'supertest';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { PrismaService } from '../src/database/prisma.service.js';
import { buildSeedData } from '../src/database/seed/seed-data.js';
import { DEFAULT_SEED_PASSWORDS, seed } from '../src/database/seed/seed.js';

const { feedback: SEEDED_FEEDBACK, notes: SEEDED_NOTES } = buildSeedData().recruitEntries;
const MISSING_ID = '00000000-0000-4000-8000-000000000000';

function expectError(res: Response, status: number, code: string): ApiErrorBody['error'] {
  expect(res.status).toBe(status);
  const { error } = ApiErrorBody.parse(res.body);
  expect(error.code).toBe(code);
  return error;
}

const newFeedback = (overrides: Record<string, unknown> = {}) => ({
  date: todayIso(),
  subject: 'Pairing sessions were great',
  type: 'POSITIVE',
  details: 'Pairing with the team lead helped me understand the codebase quickly.',
  ...overrides,
});

const newNote = (overrides: Record<string, unknown> = {}) => ({
  date: todayIso(),
  title: 'Deploy pipeline',
  content: '## Stages\n\n1. Build\n2. Canary\n3. **Full rollout**',
  tags: ['tooling', 'ci'],
  ...overrides,
});

describe('feedback and notes API', () => {
  let container: StartedPostgreSqlContainer;
  let app: NestExpressApplication;
  let http: () => ReturnType<typeof request>;
  const token: Record<'admin' | 'manager' | 'recruit' | 'loner', string> = {
    admin: '',
    manager: '',
    recruit: '',
    loner: '',
  };
  let recruitId: string;
  let lonerId: string;

  const as = (who: keyof typeof token) => ({
    get: (url: string) => http().get(url).set('Authorization', `Bearer ${token[who]}`),
    post: (url: string, body: object) =>
      http().post(url).set('Authorization', `Bearer ${token[who]}`).send(body),
    patch: (url: string, body: object) =>
      http().patch(url).set('Authorization', `Bearer ${token[who]}`).send(body),
    delete: (url: string) => http().delete(url).set('Authorization', `Bearer ${token[who]}`),
  });

  beforeAll(async () => {
    container = await new PostgreSqlContainer('postgres:16-alpine').start();
    process.env.DATABASE_URL = container.getConnectionUri();
    execFileSync('pnpm', ['exec', 'prisma', 'migrate', 'deploy'], { stdio: 'pipe' });

    const { AppModule } = await import('../src/app.module.js');
    const { setupApp } = await import('../src/setup-app.js');
    const moduleRef = await Test.createTestingModule({ imports: [AppModule] }).compile();
    app = moduleRef.createNestApplication<NestExpressApplication>();
    setupApp(app);
    await app.init();
    await seed(app.get(PrismaService), { passwords: DEFAULT_SEED_PASSWORDS });
    http = () => request(app.getHttpServer());

    for (const who of ['admin', 'manager', 'recruit'] as const) {
      const res = await http()
        .post('/api/v1/auth/login')
        .send({ email: `${who}@onboarding.local`, password: DEFAULT_SEED_PASSWORDS[who] })
        .expect(200);
      const body = AuthResponse.parse(res.body);
      token[who] = body.accessToken;
      if (who === 'recruit') recruitId = body.user.id;
    }
    // A recruit with no manager: in nobody's scope except their own and admins'.
    const res = await http()
      .post('/api/v1/auth/signup')
      .send({
        name: 'Lone Recruit',
        email: 'loner@example.com',
        password: 'solitary-path-2026',
        department: 'Finance',
        startDate: todayIso(),
      })
      .expect(201);
    const body = AuthResponse.parse(res.body);
    token.loner = body.accessToken;
    lonerId = body.user.id;
  });

  afterAll(async () => {
    await app?.close();
    await container?.stop();
  });

  describe('GET /feedback', () => {
    it('lists the recruit’s own feedback newest first', async () => {
      const body = FeedbackListResponse.parse(
        (await as('recruit').get('/api/v1/feedback').expect(200)).body,
      );
      expect(body).toMatchObject({ page: 1, pageSize: 20, total: SEEDED_FEEDBACK.length });
      const dates = body.data.map((f) => f.date);
      expect(dates).toEqual([...dates].sort().reverse());
      expect(body.data.every((f) => f.owner.id === recruitId)).toBe(true);
    });

    it('filters by type and date range, and sorts oldest first', async () => {
      const typed = FeedbackListResponse.parse(
        (await as('recruit').get('/api/v1/feedback?type=SUGGESTION,CONCERN').expect(200)).body,
      );
      expect(typed.total).toBe(SEEDED_FEEDBACK.filter((f) => f.type !== 'POSITIVE').length);
      expect(typed.data.every((f) => f.type !== 'POSITIVE')).toBe(true);

      const from = shiftIsoDate(todayIso(), { days: -15 });
      const recent = FeedbackListResponse.parse(
        (await as('recruit').get(`/api/v1/feedback?from=${from}&sort=date:asc`).expect(200)).body,
      );
      expect(recent.total).toBeGreaterThan(0);
      expect(recent.total).toBeLessThan(SEEDED_FEEDBACK.length);
      const dates = recent.data.map((f) => f.date);
      expect(dates.every((d) => d >= from)).toBe(true);
      expect(dates).toEqual([...dates].sort());
    });

    it.each([
      ['type=NEUTRAL', 'type.0'],
      ['sort=priority:desc', 'sort'],
      ['page=0', 'page'],
      ['from=2026-02-01&to=2026-01-01', 'to'],
      ['status=OPEN', 'status'],
    ])('rejects ?%s with 400 on %s', async (query, field) => {
      const error = expectError(
        await as('recruit').get(`/api/v1/feedback?${query}`),
        400,
        'VALIDATION_ERROR',
      );
      expect(error.details?.map((d) => d.field)).toContain(field);
    });

    it('shows every feedback type to the assigned manager and to admins only', async () => {
      const managed = FeedbackListResponse.parse(
        (await as('manager').get(`/api/v1/feedback?ownerId=${recruitId}`).expect(200)).body,
      );
      expect(managed.total).toBe(SEEDED_FEEDBACK.length);
      expect(new Set(managed.data.map((f) => f.type))).toEqual(
        new Set(['POSITIVE', 'SUGGESTION', 'CONCERN']),
      );
      expect(managed.data[0]?.owner).toEqual({ id: recruitId, name: 'Nimal Silva' });

      expectError(await as('manager').get(`/api/v1/feedback?ownerId=${lonerId}`), 404, 'NOT_FOUND');
      await as('admin').get(`/api/v1/feedback?ownerId=${lonerId}`).expect(200);
      const loner = FeedbackListResponse.parse(
        (await as('loner').get(`/api/v1/feedback?ownerId=${recruitId}`).expect(200)).body,
      );
      expect(loner.total).toBe(0);
    });
  });

  describe('feedback create, read, update and delete', () => {
    it('validates the body and the entry date', async () => {
      const invalid = expectError(
        await as('loner').post(
          '/api/v1/feedback',
          newFeedback({ subject: 'ab', details: 'short', type: 'NEUTRAL' }),
        ),
        400,
        'VALIDATION_ERROR',
      );
      expect(invalid.details?.map((d) => d.field).sort()).toEqual(['details', 'subject', 'type']);

      const tooEarly = expectError(
        await as('loner').post(
          '/api/v1/feedback',
          newFeedback({ date: shiftIsoDate(todayIso(), { days: -31 }) }),
        ),
        400,
        'VALIDATION_ERROR',
      );
      expect(tooEarly.details?.[0]?.field).toBe('date');

      const created = FeedbackResponse.parse(
        (
          await as('loner')
            .post('/api/v1/feedback', newFeedback({ subject: '  Pairing  ' }))
            .expect(201)
        ).body,
      ).data;
      expect(created).toMatchObject({ owner: { id: lonerId }, subject: 'Pairing' });
    });

    it('returns 403 to managers and admins who try to write', async () => {
      expectError(await as('manager').post('/api/v1/feedback', newFeedback()), 403, 'FORBIDDEN');
      expectError(await as('admin').post('/api/v1/feedback', newFeedback()), 403, 'FORBIDDEN');
    });

    it('applies the scope rule to reads and the owner-only rule to writes', async () => {
      const item = FeedbackResponse.parse(
        (await as('recruit').post('/api/v1/feedback', newFeedback()).expect(201)).body,
      ).data;
      const url = `/api/v1/feedback/${item.id}`;

      await as('manager').get(url).expect(200);
      await as('admin').get(url).expect(200);
      expectError(await as('loner').get(url), 404, 'NOT_FOUND');
      expectError(await as('recruit').get(`/api/v1/feedback/${MISSING_ID}`), 404, 'NOT_FOUND');

      expectError(await as('loner').patch(url, { type: 'CONCERN' }), 404, 'NOT_FOUND');
      expectError(await as('manager').patch(url, { type: 'CONCERN' }), 403, 'FORBIDDEN');
      expectError(await as('loner').delete(url), 404, 'NOT_FOUND');
      expectError(await as('admin').delete(url), 403, 'FORBIDDEN');

      const updated = FeedbackResponse.parse(
        (await as('recruit').patch(url, { type: 'CONCERN' }).expect(200)).body,
      ).data;
      expect(updated).toMatchObject({ type: 'CONCERN', subject: item.subject });
      expectError(await as('recruit').patch(url, { details: 'short' }), 400, 'VALIDATION_ERROR');

      await as('recruit').delete(url).expect(204);
      expectError(await as('recruit').get(url), 404, 'NOT_FOUND');
    });
  });

  describe('GET /notes', () => {
    it('lists the recruit’s own notes newest first', async () => {
      const body = NoteListResponse.parse(
        (await as('recruit').get('/api/v1/notes').expect(200)).body,
      );
      expect(body.total).toBe(SEEDED_NOTES.length);
      const dates = body.data.map((n) => n.date);
      expect(dates).toEqual([...dates].sort().reverse());
    });

    it('filters by tag, case-insensitive text in the title or content, and dates', async () => {
      const til = NoteListResponse.parse(
        (await as('recruit').get('/api/v1/notes?tag=til').expect(200)).body,
      );
      expect(til.total).toBe(SEEDED_NOTES.filter((n) => n.tags.includes('til')).length);
      expect(til.data.every((n) => n.tags.includes('til'))).toBe(true);

      const byContent = NoteListResponse.parse(
        (await as('recruit').get('/api/v1/notes?q=KAFKA').expect(200)).body,
      );
      expect(byContent.data.map((n) => n.title)).toContain('Payments service architecture');

      const byTitle = NoteListResponse.parse(
        (await as('recruit').get('/api/v1/notes?q=who%20to%20ask').expect(200)).body,
      );
      expect(byTitle.data.map((n) => n.title)).toEqual(['Team structure and who to ask']);

      const none = NoteListResponse.parse(
        (await as('recruit').get('/api/v1/notes?q=kafka&tag=team').expect(200)).body,
      );
      expect(none.total).toBe(0);

      const to = shiftIsoDate(todayIso(), { days: -24 });
      const old = NoteListResponse.parse(
        (await as('recruit').get(`/api/v1/notes?to=${to}`).expect(200)).body,
      );
      expect(old.data.every((n) => n.date <= to)).toBe(true);
    });

    it('treats LIKE wildcards in q as plain text', async () => {
      for (const q of ['%', '_', '\\']) {
        const body = NoteListResponse.parse(
          (
            await as('recruit')
              .get(`/api/v1/notes?q=${encodeURIComponent(q)}`)
              .expect(200)
          ).body,
        );
        expect(body.data.every((n) => `${n.title}${n.content}`.includes(q))).toBe(true);
      }
      const literal = NoteResponse.parse(
        (
          await as('loner')
            .post('/api/v1/notes', newNote({ title: '100% done_today' }))
            .expect(201)
        ).body,
      ).data;
      const found = NoteListResponse.parse(
        (
          await as('loner')
            .get(`/api/v1/notes?q=${encodeURIComponent('0% done_')}`)
            .expect(200)
        ).body,
      );
      expect(found.data.map((n) => n.id)).toEqual([literal.id]);
    });

    it.each([
      [`q=${'x'.repeat(51)}`, 'q'],
      ['q=', 'q'],
      [`tag=${'x'.repeat(51)}`, 'tag'],
      ['sort=title:asc', 'sort'],
      ['type=POSITIVE', 'type'],
    ])('rejects ?%s with 400 on %s', async (query, field) => {
      const error = expectError(
        await as('recruit').get(`/api/v1/notes?${query}`),
        400,
        'VALIDATION_ERROR',
      );
      expect(error.details?.map((d) => d.field)).toContain(field);
    });

    it('lets a manager list an assigned recruit’s notes, but 404s for anyone else', async () => {
      const all = NoteListResponse.parse(
        (await as('manager').get('/api/v1/notes').expect(200)).body,
      );
      expect(all.total).toBe(SEEDED_NOTES.length);
      expectError(await as('manager').get(`/api/v1/notes?ownerId=${lonerId}`), 404, 'NOT_FOUND');
    });
  });

  describe('notes create, read, update and delete', () => {
    it('validates tags', async () => {
      const error = expectError(
        await as('loner').post('/api/v1/notes', newNote({ tags: ['Tooling', 'ci', 'ci'] })),
        400,
        'VALIDATION_ERROR',
      );
      expect(error.details?.map((d) => d.field).sort()).toEqual(['tags', 'tags.0']);
      expectError(
        await as('loner').post('/api/v1/notes', { ...newNote(), tags: undefined }),
        400,
        'VALIDATION_ERROR',
      );
    });

    it('returns 403 to managers and admins who try to write', async () => {
      expectError(await as('manager').post('/api/v1/notes', newNote()), 403, 'FORBIDDEN');
      expectError(await as('admin').post('/api/v1/notes', newNote()), 403, 'FORBIDDEN');
    });

    it('stores Markdown as written and applies the scope and owner rules', async () => {
      const note = NoteResponse.parse(
        (await as('recruit').post('/api/v1/notes', newNote()).expect(201)).body,
      ).data;
      expect(note).toMatchObject({ content: newNote().content, tags: ['tooling', 'ci'] });
      const url = `/api/v1/notes/${note.id}`;

      await as('manager').get(url).expect(200);
      expectError(await as('loner').get(url), 404, 'NOT_FOUND');
      expectError(await as('loner').patch(url, { tags: [] }), 404, 'NOT_FOUND');
      expectError(await as('admin').patch(url, { tags: [] }), 403, 'FORBIDDEN');

      const updated = NoteResponse.parse(
        (await as('recruit').patch(url, { tags: [] }).expect(200)).body,
      ).data;
      expect(updated).toMatchObject({ tags: [], title: note.title });

      await as('recruit').delete(url).expect(204);
      expectError(await as('recruit').delete(url), 404, 'NOT_FOUND');
    });
  });
});
