import { PostgreSqlContainer, type StartedPostgreSqlContainer } from '@testcontainers/postgresql';
import type { NestExpressApplication } from '@nestjs/platform-express';
import { Test } from '@nestjs/testing';
import {
  ApiErrorBody,
  AuthResponse,
  shiftIsoDate,
  TaskListResponse,
  TaskResponse,
  todayIso,
} from '@onboarding-diary/shared';
import { execFileSync } from 'node:child_process';
import request, { type Response } from 'supertest';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { PrismaService } from '../src/database/prisma.service.js';
import { buildSeedData } from '../src/database/seed/seed-data.js';
import { DEFAULT_SEED_PASSWORDS, seed } from '../src/database/seed/seed.js';

const SEEDED_TASKS = buildSeedData().recruitEntries.tasks;
const MISSING_ID = '00000000-0000-4000-8000-000000000000';

function expectError(res: Response, status: number, code: string): ApiErrorBody['error'] {
  expect(res.status).toBe(status);
  const { error } = ApiErrorBody.parse(res.body);
  expect(error.code).toBe(code);
  return error;
}

const newTask = (overrides: Record<string, unknown> = {}) => ({
  date: todayIso(),
  title: 'Read the architecture docs',
  description: 'Focus on the payments service',
  category: 'DOCUMENTATION',
  status: 'TODO',
  priority: 'MEDIUM',
  ...overrides,
});

