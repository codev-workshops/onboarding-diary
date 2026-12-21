import * as shared from '@onboarding-diary/shared';
import { describe, expect, it } from 'vitest';
import * as prismaEnums from '../generated/prisma/enums.js';

const ENUMS = [
  'Role',
  'TaskCategory',
  'TaskStatus',
  'Priority',
  'IssueSeverity',
  'IssueStatus',
  'FeedbackType',
] as const;

describe('Prisma enums', () => {
  it.each(ENUMS)('%s matches the shared Zod enum', (name) => {
    expect(Object.values(prismaEnums[name])).toEqual(shared[name].options);
  });
});
