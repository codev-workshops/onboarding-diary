import { PostgreSqlContainer, type StartedPostgreSqlContainer } from '@testcontainers/postgresql';
import type { NestExpressApplication } from '@nestjs/platform-express';
import { Test } from '@nestjs/testing';
import {
  ApiErrorBody,
  AuthResponse,
  REPORT_PREVIEW_ROWS,
  ReportPreviewResponse,
  shiftIsoDate,
  TaskListResponse,
  todayIso,
} from '@onboarding-diary/shared';
import { execFileSync } from 'node:child_process';
import request, { type Response } from 'supertest';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { PrismaService } from '../src/database/prisma.service.js';
import { DEFAULT_SEED_PASSWORDS, seed } from '../src/database/seed/seed.js';

function expectError(res: Response, status: number, code: string): ApiErrorBody['error'] {
  expect(res.status).toBe(status);
  const { error } = ApiErrorBody.parse(res.body);
  expect(error.code).toBe(code);
  return error;
}

// Collects a file body as a Buffer (superagent would otherwise only buffer text types).
const binary = (res: Response, done: (err: Error | null, body: Buffer) => void) => {
  const stream = res as unknown as NodeJS.ReadableStream;
  const chunks: Buffer[] = [];
  stream.on('data', (chunk: Buffer) => chunks.push(chunk));
  stream.on('end', () => done(null, Buffer.concat(chunks)));
};

