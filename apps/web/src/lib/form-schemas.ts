import {
  ChangePasswordRequest,
  CreateTaskRequest,
  Department,
  EntryDate,
  type IsoDate,
  PersonName,
  Role,
  SignupRequest,
  StartDate,
  TaskCategory,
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
    startDate: startDateOr(savedStartDate),
  });
}

function startDateOr(savedStartDate: IsoDate) {
  return z.string().superRefine((value, ctx) => {
    if (value === savedStartDate) return;
    for (const issue of StartDate.safeParse(value).error?.issues ?? []) {
      ctx.addIssue({ code: 'custom', message: issue.message });
    }
  });
}

/** Admin user edit (spec §7.7); `managerId` is `''` for "not assigned". */
export function userFormFor(savedStartDate: IsoDate) {
  return z.strictObject({
    role: Role,
    department: Department,
    startDate: startDateOr(savedStartDate),
    managerId: z.string(),
  });
}
export type UserFormInput = z.input<ReturnType<typeof userFormFor>>;

export const ChangePasswordForm = ChangePasswordRequest.safeExtend({ confirmPassword }).refine(
  (v) => v.newPassword === v.confirmPassword,
  { path: ['confirmPassword'], message: 'Passwords do not match' },
);
export type ChangePasswordFormInput = z.input<typeof ChangePasswordForm>;

/**
 * The shared task body, plus the owner's earliest allowed entry date and friendlier messages.
 * An edited task's saved date stays valid (e.g. after a later start date moved the window).
 */
export function taskFormFor(earliestDate: IsoDate, savedDate?: IsoDate) {
  return CreateTaskRequest.extend({
    date: EntryDate.refine(
      (d) => d === savedDate || d >= earliestDate,
      `Must be on or after ${earliestDate}`,
    ),
    category: z.string().pipe(z.enum(TaskCategory.options, { error: 'Choose a category' })),
  });
}
