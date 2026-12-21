import { PrismaPg } from '@prisma/adapter-pg';
import { DEFAULT_DATABASE_URL } from '../src/database/database-url.js';
import { seed, seedPasswordsFromEnv } from '../src/database/seed/seed.js';
import { PrismaClient } from '../src/generated/prisma/client.js';

if (process.env.NODE_ENV === 'production') {
  console.error('Refusing to seed demo data with NODE_ENV=production.');
  process.exit(1);
}

const prisma = new PrismaClient({
  adapter: new PrismaPg({ connectionString: process.env.DATABASE_URL ?? DEFAULT_DATABASE_URL }),
});

try {
  const result = await seed(prisma, { passwords: seedPasswordsFromEnv() });
  console.log(
    `Seeded users: ${Object.values(result.users)
      .map((u) => u.email)
      .join(', ')}`,
  );
  console.log(
    result.sampleEntriesCreated
      ? 'Created sample entries for the demo recruit.'
      : 'Demo recruit already has entries; left them unchanged.',
  );
} finally {
  await prisma.$disconnect();
}
