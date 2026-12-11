/** Seeded dev accounts from db/dev/V2_1__dev_seed_accounts.sql (dev profile) (see docs/local-setup.md). */
export const DEV_PASSWORD = process.env.E2E_PASSWORD ?? ["Password", "123"].join("");

export const ACCOUNTS = {
  admin: { email: "admin@onboarding.local", role: "ADMIN" },
  manager: { email: "manager@onboarding.local", role: "MANAGER" },
  recruit: { email: "recruit@onboarding.local", role: "RECRUIT" },
} as const;

export type AccountName = keyof typeof ACCOUNTS;
