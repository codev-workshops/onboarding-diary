import {
  ChangePasswordRequest,
  Department,
  type IsoDate,
  PersonName,
  SignupRequest,
  StartDate,
} from '@onboarding-diary/shared';
import { z } from 'zod';

const confirmPassword = z.string().min(1, 'Required');

export const SignupForm = SignupRequest.safeExtend({ confirmPassword }).refine(
  (v) => v.password === v.confirmPassword,
  { path: ['confirmPassword'], message: 'Passwords do not match' },
);
export type SignupFormInput = z.input<typeof SignupForm>;

/**
 * The saved start date stays valid even once it falls outside the allowed window (e.g. a year
 * after joining), so editing other fields doesn't force a new start date.
 */
export function profileFormFor(savedStartDate: IsoDate) {
  return z.strictObject({
    name: PersonName,
    department: Department,
    startDate: z.string().superRefine((value, ctx) => {
      if (value === savedStartDate) return;
      for (const issue of StartDate.safeParse(value).error?.issues ?? []) {
        ctx.addIssue({ code: 'custom', message: issue.message });
      }
    }),
  });
}

export const ChangePasswordForm = ChangePasswordRequest.safeExtend({ confirmPassword }).refine(
  (v) => v.newPassword === v.confirmPassword,
  { path: ['confirmPassword'], message: 'Passwords do not match' },
);
export type ChangePasswordFormInput = z.input<typeof ChangePasswordForm>;
