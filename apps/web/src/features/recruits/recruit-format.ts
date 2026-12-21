export function formatDaysSinceStart(days: number): string {
  if (days < 0) return `Starts in ${-days} day${days === -1 ? '' : 's'}`;
  return `${days} day${days === 1 ? '' : 's'}`;
}

export function formatLastActivity(iso: string | null): string {
  if (!iso) return 'No activity yet';
  return new Date(iso).toLocaleDateString(undefined, {
    day: 'numeric',
    month: 'short',
    year: 'numeric',
  });
}
