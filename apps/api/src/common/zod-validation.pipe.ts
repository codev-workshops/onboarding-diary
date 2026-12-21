import type { PipeTransform } from '@nestjs/common';
import type { ApiErrorDetail } from '@onboarding-diary/shared';
import type { z } from 'zod';
import { validationError } from './api-exception.js';

export function toErrorDetails(error: z.ZodError): ApiErrorDetail[] {
  return error.issues.flatMap((issue) =>
    issue.code === 'unrecognized_keys'
      ? issue.keys.map((key) => ({
          field: [...issue.path, key].join('.'),
          message: 'Unknown field',
        }))
      : [{ field: issue.path.join('.'), message: issue.message }],
  );
}

/** Validates and transforms a request value with a shared Zod schema, e.g. `@Body(new ZodValidationPipe(SignupRequest))`. */
export class ZodValidationPipe<T extends z.ZodType> implements PipeTransform<unknown, z.output<T>> {
  constructor(private readonly schema: T) {}

  transform(value: unknown): z.output<T> {
    const result = this.schema.safeParse(value);
    if (!result.success) throw validationError(toErrorDetails(result.error));
    return result.data;
  }
}
