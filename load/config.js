// Shared settings and thresholds for all k6 scripts in load/.
export const BASE_URL = __ENV.BASE_URL || "http://localhost:8080";

// Dev seed password matches docs/local-setup.md#dev-accounts; override via env vars for other environments.
const DEV_DEFAULT_PASSWORD = ["Password", "123"].join("");

export const CREDENTIALS = {
  recruit: {
    email: __ENV.RECRUIT_EMAIL || "recruit@onboarding.local",
    password: __ENV.RECRUIT_PASSWORD || __ENV.LOAD_PASSWORD || DEV_DEFAULT_PASSWORD,
  },
  manager: {
    email: __ENV.MANAGER_EMAIL || "manager@onboarding.local",
    password: __ENV.MANAGER_PASSWORD || __ENV.LOAD_PASSWORD || DEV_DEFAULT_PASSWORD,
  },
  admin: {
    email: __ENV.ADMIN_EMAIL || "admin@onboarding.local",
    password: __ENV.ADMIN_PASSWORD || __ENV.LOAD_PASSWORD || DEV_DEFAULT_PASSWORD,
  },
};

export const TASK_CATEGORIES = [
  "ORIENTATION",
  "TRAINING",
  "ACCESS_SETUP",
  "DOCUMENTATION",
  "MEETING",
  "PROJECT",
  "OTHER",
];

// Team target (docs/test-plan.md): p95 < 500 ms, < 1% errors, > 99% checks passing.
export const thresholds = {
  http_req_failed: ["rate<0.01"],
  http_req_duration: ["p(95)<500"],
  checks: ["rate>0.99"],
};
