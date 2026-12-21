// Loads .env the same way prisma.config.ts does, so NODE_ENV set only in .env is also caught.
import { existsSync } from 'node:fs';

for (const file of ['.env', '../../.env']) {
  if (existsSync(file)) process.loadEnvFile(file);
}

if (process.env.NODE_ENV === 'production') {
  console.error(`Refusing to run ${process.argv[2] ?? 'this command'} with NODE_ENV=production.`);
  process.exit(1);
}
