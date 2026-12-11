import { z } from "zod";
import { TASK_CATEGORIES } from "./api";

const isoDateRegex = /^\d{4}-\d{2}-\d{2}$/;

const baseTaskFields = {
  title: z.string().trim().min(1, "Title is required.").max(200, "Title must be at most 200 characters."),
  description: z.string().trim().max(4000, "Description must be at most 4000 characters."),
  category: z.enum(TASK_CATEGORIES, { message: "Category is required." }),
  dueDate: z.string().refine((value) => value === "" || isoDateRegex.test(value), {
    message: "Due date must be a valid date.",
  }),
};

export const taskFormSchema = z.object({
  ...baseTaskFields,
  recruitId: z.string(),
});

export function createTaskFormSchema(requireRecruit: boolean) {
  if (!requireRecruit) return taskFormSchema;
  return z.object({
    ...baseTaskFields,
    recruitId: z.string().refine((value) => /^\d+$/.test(value) && Number(value) > 0, {
      message: "Recruit is required.",
    }),
  });
}

export type TaskFormValues = z.infer<typeof taskFormSchema>;
