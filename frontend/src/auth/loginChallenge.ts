/**
 * Holds the short-lived login challenge in memory only (never in storage), so a reload or a new tab
 * returns the user to the password step.
 */
export interface LoginChallenge {
  token: string;
  expiresAt?: string;
  email?: string;
}

let current: LoginChallenge | null = null;

export function setLoginChallenge(challenge: LoginChallenge | null): void {
  current = challenge;
}

export function getLoginChallenge(): LoginChallenge | null {
  return current;
}

export function landingPathFor(role: string): string {
  return role === 'PENDING' || role === 'EMAIL_VERIFICATION' ? '/account' : '/dashboard';
}

/** Only same-origin app paths may be used as a post-login return target. */
export function safeNextPath(next: string | null | undefined): string | null {
  return next && next.startsWith('/') && !next.startsWith('//') ? next : null;
}
