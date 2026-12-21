import { PostgreSqlContainer, type StartedPostgreSqlContainer } from '@testcontainers/postgresql';
import type { NestExpressApplication } from '@nestjs/platform-express';
import { Test } from '@nestjs/testing';
import {
  ApiErrorBody,
  AuthResponse,
  RecruitListResponse,
  RecruitResponse,
  TaskListResponse,
  todayIso,
  UserListResponse,
  UserResponse,
} from '@onboarding-diary/shared';
import { execFileSync } from 'node:child_process';
import request, { type Response } from 'supertest';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { PrismaService } from '../src/database/prisma.service.js';
import { buildSeedData } from '../src/database/seed/seed-data.js';
import { DEFAULT_SEED_PASSWORDS, seed } from '../src/database/seed/seed.js';

const { tasks: SEEDED_TASKS, issues: SEEDED_ISSUES } = buildSeedData().recruitEntries;
const MISSING_ID = '00000000-0000-4000-8000-000000000000';

function expectError(res: Response, status: number, code: string): ApiErrorBody['error'] {
  expect(res.status).toBe(status);
  const { error } = ApiErrorBody.parse(res.body);
  expect(error.code).toBe(code);
  return error;
}

type Who = 'admin' | 'manager' | 'recruit' | 'loner' | 'second';