describe('tasks API', () => {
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

  describe('GET /tasks', () => {
    it('lists the recruit’s own tasks newest first, 20 per page', async () => {
      const res = await as('recruit').get('/api/v1/tasks').expect(200);
      const body = TaskListResponse.parse(res.body);
      expect(body).toMatchObject({ page: 1, pageSize: 20, total: SEEDED_TASKS.length });
      expect(body.data).toHaveLength(Math.min(20, SEEDED_TASKS.length));
      const dates = body.data.map((t) => t.date);
      expect(dates).toEqual([...dates].sort().reverse());
      expect(body.data.every((t) => t.owner.id === recruitId)).toBe(true);
    });

    it('filters by status, category, priority and date range, and sorts', async () => {
      const done = TaskListResponse.parse(
        (await as('recruit').get('/api/v1/tasks?status=DONE&pageSize=100').expect(200)).body,
      );
      expect(done.total).toBe(SEEDED_TASKS.filter((t) => t.status === 'DONE').length);
      expect(done.data.every((t) => t.status === 'DONE')).toBe(true);

      const mixed = TaskListResponse.parse(
        (
          await as('recruit')
            .get('/api/v1/tasks?category=SETUP,TRAINING&priority=HIGH&pageSize=100')
            .expect(200)
        ).body,
      );
      expect(mixed.total).toBe(
        SEEDED_TASKS.filter(
          (t) => ['SETUP', 'TRAINING'].includes(t.category) && t.priority === 'HIGH',
        ).length,
      );

      const from = shiftIsoDate(todayIso(), { days: -7 });
      const recent = TaskListResponse.parse(
        (await as('recruit').get(`/api/v1/tasks?from=${from}&pageSize=100`).expect(200)).body,
      );
      expect(recent.data.every((t) => t.date >= from)).toBe(true);

      const byPriority = TaskListResponse.parse(
        (await as('recruit').get('/api/v1/tasks?sort=priority:desc&pageSize=100').expect(200)).body,
      );
      const rank = { HIGH: 0, MEDIUM: 1, LOW: 2 };
      const ranks = byPriority.data.map((t) => rank[t.priority]);
      expect(ranks).toEqual([...ranks].sort());
    });

    it('paginates without overlap', async () => {
      const page1 = TaskListResponse.parse(
        (await as('recruit').get('/api/v1/tasks?pageSize=5').expect(200)).body,
      );
      const page2 = TaskListResponse.parse(
        (await as('recruit').get('/api/v1/tasks?pageSize=5&page=2').expect(200)).body,
      );
      const ids = new Set([...page1.data, ...page2.data].map((t) => t.id));
      expect(ids.size).toBe(10);
    });

    it.each([
      ['status=NOPE', 'status.0'],
      ['pageSize=101', 'pageSize'],
      ['sort=title:asc', 'sort'],
      ['from=2026-02-01&to=2026-01-01', 'to'],
      ['colour=red', 'colour'],
    ])('rejects ?%s with 400 on %s', async (query, field) => {
      const error = expectError(
        await as('recruit').get(`/api/v1/tasks?${query}`),
        400,
        'VALIDATION_ERROR',
      );
      expect(error.details?.map((d) => d.field)).toContain(field);
    });

    it('ignores ownerId for recruits', async () => {
      const res = await as('loner').get(`/api/v1/tasks?ownerId=${recruitId}`).expect(200);
      expect(TaskListResponse.parse(res.body).total).toBe(0);
    });

    it('lets a manager list an assigned recruit’s tasks, but 404s for anyone else', async () => {
      const all = TaskListResponse.parse(
        (await as('manager').get('/api/v1/tasks').expect(200)).body,
      );
      expect(all.total).toBe(SEEDED_TASKS.length);
      expect(all.data[0]?.owner).toEqual({ id: recruitId, name: 'Nimal Silva' });

      await as('manager').get(`/api/v1/tasks?ownerId=${recruitId}`).expect(200);
      expectError(await as('manager').get(`/api/v1/tasks?ownerId=${lonerId}`), 404, 'NOT_FOUND');
      await as('admin').get(`/api/v1/tasks?ownerId=${lonerId}`).expect(200);
    });
  });

  describe('create, read, update and delete', () => {
    it('creates a task for the caller and enforces the rules', async () => {
      const res = await as('loner').post('/api/v1/tasks', newTask({ ownerId: recruitId }));
      expectError(res, 400, 'VALIDATION_ERROR');

      const created = TaskResponse.parse(
        (
          await as('loner')
            .post('/api/v1/tasks', newTask({ description: '  ' }))
            .expect(201)
        ).body,
      ).data;
      expect(created).toMatchObject({ owner: { id: lonerId }, description: null, status: 'TODO' });

      const future = expectError(
        await as('loner').post(
          '/api/v1/tasks',
          newTask({ date: shiftIsoDate(todayIso(), { days: 2 }) }),
        ),
        400,
        'VALIDATION_ERROR',
      );
      expect(future.details).toEqual([{ field: 'date', message: 'Must not be in the future' }]);

      const tooEarly = expectError(
        await as('loner').post(
          '/api/v1/tasks',
          newTask({ date: shiftIsoDate(todayIso(), { days: -31 }) }),
        ),
        400,
        'VALIDATION_ERROR',
      );
      expect(tooEarly.details?.[0]?.field).toBe('date');
      await as('loner')
        .post('/api/v1/tasks', newTask({ date: shiftIsoDate(todayIso(), { days: -30 }) }))
        .expect(201);
    });

    it('returns 403 to managers and admins who try to write', async () => {
      expectError(await as('manager').post('/api/v1/tasks', newTask()), 403, 'FORBIDDEN');
      expectError(await as('admin').post('/api/v1/tasks', newTask()), 403, 'FORBIDDEN');
    });

    it('applies the scope rule to reads and owner-only rule to writes', async () => {
      const task = TaskResponse.parse(
        (await as('recruit').post('/api/v1/tasks', newTask()).expect(201)).body,
      ).data;
      const url = `/api/v1/tasks/${task.id}`;

      await as('recruit').get(url).expect(200);
      await as('manager').get(url).expect(200);
      await as('admin').get(url).expect(200);
      expectError(await as('loner').get(url), 404, 'NOT_FOUND');
      expectError(await as('recruit').get(`/api/v1/tasks/${MISSING_ID}`), 404, 'NOT_FOUND');
      expectError(await as('recruit').get('/api/v1/tasks/not-a-uuid'), 404, 'NOT_FOUND');

      expectError(await as('loner').patch(url, { status: 'DONE' }), 404, 'NOT_FOUND');
      expectError(await as('manager').patch(url, { status: 'DONE' }), 403, 'FORBIDDEN');
      expectError(await as('loner').delete(url), 404, 'NOT_FOUND');
      expectError(await as('admin').delete(url), 403, 'FORBIDDEN');

      const updated = TaskResponse.parse(
        (await as('recruit').patch(url, { status: 'DONE', description: '' }).expect(200)).body,
      ).data;
      expect(updated).toMatchObject({ status: 'DONE', description: null, title: task.title });
      expectError(await as('recruit').patch(url, { title: 'x' }), 400, 'VALIDATION_ERROR');

      await as('recruit').delete(url).expect(204);
      expectError(await as('recruit').get(url), 404, 'NOT_FOUND');
      expectError(await as('recruit').delete(url), 404, 'NOT_FOUND');
    });
  });
});
