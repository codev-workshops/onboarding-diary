/** Prisma's `contains` passes `%` and `_` through to ILIKE; escape them so search is plain text. */
export function escapeLike(text: string): string {
  return text.replace(/[\\%_]/g, '\\$&');
}
