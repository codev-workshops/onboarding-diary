import { PrismaPg } from '@prisma/adapter-pg';

// Matches the docker-compose defaults so local commands work without a .env file.
export const DEFAULT_DATABASE_URL =
  'postgresql://onboarding:onboarding@localhost:5432/onboarding_diary';

// node-postgres ignores Prisma's `?schema=` URL parameter, so pass it to the adapter explicitly.
export function createPgAdapter(connectionString: string): PrismaPg {
  const schema = new URL(connectionString).searchParams.get('schema') ?? undefined;
  return new PrismaPg({ connectionString }, { schema });
}
