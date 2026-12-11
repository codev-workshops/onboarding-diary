import { z } from "zod";

export const FEEDBACK_BODY_MAX_LENGTH = 4000;

export const createFeedbackSchema = z.object({
  recipientId: z
    .string()
    .trim()
    .min(1, "Recipient is required")
    .refine((value) => /^\d+$/.test(value) && Number(value) > 0, "Please choose a valid recipient"),
  rating: z
    .string()
    .refine(
      (value) => value === "" || (["1", "2", "3", "4", "5"] as const).includes(value as "1" | "2" | "3" | "4" | "5"),
      "Rating must be between 1 and 5",
    ),
  body: z
    .string()
    .trim()
    .min(1, "Feedback is required")
    .max(FEEDBACK_BODY_MAX_LENGTH, `Feedback must be ${FEEDBACK_BODY_MAX_LENGTH} characters or fewer`),
  anonymous: z.boolean(),
});

export type CreateFeedbackFormValues = z.infer<typeof createFeedbackSchema>;
