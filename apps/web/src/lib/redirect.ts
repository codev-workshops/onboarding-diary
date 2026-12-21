/** Only same-origin paths are allowed as `?next=`, so the login page can't be used to redirect off-site. */
export function safeNextPath(next: string | null): string {
  if (!next || !next.startsWith('/') || next.startsWith('//') || next.includes('\\')) {
    return '/dashboard';
  }
  return next;
}
