import { z } from 'zod';
import { IsoDate, shiftIsoDate, todayIso } from './dates.js';
import { Role } from './enums.js';

export const PASSWORD_MIN_LENGTH = 12;
export const PASSWORD_MAX_LENGTH = 128;

export const Email = z
  .string()
  .trim()
  .toLowerCase()
  .max(254, 'Must be at most 254 characters')
  .pipe(z.email('Must be a valid email address'));

export const Password = z
  .string()
  .min(PASSWORD_MIN_LENGTH, `Must be at least ${PASSWORD_MIN_LENGTH} characters`)
  .max(PASSWORD_MAX_LENGTH, `Must be at most ${PASSWORD_MAX_LENGTH} characters`);

export const PersonName = z
  .string()
  .trim()
  .min(1, 'Required')
  .max(100, 'Must be at most 100 characters');

export const Department = z
  .string()
  .trim()
  .min(2, 'Must be at least 2 characters')
  .max(100, 'Must be at most 100 characters');

// One day of slack on each side so a browser ahead of / behind UTC is not rejected.
export const StartDate = IsoDate.refine((date) => {
  const today = todayIso();
  return (
    date >= shiftIsoDate(today, { years: -1, days: -1 }) &&
    date <= shiftIsoDate(today, { months: 6, days: 1 })
  );
}, 'Must be within the last year or the next 6 months');

const passwordIsNotEmail = (password: string, email: string) =>
  password.trim().toLowerCase() !== email.trim().toLowerCase();

export const SignupRequest = z
  .strictObject({
    name: PersonName,
    email: Email,
    password: Password,
    department: Department,
    startDate: StartDate,
  })
  .refine((v) => passwordIsNotEmail(v.password, v.email), {
    path: ['password'],
    message: 'Must not be the same as your email',
  });
export type SignupRequest = z.infer<typeof SignupRequest>;

export const LoginRequest = z.strictObject({
  email: z.string().trim().toLowerCase().min(1, 'Required').max(254),
  password: z.string().min(1, 'Required').max(PASSWORD_MAX_LENGTH),
});
export type LoginRequest = z.infer<typeof LoginRequest>;

export const UpdateMeRequest = z.strictObject({
  name: PersonName.optional(),
  department: Department.optional(),
  startDate: StartDate.optional(),
});
export type UpdateMeRequest = z.infer<typeof UpdateMeRequest>;

export const ChangePasswordRequest = z
  .strictObject({
    currentPassword: z.string().min(1, 'Required').max(PASSWORD_MAX_LENGTH),
    newPassword: Password,
  })
  .refine((v) => v.newPassword !== v.currentPassword, {
    path: ['newPassword'],
    message: 'Must be different from your current password',
  });
export type ChangePasswordRequest = z.infer<typeof ChangePasswordRequest>;

export function isPasswordSameAsEmail(password: string, email: string): boolean {
  return !passwordIsNotEmail(password, email);
}

export const PublicUser = z.object({
  id: z.uuid(),
  email: z.string(),
  name: z.string(),
  role: Role,
  department: z.string(),
  startDate: IsoDate,
  isActive: z.boolean(),
  manager: z.object({ id: z.uuid(), name: z.string() }).nullable(),
});
export type PublicUser = z.infer<typeof PublicUser>;

export const AuthResponse = z.object({ accessToken: z.string(), user: PublicUser });
export type AuthResponse = z.infer<typeof AuthResponse>;

export const RefreshResponse = z.object({ accessToken: z.string() });
export type RefreshResponse = z.infer<typeof RefreshResponse>;

export const MeResponse = z.object({ data: PublicUser });
export type MeResponse = z.infer<typeof MeResponse>;
