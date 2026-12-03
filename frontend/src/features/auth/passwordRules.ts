import { z } from 'zod';

/** V1 password rules, shared by every screen that sets a new password. */
export const newPasswordRule = z
  .string()
  .min(8, 'Password must be at least 8 characters')
  .max(72, 'Password must be at most 72 characters')
  .regex(/[A-Za-z]/, 'Password must include at least one letter')
  .regex(/\d/, 'Password must include at least one number');

export const newPasswordPairSchema = z
  .object({
    newPassword: newPasswordRule,
    confirmPassword: z.string().min(1, 'Please confirm your new password'),
  })
  .refine((data) => data.newPassword === data.confirmPassword, {
    message: 'Passwords do not match',
    path: ['confirmPassword'],
  });

export type NewPasswordPair = z.infer<typeof newPasswordPairSchema>;

const LETTERS = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz';
const DIGITS = '23456789';
const SYMBOLS = '-_!@#';

/** Random password meeting the V1 rules (at least one letter and one number). */
export function generatePassword(length = 14): string {
  const all = LETTERS + DIGITS + SYMBOLS;
  const random = new Uint32Array(length + 4);
  crypto.getRandomValues(random);
  const chars = Array.from(random.slice(0, length), (n) => all[n % all.length]);
  const letterAt = random[length] % length;
  const digitAt = (letterAt + 1 + (random[length + 1] % (length - 1))) % length;
  chars[letterAt] = LETTERS[random[length + 2] % LETTERS.length];
  chars[digitAt] = DIGITS[random[length + 3] % DIGITS.length];
  return chars.join('');
}
