import { Injectable } from '@nestjs/common';

export const LOGIN_MAX_FAILURES = 5;
export const LOGIN_WINDOW_MS = 15 * 60 * 1000;
const SWEEP_THRESHOLD = 10_000;

export const loginRateLimitKeys = (email: string, ip: string): [string, string] => [
  `email:${email}`,
  `ip:${ip}`,
];

/**
 * Counts failed logins per key (email and IP) in a sliding 15-minute window (spec §8.1).
 * In-memory, so limits are per API instance; move to Redis/Postgres before scaling out.
 */
@Injectable()
export class LoginRateLimiter {
  private readonly failures = new Map<string, number[]>();

  isBlocked(keys: string[], now = Date.now()): boolean {
    return keys.some((key) => this.recent(key, now).length >= LOGIN_MAX_FAILURES);
  }

  /**
   * Counts the attempt up front (before the slow password check), so concurrent guesses can't
   * all pass `isBlocked` before any failure is recorded. Returns false when already blocked.
   */
  tryAttempt(keys: string[], now = Date.now()): boolean {
    if (this.isBlocked(keys, now)) return false;
    this.recordFailure(keys, now);
    return true;
  }

  /**
   * Undoes only this successful `tryAttempt`. Other entries stay, since they may be concurrent
   * guesses still being checked and can't be told apart from real failures.
   */
  succeeded(keys: [string, string], attemptAt: number): void {
    for (const key of keys) {
      const attempts = this.failures.get(key);
      const index = attempts?.lastIndexOf(attemptAt) ?? -1;
      if (attempts && index >= 0) attempts.splice(index, 1);
    }
  }

  recordFailure(keys: string[], now = Date.now()): void {
    if (this.failures.size > SWEEP_THRESHOLD) {
      for (const key of this.failures.keys()) this.recent(key, now);
    }
    for (const key of keys) this.failures.set(key, [...this.recent(key, now), now]);
  }

  reset(key: string): void {
    this.failures.delete(key);
  }

  clear(): void {
    this.failures.clear();
  }

  private recent(key: string, now: number): number[] {
    const recent = (this.failures.get(key) ?? []).filter((t) => now - t < LOGIN_WINDOW_MS);
    if (recent.length) this.failures.set(key, recent);
    else this.failures.delete(key);
    return recent;
  }
}
