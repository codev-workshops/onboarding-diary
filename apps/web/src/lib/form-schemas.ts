import { ChangePasswordRequest, SignupRequest, UpdateMeRequest } from '@onboarding-diary/shared';
import { z } from 'zod';

const confirmPassword = z.string().min(1, 'Required');

export const SignupForm = SignupRequest.safeExtend({ confirmPassword }).refine(
  (v) => v.password === v.confirmPassword,
  { path: ['confirmPassword'], message: 'Passwords do not match' },
);
export type SignupFormInput = z.input<typeof SignupForm>;

export const ProfileForm = UpdateMeRequest.required();
export type ProfileFormInput = z.input<typeof ProfileForm>;

export const ChangePasswordForm = ChangePasswordRequest.safeExtend({ confirmPassword }).refine(
  (v) => v.newPassword === v.confirmPassword,
  { path: ['confirmPassword'], message: 'Passwords do not match' },
);
export type ChangePasswordFormInput = z.input<typeof ChangePasswordForm>;
