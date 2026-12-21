import { existsSync } from 'node:fs';
import { defineConfig, devices } from '@playwright/test';

// Seed passwords and the database URL come from the same env files the API and seed read.
for (const file of ['../../.env', '../../.env.example']) {
  if (existsSync(file)) process.loadEnvFile(file);
}

const isCI = !!process.env.CI;
const webPort = 4173;
const baseURL = process.env.E2E_BASE_URL ?? `http://localhost:${webPort}`;

export default defineConfig({
  testDir: './tests',
  fullyParallel: true,
  forbidOnly: isCI,
  retries: isCI ? 1 : 0,
  // Logins in flight count towards the API's limit of 5 per IP until they succeed.
  workers: isCI ? 2 : 4,
  reporter: isCI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: {
    baseURL,
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [
    {
      name: 'desktop',
      use: { ...devices['Desktop Chrome'] },
    },
    {
      name: 'mobile',
      use: { ...devices['Pixel 7'] },
      testMatch: 'accessibility.spec.ts',
    },
  ],
  // Runs the built API and web bundle (`pnpm build` first); reuses servers that are already up.
  webServer: process.env.E2E_BASE_URL
    ? undefined
    : [
        {
          command: 'pnpm --filter @onboarding-diary/api start',
          url: 'http://localhost:3000/api/v1/health',
          reuseExistingServer: !isCI,
          env: { WEB_ORIGIN: baseURL },
          timeout: 60_000,
        },
        {
          command: `pnpm --filter @onboarding-diary/web preview --port ${webPort} --strictPort`,
          url: baseURL,
          reuseExistingServer: !isCI,
          timeout: 60_000,
        },
      ],
});
