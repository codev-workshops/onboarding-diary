import { describe, expect, it } from 'vitest';
import { LOGIN_WINDOW_MS, LoginRateLimiter, loginRateLimitKeys } from './login-rate-limiter.js';

describe('LoginRateLimiter', () => {
  const keys = loginRateLimitKeys('a@x.io', '1.2.3.4');

  it('blocks after 5 failures within the window', () => {
    const limiter = new LoginRateLimiter();
    for (let i = 0; i < 4; i++) limiter.recordFailure(keys, 1000 + i);
    expect(limiter.isBlocked(keys, 2000)).toBe(false);
    limiter.recordFailure(keys, 1004);
    expect(limiter.isBlocked(keys, 2000)).toBe(true);
  });

  it('blocks on either key, so another email from the same IP is also blocked', () => {
    const limiter = new LoginRateLimiter();
    for (let i = 0; i < 5; i++) limiter.recordFailure(keys, 1000);
    expect(limiter.isBlocked(loginRateLimitKeys('b@x.io', '1.2.3.4'), 2000)).toBe(true);
    expect(limiter.isBlocked(loginRateLimitKeys('b@x.io', '5.6.7.8'), 2000)).toBe(false);
  });

  it('forgets failures once they are older than 15 minutes', () => {
    const limiter = new LoginRateLimiter();
    for (let i = 0; i < 5; i++) limiter.recordFailure(keys, 1000);
    expect(limiter.isBlocked(keys, 1000 + LOGIN_WINDOW_MS)).toBe(false);
  });

  it('reset clears a single key', () => {
    const limiter = new LoginRateLimiter();
    for (let i = 0; i < 5; i++) limiter.recordFailure(keys, 1000);
    limiter.reset(keys[0]);
    expect(limiter.isBlocked([keys[0]], 1000)).toBe(false);
    expect(limiter.isBlocked([keys[1]], 1000)).toBe(true);
  });
});
