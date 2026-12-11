import { z } from "zod";
import type { IssuePriority } from "./api";

export const ISSUE_PRIORITIES: IssuePriority[] = ["LOW", "MEDIUM", "HIGH"];

export const issueFormSchema = z.object({
  title: z.string().trim().min(1, "Title is required.").max(200, "Title must be at most 200 characters."),
  description: z
    .string()
    .trim()
    .min(1, "Description is required.")
    .max(4000, "Description must be at most 4000 characters."),
  priority: z.enum(["LOW", "MEDIUM", "HIGH"], { message: "Choose a priority." }),
  taskId: z
    .string()
    .trim()
    .refine((value) => value === "" || (/^\d+$/.test(value) && Number(value) > 0), {
      message: "Task ID must be a positive whole number.",
    }),
});

export type IssueFormValues = z.infer<typeof issueFormSchema>;

export const commentFormSchema = z.object({
  body: z.string().trim().min(1, "Comment cannot be empty.").max(2000, "Comment must be at most 2000 characters."),
});

export type CommentFormValues = z.infer<typeof commentFormSchema>;
