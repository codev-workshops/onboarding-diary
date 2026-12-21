import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { afterEach, vi } from 'vitest';
import { clearAccessToken } from '../lib/api';

afterEach(() => {
  cleanup();
  clearAccessToken();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});
