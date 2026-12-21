import {
  FeedbackType,
  IssueSeverity,
  Priority,
  TaskCategory,
  TaskStatus,
} from '@onboarding-diary/shared';
import { describe, expect, it } from 'vitest';
import { buildSeedData, daysBefore } from './seed-data.js';

const today = new Date('2026-12-21T00:00:00Z');
const { users, recruitEntries } = buildSeedData(today);
const allEntries = Object.values(recruitEntries).flat();

describe('buildSeedData', () => {
  it('seeds one admin, manager and recruit', () => {
    expect(users.map((u) => [u.email, u.role])).toEqual([
      ['admin@onboarding.local', 'ADMIN'],
      ['manager@onboarding.local', 'MANAGER'],
      ['recruit@onboarding.local', 'RECRUIT'],
    ]);
    expect(users.find((u) => u.key === 'recruit')?.startDate).toEqual(daysBefore(today, 30));
  });

  it('dates every entry within the last 30 days and never in the future', () => {
    const earliest = daysBefore(today, 30);
    for (const entry of allEntries) {
      expect(entry.date.getTime()).toBeGreaterThanOrEqual(earliest.getTime());
      expect(entry.date.getTime()).toBeLessThanOrEqual(today.getTime());
    }
  });

  it('covers every task category, status and priority with ~60% done', () => {
    const { tasks } = recruitEntries;
    expect(new Set(tasks.map((t) => t.category))).toEqual(new Set(TaskCategory.options));
    expect(new Set(tasks.map((t) => t.status))).toEqual(new Set(TaskStatus.options));
    expect(new Set(tasks.map((t) => t.priority))).toEqual(new Set(Priority.options));
    expect(tasks.filter((t) => t.status === 'DONE').length / tasks.length).toBe(0.6);
  });

  it('gives resolved issues resolution notes and a resolvedAt that is not in the future', () => {
    const { issues } = recruitEntries;
    expect(new Set(issues.map((i) => i.severity))).toEqual(new Set(IssueSeverity.options));
    for (const issue of issues) {
      const resolved = issue.status === 'RESOLVED';
      expect(issue.resolutionNotes !== null).toBe(resolved);
      expect(issue.resolvedAt !== null).toBe(resolved);
      if (issue.resolvedAt)
        expect(issue.resolvedAt.getTime()).toBeLessThan(daysBefore(today, -1).getTime());
    }
  });

  it('covers every feedback type and uses valid note tags', () => {
    const { feedback, notes } = recruitEntries;
    expect(new Set(feedback.map((f) => f.type))).toEqual(new Set(FeedbackType.options));
    for (const note of notes) {
      expect(note.tags.length).toBeLessThanOrEqual(10);
      expect(new Set(note.tags).size).toBe(note.tags.length);
      for (const tag of note.tags) expect(tag).toMatch(/^[a-z0-9-]{1,30}$/);
    }
  });
});
