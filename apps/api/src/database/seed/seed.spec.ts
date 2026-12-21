import { describe, expect, it } from 'vitest';
import { DEFAULT_SEED_PASSWORDS, seedPasswordsFromEnv } from './seed.js';

describe('seedPasswordsFromEnv', () => {
  it('falls back to the demo defaults', () => {
    expect(seedPasswordsFromEnv({})).toEqual(DEFAULT_SEED_PASSWORDS);
  });

  it('uses passwords from the environment', () => {
    expect(seedPasswordsFromEnv({ SEED_ADMIN_PASSWORD: 'a-long-admin-pass' }).admin).toBe(
      'a-long-admin-pass',
    );
  });

  it.each(['short', 'x'.repeat(129)])('rejects a password of length %#', (password) => {
    expect(() => seedPasswordsFromEnv({ SEED_RECRUIT_PASSWORD: password })).toThrow(
      'SEED_RECRUIT_PASSWORD must be 12-128 characters.',
    );
  });
});
