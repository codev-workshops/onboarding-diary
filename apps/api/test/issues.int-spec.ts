import { PostgreSqlContainer, type StartedPostgreSqlContainer } from '@testcontainers/postgresql';
import type { NestExpressApplication } from '@nestjs/platform-express';
import { Test } from '@nestjs/testing';
import {
  ApiErrorBody,
  AuthResponse,
  IssueListResponse,
  IssueResponse,
  todayIso,
} from '@onboarding-diary/shared';
import { execFileSync } from 'node:child_process';
import request, { type Response } from 'supertest';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { PrismaService } from '../src/database/prisma.service.js';
import { buildSeedData } from '../src/database/seed/seed-data.js';
import { DEFAULT_SEED_PASSWORDS, seed } from '../src/database/seed/seed.js';

const SEEDED_ISSUES = buildSeedData().recruitEntries.issues;

function expectError(res: Response, status: number, code: string): ApiErrorBody['error'] {
  expect(res.status).toBe(status);
  const { error } = ApiErrorBody.parse(res.body);
  expect(error.code).toBe(code);
  return error;
}

const newIssue = (overrides: Record<string, unknown> = {}) => ({
  date: todayIso(),
  title: 'Cannot reach the staging database',
  description: 'Connection times out from the office network.',
  severity: 'HIGH',
  status: 'OPEN',
  ...overrides,
});

describe('issues API', () => {
  let container: StartedPostgreSqlContainer;
  let app: NestExpressApplication;
  let http: () => ReturnType<typeof request>;
  const token = { admin: '', manager: '', recruit: '' };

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
      token[who] = AuthResponse.parse(res.body).accessToken;
    }
  });

  afterAll(async () => {
    await app?.close();
    await container?.stop();
  });

  it('lists, filters and sorts issues within scope', async () => {
    const all = IssueListResponse.parse(
      (await as('recruit').get('/api/v1/issues').expect(200)).body,
    );
    expect(all.total).toBe(SEEDED_ISSUES.length);

    const open = IssueListResponse.parse(
      (await as('manager').get('/api/v1/issues?status=OPEN,IN_PROGRESS').expect(200)).body,
    );
    expect(open.total).toBe(SEEDED_ISSUES.filter((i) => i.status !== 'RESOLVED').length);
    expect(open.data[0]?.owner.name).toBe('Nimal Silva');

    const bySeverity = IssueListResponse.parse(
      (await as('admin').get('/api/v1/issues?sort=severity:desc').expect(200)).body,
    );
    const rank = { CRITICAL: 0, HIGH: 1, MEDIUM: 2, LOW: 3 };
    const ranks = bySeverity.data.map((i) => rank[i.severity]);
    expect(ranks).toEqual([...ranks].sort());

    const error = expectError(
      await as('recruit').get('/api/v1/issues?severity=URGENT'),
      400,
      'VALIDATION_ERROR',
    );
    expect(error.details?.[0]?.field).toBe('severity.0');
  });

  it('requires resolution notes and manages resolvedAt', async () => {
    const missing = expectError(
      await as('recruit').post('/api/v1/issues', newIssue({ status: 'RESOLVED' })),
      400,
      'VALIDATION_ERROR',
    );
    expect(missing.details?.map((d) => d.field)).toEqual(['resolutionNotes']);

    const issue = IssueResponse.parse(
      (await as('recruit').post('/api/v1/issues', newIssue()).expect(201)).body,
    ).data;
    expect(issue).toMatchObject({ status: 'OPEN', resolutionNotes: null, resolvedAt: null });
    const url = `/api/v1/issues/${issue.id}`;

    expectError(await as('recruit').patch(url, { status: 'RESOLVED' }), 400, 'VALIDATION_ERROR');

    const resolved = IssueResponse.parse(
      (
        await as('recruit')
          .patch(url, {
            status: 'RESOLVED',
            resolutionNotes: 'Added the office IP to the allow-list.',
          })
          .expect(200)
      ).body,
    ).data;
    expect(resolved.resolvedAt).not.toBeNull();

    // Clearing the notes of a resolved issue is refused.
    expectError(await as('recruit').patch(url, { resolutionNotes: '' }), 400, 'VALIDATION_ERROR');

    const edited = IssueResponse.parse(
      (await as('recruit').patch(url, { title: 'Staging DB unreachable' }).expect(200)).body,
    ).data;
    expect(edited.resolvedAt).toBe(resolved.resolvedAt);

    const reopened = IssueResponse.parse(
      (await as('recruit').patch(url, { status: 'IN_PROGRESS' }).expect(200)).body,
    ).data;
    expect(reopened).toMatchObject({
      resolvedAt: null,
      resolutionNotes: 'Added the office IP to the allow-list.',
    });

    // Notes kept from before, so resolving again needs no new notes.
    await as('recruit').patch(url, { status: 'RESOLVED' }).expect(200);
  });

  it('applies the scope and owner-only write rules', async () => {
    const issue = IssueResponse.parse(
      (await as('recruit').post('/api/v1/issues', newIssue()).expect(201)).body,
    ).data;
    const url = `/api/v1/issues/${issue.id}`;

    await as('manager').get(url).expect(200);
    await as('admin').get(url).expect(200);
    expectError(await as('manager').post('/api/v1/issues', newIssue()), 403, 'FORBIDDEN');
    expectError(await as('manager').patch(url, { severity: 'LOW' }), 403, 'FORBIDDEN');
    expectError(await as('admin').delete(url), 403, 'FORBIDDEN');
    expectError(await as('recruit').get('/api/v1/issues/nope'), 404, 'NOT_FOUND');

    await as('recruit').delete(url).expect(204);
    expectError(await as('recruit').get(url), 404, 'NOT_FOUND');
  });
});
