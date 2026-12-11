import AxeBuilder from "@axe-core/playwright";
import { expect, test, type APIRequestContext } from "@playwright/test";
import { randomUUID } from "node:crypto";
import { ACCOUNTS, DEV_PASSWORD } from "../fixtures/accounts";
import { AppShell } from "../pages/app-shell.page";
import { LoginPage } from "../pages/login.page";
import { ForgotPasswordPage, ProfilePage, SignupPage, UsersPage, type UserRole } from "../pages/users.page";

const BACKEND_URL = process.env.BACKEND_URL ?? "http://localhost:8080";
const UPDATED_PASSWORD = ["Updated", "Pass", "456"].join("");
const WRONG_PASSWORD = ["Wrong", "Pass", "999"].join("");

function uniqueEmail(prefix: string): string {
  return `${prefix}-${randomUUID().slice(0, 8)}@onboarding.local`;
}

type CreatedUser = {
  id: number;
  email: string;
  fullName: string;
  role: UserRole;
  managerId: number | null;
  managerName: string | null;
  active: boolean;
};

async function loginApi(request: APIRequestContext, email: string, password: string): Promise<string> {
  const response = await request.post(`${BACKEND_URL}/api/v1/auth/login`, {
    data: { email, password },
  });
  expect(response.status()).toBe(200);
  const body = (await response.json()) as { accessToken: string };
  return body.accessToken;
}

async function createUserViaApi(
  request: APIRequestContext,
  adminToken: string,
  payload: {
    email: string;
    fullName: string;
    role: UserRole;
    managerId?: number | null;
    startDate?: string | null;
    temporaryPassword?: string;
  },
): Promise<CreatedUser> {
  const response = await request.post(`${BACKEND_URL}/api/v1/users`, {
    headers: { Authorization: `Bearer ${adminToken}` },
    data: {
      email: payload.email,
      fullName: payload.fullName,
      role: payload.role,
      managerId: payload.managerId ?? null,
      startDate: payload.startDate ?? null,
      temporaryPassword: payload.temporaryPassword ?? DEV_PASSWORD,
    },
  });
  expect(response.status()).toBe(201);
  return (await response.json()) as CreatedUser;
}

async function findUserByEmailViaApi(
  request: APIRequestContext,
  adminToken: string,
  email: string,
): Promise<CreatedUser> {
  const response = await request.get(`${BACKEND_URL}/api/v1/users?q=${encodeURIComponent(email)}&size=20`, {
    headers: { Authorization: `Bearer ${adminToken}` },
  });
  expect(response.status()).toBe(200);
  const body = (await response.json()) as { items: CreatedUser[] };
  const match = body.items.find((item) => item.email.toLowerCase() === email.toLowerCase());
  expect(match, `Expected user ${email} to exist`).toBeDefined();
  return match!;
}

test.describe("Auth journeys", { tag: "@regression" }, () => {
  test("TC-AUTH-011 user logs in and lands on dashboard", async ({ page }) => {
    const loginPage = new LoginPage(page);
    const shell = new AppShell(page);

    await loginPage.loginAs("admin");
    await shell.expectSignedInAs("ADMIN");
    await expect(page.getByTestId("dashboard-page")).toBeVisible();
  });

  test("TC-AUTH-012 wrong password shows error and stays on login", async ({ page }) => {
    const loginPage = new LoginPage(page);

    await loginPage.goto();
    await loginPage.login(ACCOUNTS.recruit.email, WRONG_PASSWORD);

    await expect(loginPage.error).toBeVisible();
    await expect(page).toHaveURL(/\/login$/);
  });

  test("TC-AUTH-013 new recruit signs up and lands on dashboard", async ({ page }) => {
    const signupPage = new SignupPage(page);
    const shell = new AppShell(page);
    const email = uniqueEmail("signup-recruit");

    await signupPage.goto();
    await signupPage.signup("Samira Signup", email, DEV_PASSWORD);

    await shell.expectSignedInAs("RECRUIT");
    await expect(page.getByTestId("dashboard-page")).toBeVisible();
  });

  test("TC-AUTH-014 forgot password flow submits email and shows confirmation", async ({ page }) => {
    const loginPage = new LoginPage(page);
    const forgotPage = new ForgotPasswordPage(page);

    await loginPage.goto();
    await page.getByTestId("login-forgot-link").click();
    await expect(page).toHaveURL(/\/forgot-password$/);
    await expect(forgotPage.form).toBeVisible();

    await forgotPage.submitEmail(ACCOUNTS.recruit.email);
    await expect(forgotPage.success).toBeVisible();

    await forgotPage.sendAnother.click();
    await expect(forgotPage.form).toBeVisible();
  });

  test("TC-AUTH-015 user updates profile name and changes password", async ({ page, request }) => {
    const email = uniqueEmail("profile-user");
    const signupRes = await request.post(`${BACKEND_URL}/api/v1/auth/signup`, {
      data: { fullName: "Initial Name", email, password: DEV_PASSWORD },
    });
    expect(signupRes.status()).toBe(201);

    const loginPage = new LoginPage(page);
    const shell = new AppShell(page);
    const profilePage = new ProfilePage(page);

    await loginPage.goto();
    await loginPage.login(email, DEV_PASSWORD);
    await shell.expectSignedInAs("RECRUIT");

    await profilePage.goto();
    await expect(profilePage.email).toHaveText(email);
    await profilePage.updateFullName("Renamed Recruit");
    await expect(profilePage.fullName).toHaveText("Renamed Recruit");

    await profilePage.changePassword(DEV_PASSWORD, UPDATED_PASSWORD);

    await shell.openMenu();
    await shell.signOutAndExpectLogin();

    await loginPage.login(email, DEV_PASSWORD);
    await expect(loginPage.error).toBeVisible();

    await loginPage.login(email, UPDATED_PASSWORD);
    await shell.expectSignedInAs("RECRUIT");

    await profilePage.goto();
    await expect(profilePage.fullName).toHaveText("Renamed Recruit");
  });
});

