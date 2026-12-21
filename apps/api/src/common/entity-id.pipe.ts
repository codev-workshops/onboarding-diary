import type { PipeTransform } from '@nestjs/common';
import { Uuid } from '@onboarding-diary/shared';
import { notFound } from './api-exception.js';

/** A malformed `:id` can't match any record, so it answers 404 like any other unknown id. */
export class EntityIdPipe implements PipeTransform<string, string> {
  transform(value: string): string {
    if (!Uuid.safeParse(value).success) throw notFound();
    return value.toLowerCase();
  }
}
