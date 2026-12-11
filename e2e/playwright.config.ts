import { defineConfig, devices } from "@playwright/test";

const FRONTEND_URL = process.env.FRONTEND_URL ?? "http://localhost:3000";
const BACKEND_URL = process.env.BACKEND_URL ?? "http://localhost:8080";
const isCI = !!process.env.CI;

export default defineConfig({
  testDir: "./tests",
  fullyParallel: true,
  forbidOnly: isCI,
  retries: isCI ? 2 : 0,
  workers: isCI ? 2 : undefined,
  reporter: isCI ? [["github"], ["html", { open: "never" }]] : [["list"], ["html", { open: "never" }]],
  use: {
    baseURL: FRONTEND_URL,
    trace: "on-first-retry",
    screenshot: "only-on-failure",
  },
  projects: [
    { name: "chromium", use: { ...devices["Desktop Chrome"] } },
    { name: "firefox", use: { ...devices["Desktop Firefox"] } },
    { name: "webkit", use: { ...devices["Desktop Safari"] } },
    { name: "mobile-chrome", use: { ...devices["Pixel 7"] } },
  ],
  // Starts both servers unless already running locally; CI overrides the commands to reuse built artifacts.
  webServer: [
    {
      command: process.env.E2E_BACKEND_CMD ?? "../backend/mvnw -f ../backend/pom.xml -q spring-boot:run -Dspring-boot.run.profiles=dev",
      url: `${BACKEND_URL}/api/health`,
      reuseExistingServer: !isCI,
      timeout: 180_000,
    },
    {
      command: process.env.E2E_FRONTEND_CMD ?? "npm --prefix ../frontend run build && npm --prefix ../frontend run start",
      url: FRONTEND_URL,
      reuseExistingServer: !isCI,
      timeout: 180_000,
      env: { BACKEND_URL },
    },
  ],
});
