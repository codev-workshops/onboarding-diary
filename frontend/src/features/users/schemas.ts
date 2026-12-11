import { z } from "zod";

export const PASSWORD_HINT = "10-72 characters, with at least one letter and one digit.";

const email = z
  .string()
  .trim()
  .min(1, "Email is required")
  .max(255, "Email must be at most 255 characters")
  .pipe(z.email("Enter a valid email address"));

const fullName = z.string().trim().min(1, "Full name is required").max(120, "Full name must be at most 120 characters");

const role = z.enum(["ADMIN", "MANAGER", "RECRUIT"]);

const startDate = z
  .string()
  .trim()
  .refine((value) => value === "" || /^\d{4}-\d{2}-\d{2}$/.test(value), "Use YYYY-MM-DD format");

const managerId = z
  .string()
  .trim()
  .refine((value) => value === "" || /^\d+$/.test(value), "Select a valid manager");

const temporaryPassword = z
  .string()
  .min(10, "Password must be at least 10 characters")
  .max(72, "Password must be at most 72 characters")
  .regex(/[A-Za-z]/, "Password must contain a letter")
  .regex(/\d/, "Password must contain a digit")
  .refine((value) => new TextEncoder().encode(value).length <= 72, "Password is too long");

export const createUserSchema = z.object({
  fullName,
  email,
  role,
  managerId,
  startDate,
  temporaryPassword,
});

export const editUserSchema = z.object({
  fullName,
  email,
  role,
  startDate,
});

export const assignManagerSchema = z.object({
  managerId,
});

export type CreateUserValues = z.infer<typeof createUserSchema>;
export type EditUserValues = z.infer<typeof editUserSchema>;
export type AssignManagerValues = z.infer<typeof assignManagerSchema>;