describe('reports API', () => {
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
  const to = todayIso();
  const from = shiftIsoDate(to, { days: -29 });
  const range = `from=${from}&to=${to}`;

  const get = (who: keyof typeof token, query: string) =>
    http().get(`/api/v1/reports?${query}`).set('Authorization', `Bearer ${token[who]}`);
  const preview = async (who: keyof typeof token, query: string) =>
    ReportPreviewResponse.parse((await get(who, `${query}&format=json`).expect(200)).body).data;
  const download = (who: keyof typeof token, query: string) =>
    get(who, query).buffer(true).parse(binary);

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
      .set('Authorization', `Bearer ${token.recruit}`)
      .send({
        date: to,
        title: '=HYPERLINK("https://evil.example")',
        category: 'OTHER',
        status: 'TODO',
        priority: 'LOW',
      })
      .expect(201);
  });

  afterAll(async () => {
    await app?.close();
    await container?.stop();
  });

  it('previews the recruit’s own report with the first rows of each section, oldest first', async () => {
    const report = await preview('recruit', `${range}&type=tasks`);
    const list = TaskListResponse.parse(
      (
        await http()
          .get(`/api/v1/tasks?${range}`)
          .set('Authorization', `Bearer ${token.recruit}`)
          .expect(200)
      ).body,
    );
    expect(report.owner).toMatchObject({ id: id.recruit, name: 'Nimal Silva' });
    expect(Object.keys(report.sections)).toEqual(['tasks']);
    expect(report.sections.tasks!.total).toBe(list.total);
    expect(report.summary.counts.tasks).toBe(list.total);
    const dates = report.sections.tasks!.rows.map((t) => t.date);
    expect(dates).toHaveLength(Math.min(list.total, REPORT_PREVIEW_ROWS));
    expect(dates).toEqual([...dates].sort());

    const combined = await preview('recruit', `${range}&type=combined`);
    expect(Object.keys(combined.sections)).toEqual(['tasks', 'issues', 'feedback']);
    const withNotes = await preview('recruit', `${range}&type=combined&includeNotes=true`);
    expect(Object.keys(withNotes.sections)).toEqual(['tasks', 'issues', 'feedback', 'notes']);
  });

  it('requires managers and admins to pick an owner in scope', async () => {
    const missing = expectError(
      await get('manager', `${range}&type=tasks&format=json`),
      400,
      'VALIDATION_ERROR',
    );
    expect(missing.details?.map((d) => d.field)).toEqual(['ownerId']);
    expectError(
      await get('manager', `${range}&type=tasks&format=json&ownerId=${id.loner}`),
      404,
      'NOT_FOUND',
    );
    expect((await preview('manager', `${range}&type=issues&ownerId=${id.recruit}`)).owner.id).toBe(
      id.recruit,
    );
    expect((await preview('admin', `${range}&type=feedback&ownerId=${id.loner}`)).sections).toEqual(
      {
        feedback: { total: 0, rows: [] },
      },
    );
    // Recruits always report on themselves.
    expect((await preview('loner', `${range}&type=tasks&ownerId=${id.recruit}`)).owner.id).toBe(
      id.loner,
    );
  });

  it('rejects invalid queries', async () => {
    const fields = async (query: string) =>
      expectError(await get('recruit', query), 400, 'VALIDATION_ERROR')
        .details?.map((d) => d.field)
        .sort();
    expect(await fields('')).toEqual(['format', 'from', 'to', 'type']);
    expect(
      await fields(`from=${shiftIsoDate(to, { days: -366 })}&to=${to}&type=tasks&format=json`),
    ).toEqual(['to']);
    expect(await fields(`${range}&type=tasks&includeNotes=true&format=json`)).toEqual([
      'includeNotes',
    ]);
    expect(
      await fields(`from=${to}&to=${shiftIsoDate(to, { days: 2 })}&type=tasks&format=json`),
    ).toEqual(['to']);
    expect(await fields(`${range}&type=all&format=xlsx&includeNotes=yes`)).toEqual([
      'format',
      'includeNotes',
      'type',
    ]);
    await get(
      'recruit',
      `from=${shiftIsoDate(to, { days: -365 })}&to=${to}&type=tasks&format=json`,
    ).expect(200);
  });

  it('downloads a single-type CSV with a BOM, the spec columns and formulas neutralised', async () => {
    const res = await download('recruit', `${range}&type=tasks&format=csv`).expect(200);
    expect(res.headers['content-type']).toMatch(/^text\/csv/);
    expect(res.headers['content-disposition']).toBe(
      `attachment; filename="onboarding-nimal-silva-tasks-${from}_${to}.csv"`,
    );
    const csv = (res.body as Buffer).toString('utf8');
    expect(
      csv.startsWith('\uFEFFdate,title,description,category,status,priority,createdAt,updatedAt\n'),
    ).toBe(true);
    expect(csv).toContain(`${to},"'=HYPERLINK(""https://evil.example"")",,OTHER,TODO,LOW,`);
  });

  it('zips one CSV per section for combined reports, and renders PDFs', async () => {
    const zip = await download('recruit', `${range}&type=combined&format=csv`).expect(200);
    expect(zip.headers['content-type']).toBe('application/zip');
    expect(zip.headers['content-disposition']).toContain(`-combined-${from}_${to}.zip"`);
    const body = zip.body as Buffer;
    expect(body.subarray(0, 2).toString()).toBe('PK');
    for (const name of ['tasks.csv', 'issues.csv', 'feedback.csv'])
      expect(body.includes(name)).toBe(true);
    expect(body.includes('notes.csv')).toBe(false);
    const withNotes = await download(
      'recruit',
      `${range}&type=combined&includeNotes=true&format=csv`,
    ).expect(200);
    expect((withNotes.body as Buffer).includes('notes.csv')).toBe(true);

    const pdf = await download(
      'manager',
      `${range}&type=combined&includeNotes=true&format=pdf&ownerId=${id.recruit}`,
    ).expect(200);
    expect(pdf.headers['content-type']).toBe('application/pdf');
    expect((pdf.body as Buffer).subarray(0, 5).toString()).toBe('%PDF-');
    const empty = await download('loner', `${range}&type=issues&format=pdf`).expect(200);
    expect((empty.body as Buffer).subarray(0, 5).toString()).toBe('%PDF-');
  });

  it('limits downloads to 10 a minute per user, but not previews', async () => {
    const query = `${range}&type=tasks&format=csv`;
    // The previous test already downloaded one PDF as the loner.
    for (let i = 0; i < 9; i++) await download('loner', query).expect(200);
    expectError(await get('loner', query), 429, 'RATE_LIMITED');
    await preview('loner', `${range}&type=tasks`);
    await download('recruit', query).expect(200);
  });
});
