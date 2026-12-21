import { Injectable } from '@nestjs/common';
import { REPORT_EXPORTS_PER_MINUTE } from '@onboarding-diary/shared';

const WINDOW_MS = 60 * 1000;
const SWEEP_THRESHOLD = 10_000;

/**
 * Spec §8.5: at most 10 PDF/CSV exports per user per minute (sliding window).
 * In-memory like the login limiter, so limits are per API instance.
 */
@Injectable()
export class ReportRateLimiter {
  private readonly exports = new Map<string, number[]>();

  tryExport(userId: string, now = Date.now()): boolean {
    if (this.exports.size > SWEEP_THRESHOLD) {
      for (const key of this.exports.keys()) this.recent(key, now);
    }
    const recent = this.recent(userId, now);
    if (recent.length >= REPORT_EXPORTS_PER_MINUTE) return false;
    this.exports.set(userId, [...recent, now]);
    return true;
  }

  private recent(key: string, now: number): number[] {
    const recent = (this.exports.get(key) ?? []).filter((t) => now - t < WINDOW_MS);
    if (recent.length) this.exports.set(key, recent);
    else this.exports.delete(key);
    return recent;
  }
}
