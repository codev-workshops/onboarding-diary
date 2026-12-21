import { z } from 'zod';
import { DEFAULT_DATABASE_URL } from './database/database-url.js';

export const DEV_JWT_ACCESS_SECRET = 'dev-only-jwt-access-secret-not-for-production-use';

export const EnvSchema = z
  .object({
    NODE_ENV: z.enum(['development', 'test', 'production']).default('development'),
    PORT: z.coerce.number().int().min(1).max(65535).default(3000),
    WEB_ORIGIN: z.url().default('http://localhost:5173'),
    DATABASE_URL: z
      .string()
      .regex(/^postgres(ql)?:\/\//, 'must be a postgres:// connection string')
      .default(DEFAULT_DATABASE_URL),
    JWT_ACCESS_SECRET: z
      .string()
      .min(32, 'must be at least 32 characters')
      .default(DEV_JWT_ACCESS_SECRET),
  })
  .refine(
    (env) => env.NODE_ENV !== 'production' || env.JWT_ACCESS_SECRET !== DEV_JWT_ACCESS_SECRET,
    { path: ['JWT_ACCESS_SECRET'], message: 'must be set to a unique secret in production' },
  );
export type Env = z.infer<typeof EnvSchema>;

export function validateEnv(raw: Record<string, unknown>): Env {
  const result = EnvSchema.safeParse(raw);
  if (!result.success) {
    throw new Error(`Invalid environment configuration:\n${z.prettifyError(result.error)}`);
  }
  return result.data;
}