describe('users and recruits API', () => {
  let container: StartedPostgreSqlContainer;
  let app: NestExpressApplication;
  let http: () => ReturnType<typeof request>;
  const token = {} as Record<Who, string>;
  const id = {} as Record<Who, string>;
  const cookie = {} as Record<Who, string[]>;

  const as = (who: Who) => ({
    get: (url: string) => http().get(url).set('Authorization', `Bearer ${token[who]}`),
    patch: (url: string, body: object) =>
      http().patch(url).set('Authorization', `Bearer ${token[who]}`).send(body),
  });
  const users = async (query = '') =>
    UserListResponse.parse((await as('admin').get(`/api/v1/users${query}`).expect(200)).body);
  const patchUser = (who: Who, body: object, by: Who = 'admin') =>
    as(by).patch(`/api/v1/users/${id[who]}`, body);
  const login = (email: string, password: string) =>
    http().post('/api/v1/auth/login').send({ email, password });

  async function signup(who: Who, name: string) {
    const res = await http()
      .post('/api/v1/auth/signup')
      .send({
        name,
        email: `${who}@example.com`,
        password: `${who}-strong-pass-2026`,
        department: 'Finance',
        startDate: todayIso(),
      })
      .expect(201);
    const body = AuthResponse.parse(res.body);
    token[who] = body.accessToken;
    id[who] = body.user.id;
    cookie[who] = res.get('Set-Cookie') ?? [];
  }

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
      const res = await login(`${who}@onboarding.local`, DEFAULT_SEED_PASSWORDS[who]).expect(200);
      const body = AuthResponse.parse(res.body);
      token[who] = body.accessToken;
      id[who] = body.user.id;
    }
    await signup('loner', 'Lone Recruit');
  });

  afterAll(async () => {
    await app?.close();
    await container?.stop();
  });

  describe('GET /users', () => {
    it('lists everyone by name for admins, with search and filters', async () => {
      const all = await users();
      expect(all).toMatchObject({ page: 1, pageSize: 20, total: 4 });
      const names = all.data.map((u) => u.name);
      expect(names).toEqual([...names].sort((a, b) => a.localeCompare(b)));
      expect(all.data[0]).not.toHaveProperty('passwordHash');

      expect((await users('?q=MAYA')).data.map((u) => u.id)).toEqual([id.manager]);
      expect((await users('?q=example.com')).data.map((u) => u.id)).toEqual([id.loner]);
      expect((await users('?q=%25')).total).toBe(0);
      expect((await users('?role=RECRUIT')).total).toBe(2);
      expect((await users('?role=MANAGER,ADMIN')).total).toBe(2);
      expect((await users('?unassigned=true')).data.map((u) => u.id)).toEqual([id.loner]);
      expect((await users(`?managerId=${id.manager}`)).data.map((u) => u.id)).toEqual([id.recruit]);
      expect((await users('?isActive=false')).total).toBe(0);
      expect((await users('?pageSize=1&page=2')).data).toHaveLength(1);
    });

    it('rejects invalid filters and non-admins', async () => {
      const error = expectError(
        await as('admin').get('/api/v1/users?role=BOSS&isActive=maybe&sort=email'),
        400,
        'VALIDATION_ERROR',
      );
      expect(error.details?.map((d) => d.field).sort()).toEqual(['isActive', 'role.0', 'sort']);
      expectError(await as('manager').get('/api/v1/users'), 403, 'FORBIDDEN');
      expectError(await as('recruit').get(`/api/v1/users/${id.recruit}`), 403, 'FORBIDDEN');
    });

    it('gets one user; unknown or malformed ids are 404', async () => {
      const { data } = UserResponse.parse(
        (await as('admin').get(`/api/v1/users/${id.recruit}`).expect(200)).body,
      );
      expect(data).toMatchObject({
        email: 'recruit@onboarding.local',
        manager: { id: id.manager },
      });
      expectError(await as('admin').get(`/api/v1/users/${MISSING_ID}`), 404, 'NOT_FOUND');
      expectError(await as('admin').get('/api/v1/users/nope'), 404, 'NOT_FOUND');
    });
  });

  describe('GET /recruits', () => {
    it('shows a manager only their recruits, with summary metrics', async () => {
      const body = RecruitListResponse.parse(
        (await as('manager').get('/api/v1/recruits').expect(200)).body,
      );
      expect(body.total).toBe(1);
      const nimal = body.data[0]!;
      const done = SEEDED_TASKS.filter((t) => t.status === 'DONE').length;
      expect(nimal).toMatchObject({
        id: id.recruit,
        taskCompletion: {
          done,
          total: SEEDED_TASKS.length,
          pct: Math.round((done / SEEDED_TASKS.length) * 100),
        },
        openIssues: SEEDED_ISSUES.filter((i) => i.status !== 'RESOLVED').length,
      });
      expect(nimal.daysSinceStart).toBeGreaterThan(0);
      expect(nimal.lastActivityAt).not.toBeNull();
    });

    it('shows admins every recruit, searchable by name; recruits get 403', async () => {
      const all = RecruitListResponse.parse(
        (await as('admin').get('/api/v1/recruits').expect(200)).body,
      );
      expect(all.data.map((r) => r.id).sort()).toEqual([id.loner, id.recruit].sort());
      const loner = all.data.find((r) => r.id === id.loner)!;
      expect(loner).toMatchObject({
        daysSinceStart: 0,
        taskCompletion: { done: 0, total: 0, pct: 0 },
        openIssues: 0,
        lastActivityAt: null,
      });
      const found = RecruitListResponse.parse(
        (await as('admin').get('/api/v1/recruits?q=lone').expect(200)).body,
      );
      expect(found.data.map((r) => r.id)).toEqual([id.loner]);
      expectError(await as('recruit').get('/api/v1/recruits'), 403, 'FORBIDDEN');
      expectError(await as('admin').get('/api/v1/recruits?role=x'), 400, 'VALIDATION_ERROR');
    });

    it('GET /recruits/:id follows the scope rule', async () => {
      await as('manager').get(`/api/v1/recruits/${id.recruit}`).expect(200);
      expectError(await as('manager').get(`/api/v1/recruits/${id.loner}`), 404, 'NOT_FOUND');
      expectError(await as('manager').get(`/api/v1/recruits/${id.admin}`), 404, 'NOT_FOUND');
      const admin = RecruitResponse.parse(
        (await as('admin').get(`/api/v1/recruits/${id.manager}`).expect(200)).body,
      );
      expect(admin.data.role).toBe('MANAGER');
      expectError(await as('admin').get(`/api/v1/recruits/${MISSING_ID}`), 404, 'NOT_FOUND');
    });
  });

  describe('PATCH /users/:id', () => {
    it('assigns a manager, who then sees the recruit’s full history', async () => {
      expectError(await as('manager').get(`/api/v1/tasks?ownerId=${id.loner}`), 404, 'NOT_FOUND');
      const { data } = UserResponse.parse(
        (await patchUser('loner', { managerId: id.manager, department: ' Sales ' }).expect(200))
          .body,
      );
      expect(data).toMatchObject({ department: 'Sales', manager: { id: id.manager } });
      TaskListResponse.parse(
        (await as('manager').get(`/api/v1/tasks?ownerId=${id.loner}`).expect(200)).body,
      );
      expect((await users('?unassigned=true')).total).toBe(0);

      await patchUser('loner', { managerId: null }).expect(200);
      expectError(await as('manager').get(`/api/v1/recruits/${id.loner}`), 404, 'NOT_FOUND');
    });

    it('validates the manager', async () => {
      const field = async (res: Response) =>
        expectError(res, 400, 'VALIDATION_ERROR').details?.map((d) => d.field);
      expect(await field(await patchUser('loner', { managerId: id.recruit }))).toEqual([
        'managerId',
      ]);
      expect(await field(await patchUser('loner', { managerId: MISSING_ID }))).toEqual([
        'managerId',
      ]);
      expect(
        await field(await patchUser('loner', { role: 'MANAGER', managerId: id.manager })),
      ).toEqual(['managerId']);
      // A manager demoted to recruit can't be assigned to themself.
      expect(
        await field(await patchUser('manager', { role: 'RECRUIT', managerId: id.manager })),
      ).toEqual(['managerId']);
      expect(
        await field(
          await as('admin').patch(`/api/v1/users/${id.manager.toUpperCase()}`, {
            role: 'RECRUIT',
            managerId: id.manager,
          }),
        ),
      ).toEqual(['managerId']);
      expect(await field(await patchUser('loner', { email: 'x@example.com' }))).toEqual(['email']);
    });

    it('clears the manager of a promoted recruit, and unassigns a demoted manager’s recruits', async () => {
      await signup('second', 'Second Person');
      await patchUser('second', { managerId: id.manager }).expect(200);
      const promoted = UserResponse.parse(
        (await patchUser('second', { role: 'MANAGER' }).expect(200)).body,
      );
      expect(promoted.data).toMatchObject({ role: 'MANAGER', manager: null });

      await patchUser('loner', { managerId: id.second }).expect(200);
      await patchUser('second', { role: 'RECRUIT' }).expect(200);
      expect((await as('admin').get(`/api/v1/users/${id.loner}`)).body.data.manager).toBeNull();
    });

    it('keeps at least one active admin and stops self-deactivation', async () => {
      const lastAdmin = expectError(
        await patchUser('admin', { role: 'MANAGER' }),
        422,
        'INVALID_STATE',
      );
      expect(lastAdmin.message).toMatch(/last active admin/);
      expectError(await patchUser('admin', { isActive: false }), 422, 'INVALID_STATE');

      await patchUser('second', { role: 'ADMIN' }).expect(200);
      const self = expectError(
        await patchUser('second', { isActive: false }, 'second'),
        422,
        'INVALID_STATE',
      );
      expect(self.message).toMatch(/your own account/);
      // With two admins, one may step down; then the other is the last again.
      await patchUser('second', { role: 'RECRUIT' }, 'second').expect(200);
      expectError(await as('second').get('/api/v1/users'), 403, 'FORBIDDEN');
      expectError(await patchUser('admin', { role: 'RECRUIT' }), 422, 'INVALID_STATE');
    });

    it('deactivation signs the user out everywhere; reactivation lets them log in again', async () => {
      const { data } = UserResponse.parse(
        (await patchUser('loner', { isActive: false }).expect(200)).body,
      );
      expect(data.isActive).toBe(false);
      expectError(await as('loner').get('/api/v1/me'), 401, 'UNAUTHENTICATED');
      expectError(
        await http().post('/api/v1/auth/refresh').set('Cookie', cookie.loner),
        401,
        'UNAUTHENTICATED',
      );
      expectError(
        await login('loner@example.com', 'loner-strong-pass-2026'),
        401,
        'UNAUTHENTICATED',
      );
      expect((await users('?isActive=false')).data.map((u) => u.id)).toEqual([id.loner]);
      // Still visible to admins (spec §4.4 A3).
      await as('admin').get(`/api/v1/recruits/${id.loner}`).expect(200);

      await patchUser('loner', { isActive: true }).expect(200);
      // Access tokens issued before deactivation stay revoked.
      expectError(await as('loner').get('/api/v1/me'), 401, 'UNAUTHENTICATED');
      await login('loner@example.com', 'loner-strong-pass-2026').expect(200);
    });

    it('is admin-only', async () => {
      expectError(await patchUser('recruit', { department: 'Ops' }, 'manager'), 403, 'FORBIDDEN');
      expectError(await patchUser('recruit', { department: 'Ops' }, 'recruit'), 403, 'FORBIDDEN');
      expectError(await as('admin').patch(`/api/v1/users/${MISSING_ID}`, {}), 404, 'NOT_FOUND');
    });
  });
});
