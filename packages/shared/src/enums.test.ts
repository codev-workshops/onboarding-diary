import { describe, expect, it } from 'vitest';
import { TASK_CATEGORY_LABELS, TaskCategory } from './enums.js';
import { HealthResponse } from './health.js';

describe('TaskCategory', () => {
  it('has a label for every category', () => {
    expect(Object.keys(TASK_CATEGORY_LABELS).sort()).toEqual([...TaskCategory.options].sort());
  });
});

describe('HealthResponse', () => {
  it('accepts a valid payload', () => {
    const payload = {
      status: 'ok',
      service: 'onboarding-diary-api',
      version: '0.0.0',
      uptimeSeconds: 1.5,
      timestamp: new Date().toISOString(),
    };
    expect(HealthResponse.parse(payload)).toEqual(payload);
  });

  it('rejects a non-ok status', () => {
    expect(HealthResponse.safeParse({ status: 'down' }).success).toBe(false);
  });
});
