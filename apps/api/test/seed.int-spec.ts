import { execFileSync } from 'node:child_process';
import { PostgreSqlContainer, type StartedPostgreSqlContainer } from '@testcontainers/postgresql';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { verifyPassword } from '../src/auth/password.js';
import { createPgAdapter } from '../src/database/database-url.js';
import { PrismaClient } from '../src/generated/prisma/client.js';
import { DEFAULT_SEED_PASSWORDS, seed } from '../src/database/seed/seed.js';

describe('database migrations and seed', () => {
  let container: StartedPostgreSqlContainer;
  let prisma: PrismaClient;

  beforeAll(async () => {
    container = await new PostgreSqlContainer('postgres:16-alpine').start();
    // A non-default schema proves migrations and the adapter honour `?schema=`.
    const url = `${container.getConnectionUri()}?schema=diary`;
    execFileSync('pnpm', ['exec', 'prisma', 'migrate', 'deploy'], {
      env: { ...process.env, DATABASE_URL: url },
      stdio: 'pipe',
    });
    prisma = new PrismaClient({ adapter: createPgAdapter(url) });
  });

  afterAll(async () => {
    await prisma?.$disconnect();
    await container?.stop();
  });

  const counts = () =>
    Promise.all([
      prisma.user.count(),
      prisma.taskEntry.count(),
      prisma.issueEntry.count(),
      prisma.feedbackNote.count(),
      prisma.additionalNote.count(),
    ]);

  it('creates the demo users and sample entries', async () => {
    const result = await seed(prisma, { passwords: DEFAULT_SEED_PASSWORDS });

    expect(result.sampleEntriesCreated).toBe(true);
    expect(await counts()).toEqual([3, 20, 6, 5, 8]);

    const recruit = await prisma.user.findUniqueOrThrow({
      where: { email: 'recruit@onboarding.local' },
      include: { manager: true },
    });
    expect(recruit.role).toBe('RECRUIT');
    expect(recruit.manager?.email).toBe('manager@onboarding.local');
    expect(recruit.passwordHash).toMatch(/^\$argon2id\$/);
    expect(await verifyPassword(recruit.passwordHash, DEFAULT_SEED_PASSWORDS.recruit)).toBe(true);
  });

  it('is idempotent and keeps existing data on re-run', async () => {
    const admin = await prisma.user.update({
      where: { email: 'admin@onboarding.local' },
      data: { department: 'HR' },
    });

    const result = await seed(prisma, { passwords: DEFAULT_SEED_PASSWORDS });

    expect(result.sampleEntriesCreated).toBe(false);
    expect(await counts()).toEqual([3, 20, 6, 5, 8]);
    expect(result.users.admin.id).toBe(admin.id);
    expect((await prisma.user.findUniqueOrThrow({ where: { id: admin.id } })).department).toBe(
      'HR',
    );
  });

  it('cascades entry deletion with the owner and unassigns recruits when a manager is deleted', async () => {
    await prisma.user.delete({ where: { email: 'manager@onboarding.local' } });
    const recruit = await prisma.user.findUniqueOrThrow({
      where: { email: 'recruit@onboarding.local' },
    });
    expect(recruit.managerId).toBeNull();

    await prisma.user.delete({ where: { id: recruit.id } });
    expect((await counts()).slice(1)).toEqual([0, 0, 0, 0]);
  });
});
