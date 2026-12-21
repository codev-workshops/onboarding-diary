import '@testing-library/jest-dom/vitest';
import { cleanup, configure } from '@testing-library/react';
import { afterEach, vi } from 'vitest';
import { clearAccessToken } from '../lib/api';

// The 1s default fails under load, e.g. when `pnpm test` runs the API's container tests alongside.
configure({ asyncUtilTimeout: 3000 });

afterEach(() => {
  cleanup();
  clearAccessToken();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});
