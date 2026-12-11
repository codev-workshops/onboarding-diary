import { z } from "zod";

/** Mirrors backend validation (LoginRequest, SignupRequest, PasswordPolicy, ...). */
export const PASSWORD_HINT = "10-72 characters, with at least one letter and one digit.";

const email = z
  .string()
  .trim()
  .min(1, "Email is required")
  .max(255, "Email must be at most 255 characters")
  .pipe(z.email("Enter a valid email address"));

const newPassword = z
  .string()
  .min(10, "Password must be at least 10 characters")
  .max(72, "Password must be at most 72 characters")
  .regex(/[A-Za-z]/, "Password must contain a letter")
  .regex(/\d/, "Password must contain a digit")
  .refine((value) => new TextEncoder().encode(value).length <= 72, "Password is too long");

const fullName = z.string().trim().min(1, "Full name is required").max(120, "Full name must be at most 120 characters");

const passwordsMatch = { message: "Passwords do not match", path: ["confirmPassword"] };

export const loginSchema = z.object({
  email,
  password: z.string().min(1, "Password is required").max(72, "Password must be at most 72 characters"),
});

export const signupSchema = z
  .object({ fullName, email, password: newPassword, confirmPassword: z.string() })
  .refine((values) => values.password === values.confirmPassword, passwordsMatch);

export const forgotPasswordSchema = z.object({ email });

export const resetPasswordSchema = z
  .object({ newPassword, confirmPassword: z.string() })
  .refine((values) => values.newPassword === values.confirmPassword, passwordsMatch);

export const profileSchema = z.object({ fullName });

export const changePasswordSchema = z
  .object({
    currentPassword: z.string().min(1, "Current password is required").max(72),
    newPassword,
    confirmPassword: z.string(),
  })
  .refine((values) => values.newPassword === values.confirmPassword, passwordsMatch);

export type LoginValues = z.infer<typeof loginSchema>;
export type SignupValues = z.infer<typeof signupSchema>;
export type ForgotPasswordValues = z.infer<typeof forgotPasswordSchema>;
export type ResetPasswordValues = z.infer<typeof resetPasswordSchema>;
export type ProfileValues = z.infer<typeof profileSchema>;
export type ChangePasswordValues = z.infer<typeof changePasswordSchema>;
