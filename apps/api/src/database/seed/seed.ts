import { hashPassword } from '../../auth/password.js';
import type { PrismaClient } from '../../generated/prisma/client.js';
import { buildSeedData, type SeedUser, utcToday } from './seed-data.js';

export type SeedPasswords = Record<SeedUser['key'], string>;

// Demo-only defaults, documented in .env.example. The seed refuses to run in production.
export const DEFAULT_SEED_PASSWORDS: SeedPasswords = {
  admin: 'Demo-Admin-Pass-2026',
  manager: 'Demo-Manager-Pass-2026',
  recruit: 'Demo-Recruit-Pass-2026',
};

const PASSWORD_LENGTH = { min: 12, max: 128 };

export function seedPasswordsFromEnv(env: NodeJS.ProcessEnv = process.env): SeedPasswords {
  const passwords: SeedPasswords = {
    admin: env.SEED_ADMIN_PASSWORD || DEFAULT_SEED_PASSWORDS.admin,
    manager: env.SEED_MANAGER_PASSWORD || DEFAULT_SEED_PASSWORDS.manager,
    recruit: env.SEED_RECRUIT_PASSWORD || DEFAULT_SEED_PASSWORDS.recruit,
  };
  for (const [key, password] of Object.entries(passwords)) {
    if (password.length < PASSWORD_LENGTH.min || password.length > PASSWORD_LENGTH.max) {
      throw new Error(
        `SEED_${key.toUpperCase()}_PASSWORD must be ${PASSWORD_LENGTH.min}-${PASSWORD_LENGTH.max} characters.`,
      );
    }
  }
  return passwords;
}

export interface SeedResult {
  users: Record<SeedUser['key'], { id: string; email: string }>;
  sampleEntriesCreated: boolean;
}

/**
 * Idempotent: users are upserted by email and never overwritten, and sample entries are
 * only created when the demo recruit has none, so re-running keeps any demo edits.
 */
export async function seed(
  prisma: PrismaClient,
  { passwords, today = utcToday() }: { passwords: SeedPasswords; today?: Date },
): Promise<SeedResult> {
  const data = buildSeedData(today);
  const users = {} as SeedResult['users'];

  for (const user of data.users) {
    const { key, ...fields } = user;
    const saved = await prisma.user.upsert({
      where: { email: user.email },
      update: {},
      create: {
        ...fields,
        passwordHash: await hashPassword(passwords[key]),
        managerId: key === 'recruit' ? users.manager?.id : undefined,
      },
      select: { id: true, email: true },
    });
    users[key] = saved;
  }

  const ownerId = users.recruit.id;
  const hasEntries = (
    await Promise.all([
      prisma.taskEntry.count({ where: { ownerId } }),
      prisma.issueEntry.count({ where: { ownerId } }),
      prisma.feedbackNote.count({ where: { ownerId } }),
      prisma.additionalNote.count({ where: { ownerId } }),
    ])
  ).some((count) => count > 0);

  if (!hasEntries) {
    const { tasks, issues, feedback, notes } = data.recruitEntries;
    const withOwner = <T>(rows: T[]) => rows.map((row) => ({ ...row, ownerId }));
    await prisma.$transaction([
      prisma.taskEntry.createMany({ data: withOwner(tasks) }),
      prisma.issueEntry.createMany({ data: withOwner(issues) }),
      prisma.feedbackNote.createMany({ data: withOwner(feedback) }),
      prisma.additionalNote.createMany({ data: withOwner(notes) }),
    ]);
  }

  return { users, sampleEntriesCreated: !hasEntries };
}
