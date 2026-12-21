import { PostgreSqlContainer, type StartedPostgreSqlContainer } from '@testcontainers/postgresql';
import type { NestExpressApplication } from '@nestjs/platform-express';
import { Test } from '@nestjs/testing';
import {
  ApiErrorBody,
  AuthResponse,
  DashboardResponse,
  type DashboardSummary,
  IssueSeverity,
  shiftIsoDate,
  TaskListResponse,
  todayIso,
} from '@onboarding-diary/shared';
import { execFileSync } from 'node:child_process';
import request, { type Response } from 'supertest';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { PrismaService } from '../src/database/prisma.service.js';
import { buildSeedData } from '../src/database/seed/seed-data.js';
import { DEFAULT_SEED_PASSWORDS, seed } from '../src/database/seed/seed.js';

const SEEDED = buildSeedData().recruitEntries;

function expectError(res: Response, status: number, code: string): ApiErrorBody['error'] {
  expect(res.status).toBe(status);
  const { error } = ApiErrorBody.parse(res.body);
  expect(error.code).toBe(code);
  return error;
}

describe('dashboard API', () => {
  let container: StartedPostgreSqlContainer;
  let app: NestExpressApplication;
  let http: () => ReturnType<typeof request>;
  const token: Record<'admin' | 'manager' | 'recruit' | 'loner', string> = {
    admin: '',
    manager: '',
    recruit: '',
    loner: '',
  };
  const id: Record<'recruit' | 'loner', string> = { recruit: '', loner: '' };

  const get = (who: keyof typeof token, url: string) =>
    http().get(url).set('Authorization', `Bearer ${token[who]}`);
  const dashboard = async (who: keyof typeof token, query = ''): Promise<DashboardSummary> =>
    DashboardResponse.parse((await get(who, `/api/v1/dashboard${query}`).expect(200)).body).data;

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
      if (who === 'recruit') id.recruit = body.user.id;
    }
    // A recruit with no manager and one task: only they and admins can see it.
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
    id.loner = body.user.id;
    await http()
      .post('/api/v1/tasks')
      .set('Authorization', `Bearer ${token.loner}`)
      .send({
        date: todayIso(),
        title: 'Lone task',
        category: 'SETUP',
        status: 'DONE',
        priority: 'LOW',
      })
      .expect(201);
  });

  afterAll(async () => {
    await app?.close();
    await container?.stop();
  });

  it('summarises the recruit’s own entries for all time', async () => {
    const data = await dashboard('recruit');
    const done = SEEDED.tasks.filter((t) => t.status === 'DONE').length;
    const open = SEEDED.issues.filter((i) => i.status !== 'RESOLVED');
    expect(data.counts).toEqual({
      tasks: SEEDED.tasks.length,
      issues: SEEDED.issues.length,
      feedback: SEEDED.feedback.length,
      notes: SEEDED.notes.length,
    });
    expect(data.taskCompletion).toEqual({
      done,
      total: SEEDED.tasks.length,
      pct: Math.round((done / SEEDED.tasks.length) * 1000) / 10,
    });
    expect(data.openIssues.total).toBe(open.length);
    for (const severity of IssueSeverity.options) {
      expect(data.openIssues.bySeverity[severity]).toBe(
        open.filter((i) => i.severity === severity).length,
      );
    }
    expect(data.recent).toHaveLength(5);
    const dates = data.recent.map((r) => r.date);
    expect(dates).toEqual([...dates].sort().reverse());
    expect(new Set(data.recent.map((r) => r.owner.id))).toEqual(new Set([id.recruit]));
  });

  it('applies the date range to every widget', async () => {
    const to = todayIso();
    const from = shiftIsoDate(to, { days: -6 });
    const data = await dashboard('recruit', `?from=${from}&to=${to}`);
    const tasks = TaskListResponse.parse(
      (await get('recruit', `/api/v1/tasks?from=${from}&to=${to}`).expect(200)).body,
    );
    expect(data.counts.tasks).toBe(tasks.total);
    expect(data.counts.tasks).toBeLessThan(SEEDED.tasks.length);
    expect(data.recent.every((r) => r.date >= from && r.date <= to)).toBe(true);

    const empty = await dashboard('recruit', `?from=2000-01-01&to=2000-01-31`);
    expect(empty).toEqual({
      counts: { tasks: 0, issues: 0, feedback: 0, notes: 0 },
      taskCompletion: { done: 0, total: 0, pct: 0 },
      openIssues: { total: 0, bySeverity: { LOW: 0, MEDIUM: 0, HIGH: 0, CRITICAL: 0 } },
      recent: [],
    });
  });

  it('ignores ownerId for recruits', async () => {
    expect((await dashboard('loner', `?ownerId=${id.recruit}`)).counts.tasks).toBe(1);
  });

  it('aggregates in-scope recruits for managers and admins, or one of them', async () => {
    const own = await dashboard('recruit');
    expect(await dashboard('manager')).toEqual(own);
    expect(await dashboard('manager', `?ownerId=${id.recruit}`)).toEqual(own);
    expectError(await get('manager', `/api/v1/dashboard?ownerId=${id.loner}`), 404, 'NOT_FOUND');

    const all = await dashboard('admin');
    expect(all.counts.tasks).toBe(own.counts.tasks + 1);
    expect(all.recent[0]).toMatchObject({ title: 'Lone task', owner: { name: 'Lone Recruit' } });
    const lone = await dashboard('admin', `?ownerId=${id.loner}`);
    expect(lone.taskCompletion).toEqual({ done: 1, total: 1, pct: 100 });
  });

  it('rejects invalid queries and anonymous callers', async () => {
    const today = todayIso();
    const field = async (query: string) =>
      expectError(await get('recruit', `/api/v1/dashboard?${query}`), 400, 'VALIDATION_ERROR')
        .details?.map((d) => d.field)
        .sort();
    expect(await field(`from=${today}&to=${shiftIsoDate(today, { days: -1 })}`)).toEqual(['to']);
    expect(await field(`to=${shiftIsoDate(today, { days: 2 })}`)).toEqual(['to']);
    expect(await field('ownerId=nope&from=yesterday')).toEqual(['from', 'ownerId']);
    expect(await field('page=1')).toEqual(['page']);
    expectError(await http().get('/api/v1/dashboard'), 401, 'UNAUTHENTICATED');
  });
});