test.describe("User management journeys", { tag: "@regression" }, () => {
  test("TC-USR-001 admin creates a recruit and assigns a manager", async ({ page, request }) => {
    const adminToken = await loginApi(request, ACCOUNTS.admin.email, DEV_PASSWORD);
    const email = uniqueEmail("created-recruit");
    const fullName = "Taylor Newcomer";

    const loginPage = new LoginPage(page);
    const shell = new AppShell(page);
    const usersPage = new UsersPage(page);

    await loginPage.loginAs("admin");
    await shell.expectSignedInAs("ADMIN");
    await usersPage.goto();

    await usersPage.createUser({
      fullName,
      email,
      role: "RECRUIT",
      startDate: "2026-06-01",
      temporaryPassword: DEV_PASSWORD,
    });

    const created = await findUserByEmailViaApi(request, adminToken, email);
    await usersPage.filterBySearch(email);
    await expect(usersPage.row(created.id)).toBeVisible();
    await expect(usersPage.nameCell(created.id)).toHaveText(fullName);
    await expect(usersPage.roleBadge(created.id)).toHaveText("Recruit");
    await expect(usersPage.managerCell(created.id)).toHaveText("Unassigned");
    await expect(usersPage.statusBadge(created.id)).toHaveText("Active");

    await usersPage.assignManager(created.id, "Morgan Manager");
    await expect(usersPage.managerCell(created.id)).toHaveText("Morgan Manager");
  });

  test("TC-USR-002 admin filters user list by search, role, and status", async ({ page, request }) => {
    const adminToken = await loginApi(request, ACCOUNTS.admin.email, DEV_PASSWORD);
    const tag = randomUUID().slice(0, 6);
    const activeRecruit = await createUserViaApi(request, adminToken, {
      email: `filter-rec-${tag}@onboarding.local`,
      fullName: `Filter Recruit ${tag}`,
      role: "RECRUIT",
    });
    const activeManager = await createUserViaApi(request, adminToken, {
      email: `filter-mgr-${tag}@onboarding.local`,
      fullName: `Filter Manager ${tag}`,
      role: "MANAGER",
    });

    const loginPage = new LoginPage(page);
    const shell = new AppShell(page);
    const usersPage = new UsersPage(page);

    await loginPage.loginAs("admin");
    await shell.expectSignedInAs("ADMIN");
    await usersPage.goto();

    await usersPage.filterBySearch(tag);
    await expect(usersPage.row(activeRecruit.id)).toBeVisible();
    await expect(usersPage.row(activeManager.id)).toBeVisible();

    await usersPage.filterByRole("MANAGER");
    await expect(usersPage.row(activeManager.id)).toBeVisible();
    await expect(usersPage.row(activeRecruit.id)).toHaveCount(0);

    await usersPage.filterByStatus("false");
    await expect(usersPage.emptyState).toBeVisible();

    await usersPage.clearFilters();
    await expect(usersPage.table).toBeVisible();
    await expect(usersPage.searchInput).toHaveValue("");
    await expect(usersPage.roleFilter).toHaveValue("");
    await expect(usersPage.statusFilter).toHaveValue("");
  });

  test("TC-USR-003 admin deactivates user and login is blocked", async ({ page, request }) => {
    const adminToken = await loginApi(request, ACCOUNTS.admin.email, DEV_PASSWORD);
    const targetEmail = uniqueEmail("deactivate-me");
    const target = await createUserViaApi(request, adminToken, {
      email: targetEmail,
      fullName: "Devon Deactivate",
      role: "RECRUIT",
    });

    const loginPage = new LoginPage(page);
    const shell = new AppShell(page);
    const usersPage = new UsersPage(page);

    await loginPage.loginAs("admin");
    await shell.expectSignedInAs("ADMIN");
    await usersPage.goto();

    await usersPage.filterBySearch(targetEmail);
    await expect(usersPage.statusBadge(target.id)).toHaveText("Active");

    await usersPage.toggleStatus(target.id);
    await expect(usersPage.feedback).toContainText(`Deactivated ${target.fullName}.`);
    await expect(usersPage.statusBadge(target.id)).toHaveText("Inactive");

    await shell.openMenu();
    await shell.signOutAndExpectLogin();

    await loginPage.login(targetEmail, DEV_PASSWORD);
    await expect(loginPage.error).toBeVisible();
    await expect(page).toHaveURL(/\/login$/);
  });

  test("TC-USR-004 manager sees only own team recruits and no admin controls", async ({ page, request }) => {
    const adminToken = await loginApi(request, ACCOUNTS.admin.email, DEV_PASSWORD);
    const seededManager = await findUserByEmailViaApi(request, adminToken, ACCOUNTS.manager.email);

    const tag = randomUUID().slice(0, 6);
    const otherManager = await createUserViaApi(request, adminToken, {
      email: `other-mgr-${tag}@onboarding.local`,
      fullName: `Other Manager ${tag}`,
      role: "MANAGER",
    });
    const ownRecruit = await createUserViaApi(request, adminToken, {
      email: `own-rec-${tag}@onboarding.local`,
      fullName: `Own Recruit ${tag}`,
      role: "RECRUIT",
      managerId: seededManager.id,
    });
    const otherRecruit = await createUserViaApi(request, adminToken, {
      email: `other-rec-${tag}@onboarding.local`,
      fullName: `Other Recruit ${tag}`,
      role: "RECRUIT",
      managerId: otherManager.id,
    });

    const loginPage = new LoginPage(page);
    const shell = new AppShell(page);
    const usersPage = new UsersPage(page);

    await loginPage.loginAs("manager");
    await shell.expectSignedInAs("MANAGER");
    await usersPage.goto();

    await expect(usersPage.createButton).toHaveCount(0);
    await expect(usersPage.roleFilter).toHaveCount(0);

    await usersPage.filterBySearch(tag);
    await expect(usersPage.row(ownRecruit.id)).toBeVisible();
    await expect(usersPage.row(otherRecruit.id)).toHaveCount(0);
    await expect(usersPage.editButton(ownRecruit.id)).toHaveCount(0);
    await expect(usersPage.assignManagerButton(ownRecruit.id)).toHaveCount(0);
    await expect(usersPage.toggleStatusButton(ownRecruit.id)).toHaveCount(0);
    await expect(usersPage.resetPasswordButton(ownRecruit.id)).toHaveCount(0);
  });

  test("TC-USR-005 recruit cannot access /users", async ({ page }) => {
    const loginPage = new LoginPage(page);
    const shell = new AppShell(page);
    const usersPage = new UsersPage(page);

    await loginPage.loginAs("recruit");
    await shell.expectSignedInAs("RECRUIT");

    await page.goto("/users");
    await expect(usersPage.accessDenied).toBeVisible();
    await expect(usersPage.root).toHaveCount(0);

    await usersPage.accessDeniedDashboard.click();
    await expect(page).toHaveURL(/\/dashboard$/);
  });

  test("TC-USR-006 users and profile pages have no serious accessibility violations", async ({ page }) => {
    const loginPage = new LoginPage(page);
    const shell = new AppShell(page);
    const usersPage = new UsersPage(page);
    const profilePage = new ProfilePage(page);

    await loginPage.loginAs("admin");
    await shell.expectSignedInAs("ADMIN");

    await usersPage.goto();
    await expect(usersPage.table).toBeVisible();
    const usersAxe = await new AxeBuilder({ page }).analyze();
    expect(usersAxe.violations.filter((v) => v.impact === "serious" || v.impact === "critical")).toEqual([]);

    await profilePage.goto();
    const profileAxe = await new AxeBuilder({ page }).analyze();
    expect(profileAxe.violations.filter((v) => v.impact === "serious" || v.impact === "critical")).toEqual([]);
  });
});
