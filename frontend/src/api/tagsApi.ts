import { apiClient } from './client';

export type TagMatchMode = 'ANY' | 'ALL';

export const MAX_TAGS = 20;
export const MAX_TAG_LENGTH = 30;

export async function suggestTags(prefix: string): Promise<string[]> {
  const { data } = await apiClient.get<string[]>('/api/tags/suggest', {
    params: prefix.trim() ? { prefix: prefix.trim() } : {},
  });
  return data;
}

export function normalizeTagList(raw: string[]): string[] {
  const seen = new Set<string>();
  const result: string[] = [];
  for (const item of raw) {
    for (const part of item.split(',')) {
      const cleaned = part.trim().toLowerCase();
      if (cleaned && !seen.has(cleaned)) {
        seen.add(cleaned);
        result.push(cleaned);
      }
    }
  }
  return result;
}

export function validateTagList(tags: string[]): string | null {
  if (tags.length > MAX_TAGS) return `At most ${MAX_TAGS} unique tags are allowed.`;
  if (tags.some((t) => t.length > MAX_TAG_LENGTH)) {
    return `Each tag must be at most ${MAX_TAG_LENGTH} characters.`;
  }
  return null;
}
