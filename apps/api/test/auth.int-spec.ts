import { PostgreSqlContainer, type StartedPostgreSqlContainer } from '@testcontainers/postgresql';
import type { NestExpressApplication } from '@nestjs/platform-express';
import { Test } from '@nestjs/testing';
import {
  ApiErrorBody,
  AuthResponse,
  MeResponse,
  RefreshResponse,
  todayIso,
} from '@onboarding-diary/shared';
import { execFileSync } from 'node:child_process';
import request, { type Response } from 'supertest';
import { afterAll, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { LoginRateLimiter } from '../src/auth/login-rate-limiter.js';
import { PrismaService } from '../src/database/prisma.service.js';
import { DEFAULT_SEED_PASSWORDS, seed } from '../src/database/seed/seed.js';

const SIGNUP = {
  name: 'Ada Lovelace',
  email: 'Ada@Example.com',
  password: 'analytical-engine-1843',
  department: 'Engineering',
  startDate: todayIso(),
};

function refreshCookie(res: Response): string {
  const header = ([] as string[])
    .concat(res.headers['set-cookie'] ?? [])
    .find((c) => c.startsWith('refresh_token='));
  if (!header) throw new Error('no refresh_token cookie set');
  return header.split(';')[0]!;
}

function expectError(res: Response, status: number, code: string): ApiErrorBody['error'] {
  expect(res.status).toBe(status);
  const { error } = ApiErrorBody.parse(res.body);
  expect(error.code).toBe(code);
  return error;
}

describe('auth API', () => {
  let container: StartedPostgreSqlContainer;
  let app: NestExpressApplication;
  let prisma: PrismaService;
  let http: () => ReturnType<typeof request>;

  beforeAll(async () => {
    container = await new PostgreSqlContainer('postgres:16-alpine').start();
    process.env.DATABASE_URL = container.getConnectionUri();
    execFileSync('pnpm', ['exec', 'prisma', 'migrate', 'deploy'], { stdio: 'pipe' });

    // Imported after DATABASE_URL is set, because ConfigModule reads the environment on import.
    const { AppModule } = await import('../src/app.module.js');
    const { setupApp } = await import('../src/setup-app.js');
    const moduleRef = await Test.createTestingModule({ imports: [AppModule] }).compile();
    app = moduleRef.createNestApplication<NestExpressApplication>();
    setupApp(app);
    await app.init();

    prisma = app.get(PrismaService);
    await seed(prisma, { passwords: DEFAULT_SEED_PASSWORDS });
    http = () => request(app.getHttpServer());
  });

  afterAll(async () => {
    await app?.close();
    await container?.stop();
  });

  beforeEach(() => app.get(LoginRateLimiter).clear());

  const login = (email: string, password: string) =>
    http().post('/api/v1/auth/login').send({ email, password });

  describe('POST /auth/signup', () => {
    it('creates a RECRUIT, returns a session and sets an httpOnly refresh cookie', async () => {
      const res = await http().post('/api/v1/auth/signup').send(SIGNUP).expect(201);

      const body = AuthResponse.parse(res.body);
      expect(body.user).toMatchObject({
        email: 'ada@example.com',
        role: 'RECRUIT',
        isActive: true,
        manager: null,
        startDate: SIGNUP.startDate,
      });
      expect(res.body.user).not.toHaveProperty('passwordHash');
      const cookie = ([] as string[]).concat(res.headers['set-cookie'] ?? []).join();
      expect(cookie).toMatch(
        /refresh_token=.+; Path=\/api\/v1\/auth; Expires=.+; HttpOnly; Secure; SameSite=Lax/,
      );

      await http().get('/api/v1/me').set('Authorization', `Bearer ${body.accessToken}`).expect(200);
    });

    it('rejects a duplicate email in any case with 409 EMAIL_TAKEN', async () => {
      const res = await http()
        .post('/api/v1/auth/signup')
        .send({ ...SIGNUP, email: 'ADA@example.COM' });
      expect(expectError(res, 409, 'EMAIL_TAKEN')).toMatchObject({
        code: 'EMAIL_TAKEN',
        details: [{ field: 'email' }],
      });
    });

    it('cannot choose a role', async () => {
      const res = await http()
        .post('/api/v1/auth/signup')
        .send({ ...SIGNUP, email: 'eve@example.com', role: 'ADMIN' });
      expect(expectError(res, 400, 'VALIDATION_ERROR')).toEqual({
        code: 'VALIDATION_ERROR',
        message: 'Validation failed',
        details: [{ field: 'role', message: 'Unknown field' }],
      });
    });

    it.each([
      ['a common password', { password: 'Password1234' }, 'password'],
      [
        'the email as password',
        { email: 'long-name@x.io', password: 'LONG-NAME@x.io' },
        'password',
      ],
      ['a short password', { password: 'short' }, 'password'],
      ['a start date out of range', { startDate: '2000-01-01' }, 'startDate'],
    ])('rejects %s with a field error', async (_, override, field) => {
      const res = await http()
        .post('/api/v1/auth/signup')
        .send({ ...SIGNUP, email: 'new@example.com', ...override });
      expect(expectError(res, 400, 'VALIDATION_ERROR').details?.map((d) => d.field)).toContain(
        field,
      );
    });
  });

  describe('POST /auth/login', () => {
    it('logs in a seeded user regardless of email case', async () => {
      const res = await login(' Recruit@Onboarding.local ', DEFAULT_SEED_PASSWORDS.recruit).expect(
        200,
      );
      expect(AuthResponse.parse(res.body).user).toMatchObject({
        role: 'RECRUIT',
        manager: { name: 'Maya Perera' },
      });
    });

    it('gives the same generic error for a wrong password and an unknown email', async () => {
      const wrong = await login('recruit@onboarding.local', 'not-the-password');
      const unknown = await login('nobody@onboarding.local', 'not-the-password');
      expect(expectError(wrong, 401, 'UNAUTHENTICATED').message).toBe('Invalid email or password');
      expect(unknown.body).toEqual(wrong.body);
    });

    it('limits concurrent guesses too', async () => {
      const results = await Promise.all(
        Array.from({ length: 8 }, () => login('admin@onboarding.local', 'wrong-guess')),
      );
      expect(results.map((r) => r.status).sort()).toEqual([401, 401, 401, 401, 401, 429, 429, 429]);
    });

    it('does not count successful logins towards the IP limit', async () => {
      for (let i = 0; i < 6; i++) {
        await login('admin@onboarding.local', DEFAULT_SEED_PASSWORDS.admin).expect(200);
      }
    });

    it('returns 429 after 5 failures, even with the right password', async () => {
      for (let i = 0; i < 5; i++) await login('manager@onboarding.local', 'wrong').expect(401);
      const res = await login('manager@onboarding.local', DEFAULT_SEED_PASSWORDS.manager);
      expectError(res, 429, 'RATE_LIMITED');
    });

    it('rejects deactivated users and their existing access tokens', async () => {
      await http()
        .post('/api/v1/auth/signup')
        .send({ ...SIGNUP, email: 'leaver@example.com' });
      const { accessToken } = AuthResponse.parse(
        (await login('leaver@example.com', SIGNUP.password).expect(200)).body,
      );
      await prisma.user.update({
        where: { email: 'leaver@example.com' },
        data: { isActive: false },
      });

      expectError(await login('leaver@example.com', SIGNUP.password), 401, 'UNAUTHENTICATED');
      expectError(
        await http().get('/api/v1/me').set('Authorization', `Bearer ${accessToken}`),
        401,
        'UNAUTHENTICATED',
      );
    });
  });

  describe('refresh and logout', () => {
    it('rotates the refresh token, and replaying an old one revokes the session', async () => {
      const first = refreshCookie(
        await login('admin@onboarding.local', DEFAULT_SEED_PASSWORDS.admin),
      );

      const rotated = await http().post('/api/v1/auth/refresh').set('Cookie', first).expect(200);
      const second = refreshCookie(rotated);
      expect(second).not.toBe(first);
      expect(rotated.body).toEqual({ accessToken: expect.any(String) });

      expectError(
        await http().post('/api/v1/auth/refresh').set('Cookie', first),
        401,
        'UNAUTHENTICATED',
      );
      // Reuse detection revoked the newer token as well.
      expectError(
        await http().post('/api/v1/auth/refresh').set('Cookie', second),
        401,
        'UNAUTHENTICATED',
      );
    });

    it('logging out with a rotated token also revokes the newer session', async () => {
      const first = refreshCookie(
        await login('admin@onboarding.local', DEFAULT_SEED_PASSWORDS.admin),
      );
      const second = refreshCookie(
        await http().post('/api/v1/auth/refresh').set('Cookie', first).expect(200),
      );

      await http().post('/api/v1/auth/logout').set('Cookie', first).expect(204);
      expectError(
        await http().post('/api/v1/auth/refresh').set('Cookie', second),
        401,
        'UNAUTHENTICATED',
      );
    });

    it('logout revokes the refresh token and clears the cookie', async () => {
      const cookie = refreshCookie(
        await login('admin@onboarding.local', DEFAULT_SEED_PASSWORDS.admin),
      );
      const res = await http().post('/api/v1/auth/logout').set('Cookie', cookie).expect(204);
      expect(refreshCookie(res)).toBe('refresh_token=');
      expectError(
        await http().post('/api/v1/auth/refresh').set('Cookie', cookie),
        401,
        'UNAUTHENTICATED',
      );
    });

    it('refresh without a cookie is 401', async () => {
      expectError(await http().post('/api/v1/auth/refresh'), 401, 'UNAUTHENTICATED');
    });
  });

  describe('/me', () => {
    const session = async () =>
      AuthResponse.parse(
        (await login('recruit@onboarding.local', DEFAULT_SEED_PASSWORDS.recruit)).body,
      ).accessToken;

    it('requires a valid bearer token', async () => {
      expectError(await http().get('/api/v1/me'), 401, 'UNAUTHENTICATED');
      expectError(
        await http().get('/api/v1/me').set('Authorization', 'Bearer not-a-jwt'),
        401,
        'UNAUTHENTICATED',
      );
    });

    it('updates name, department and start date but not email or role', async () => {
      const token = await session();
      const res = await http()
        .patch('/api/v1/me')
        .set('Authorization', `Bearer ${token}`)
        .send({ name: '  Nimal S.  ', department: 'Platform' })
        .expect(200);
      expect(MeResponse.parse(res.body).data).toMatchObject({
        name: 'Nimal S.',
        department: 'Platform',
      });

      const forbidden = await http()
        .patch('/api/v1/me')
        .set('Authorization', `Bearer ${token}`)
        .send({ role: 'ADMIN', email: 'x@y.io' });
      expect(expectError(forbidden, 400, 'VALIDATION_ERROR').details?.map((d) => d.field)).toEqual([
        'role',
        'email',
      ]);
    });

    it('changes the password and signs out other sessions only', async () => {
      const otherLogin = await login('recruit@onboarding.local', DEFAULT_SEED_PASSWORDS.recruit);
      const other = refreshCookie(otherLogin);
      const otherAccess = AuthResponse.parse(otherLogin.body).accessToken;
      const token = await session();
      const change = (currentPassword: string, newPassword: string) =>
        http()
          .post('/api/v1/me/password')
          .set('Authorization', `Bearer ${token}`)
          .send({ currentPassword, newPassword });

      const wrong = await change('wrong-password-123', 'a-brand-new-password');
      expect(expectError(wrong, 400, 'VALIDATION_ERROR').details).toEqual([
        { field: 'currentPassword', message: 'Current password is incorrect' },
      ]);

      const ok = await change(DEFAULT_SEED_PASSWORDS.recruit, 'a-brand-new-password').expect(200);
      const { accessToken: newAccess } = RefreshResponse.parse(ok.body);
      // Access tokens issued before the change stop working at once, including this client's.
      for (const old of [otherAccess, token]) {
        expectError(
          await http().get('/api/v1/me').set('Authorization', `Bearer ${old}`),
          401,
          'UNAUTHENTICATED',
        );
      }
      await http().get('/api/v1/me').set('Authorization', `Bearer ${newAccess}`).expect(200);
      // The signed-out device refreshing first must not end the session that changed the password.
      expectError(
        await http().post('/api/v1/auth/refresh').set('Cookie', other),
        401,
        'UNAUTHENTICATED',
      );
      await http().post('/api/v1/auth/refresh').set('Cookie', refreshCookie(ok)).expect(200);

      expectError(
        await login('recruit@onboarding.local', DEFAULT_SEED_PASSWORDS.recruit),
        401,
        'UNAUTHENTICATED',
      );
      await login('recruit@onboarding.local', 'a-brand-new-password').expect(200);
    });
  });

  describe('request handling', () => {
    it('returns the error envelope for malformed JSON and unknown routes', async () => {
      const malformed = await http()
        .post('/api/v1/auth/login')
        .set('Origin', 'http://localhost:5173')
        .set('Content-Type', 'application/json')
        .send('{"email":');
      expectError(malformed, 400, 'VALIDATION_ERROR');
      expect(malformed.headers['access-control-allow-origin']).toBe('http://localhost:5173');
      expectError(await http().get('/api/v1/nope'), 404, 'NOT_FOUND');
    });

    it('rejects bodies over 1 MB with 413', async () => {
      const res = await http()
        .post('/api/v1/auth/login')
        .send({ email: 'a@b.io', password: 'x'.repeat(1_100_000) });
      expectError(res, 413, 'PAYLOAD_TOO_LARGE');
    });
  });
});
