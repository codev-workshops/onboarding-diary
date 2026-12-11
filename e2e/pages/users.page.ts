import { expect, type Locator, type Page } from "@playwright/test";

export type UserRole = "ADMIN" | "MANAGER" | "RECRUIT";

export class UsersPage {
  readonly page: Page;
  readonly root: Locator;
  readonly createButton: Locator;
  readonly feedback: Locator;
  readonly filters: Locator;
  readonly searchInput: Locator;
  readonly roleFilter: Locator;
  readonly statusFilter: Locator;
  readonly clearFiltersButton: Locator;
  readonly table: Locator;
  readonly emptyState: Locator;
  readonly accessDenied: Locator;
  readonly accessDeniedDashboard: Locator;

  readonly createModal: Locator;
  readonly createFullName: Locator;
  readonly createEmail: Locator;
  readonly createRole: Locator;
  readonly createManager: Locator;
  readonly createStartDate: Locator;
  readonly createPassword: Locator;
  readonly createSubmit: Locator;

  readonly assignManagerModal: Locator;
  readonly assignManagerSelect: Locator;
  readonly assignManagerSubmit: Locator;

  readonly statusModal: Locator;
  readonly statusConfirm: Locator;

  constructor(page: Page) {
    this.page = page;
    this.root = page.getByTestId("users-page");
    this.createButton = page.getByTestId("users-create-button");
    this.feedback = page.getByTestId("users-feedback");
    this.filters = page.getByTestId("users-filters");
    this.searchInput = page.getByTestId("users-filter-search");
    this.roleFilter = page.getByTestId("users-filter-role");
    this.statusFilter = page.getByTestId("users-filter-status");
    this.clearFiltersButton = page.getByTestId("users-filter-clear");
    this.table = page.getByTestId("users-table");
    this.emptyState = page.getByTestId("users-empty");
    this.accessDenied = page.getByTestId("access-denied");
    this.accessDeniedDashboard = page.getByTestId("access-denied-dashboard");

    this.createModal = page.getByTestId("create-user-modal");
    this.createFullName = page.getByTestId("create-user-full-name");
    this.createEmail = page.getByTestId("create-user-email");
    this.createRole = page.getByTestId("create-user-role");
    this.createManager = page.getByTestId("create-user-manager");
    this.createStartDate = page.getByTestId("create-user-start-date");
    this.createPassword = page.getByTestId("create-user-password");
    this.createSubmit = page.getByTestId("create-user-submit");

    this.assignManagerModal = page.getByTestId("assign-manager-modal");
    this.assignManagerSelect = page.getByTestId("assign-manager-select");
    this.assignManagerSubmit = page.getByTestId("assign-manager-submit");

    this.statusModal = page.getByTestId("status-user-modal");
    this.statusConfirm = page.getByTestId("status-user-confirm");
  }

  async goto() {
    await this.page.goto("/users");
    await expect(this.root).toBeVisible();
  }

  row(id: number): Locator {
    return this.page.getByTestId(`users-row-${id}`);
  }

  nameCell(id: number): Locator {
    return this.page.getByTestId(`users-name-${id}`);
  }

  emailCell(id: number): Locator {
    return this.page.getByTestId(`users-email-${id}`);
  }

  roleBadge(id: number): Locator {
    return this.page.getByTestId(`users-role-badge-${id}`);
  }

  managerCell(id: number): Locator {
    return this.page.getByTestId(`users-manager-${id}`);
  }

  statusBadge(id: number): Locator {
    return this.page.getByTestId(`users-status-badge-${id}`);
  }

  editButton(id: number): Locator {
    return this.page.getByTestId(`users-edit-${id}`);
  }

  assignManagerButton(id: number): Locator {
    return this.page.getByTestId(`users-assign-manager-${id}`);
  }

  toggleStatusButton(id: number): Locator {
    return this.page.getByTestId(`users-toggle-status-${id}`);
  }

  resetPasswordButton(id: number): Locator {
    return this.page.getByTestId(`users-reset-password-${id}`);
  }

  async filterBySearch(query: string) {
    await this.searchInput.fill(query);
  }

  async filterByRole(role: "" | UserRole) {
    await this.roleFilter.selectOption(role);
  }

  async filterByStatus(status: "" | "true" | "false") {
    await this.statusFilter.selectOption(status);
  }

  async clearFilters() {
    await this.clearFiltersButton.click();
  }

  async createUser(input: {
    fullName: string;
    email: string;
    role?: UserRole;
    managerLabel?: string;
    startDate?: string;
    temporaryPassword: string;
  }) {
    await this.createButton.click();
    await expect(this.createModal).toBeVisible();
    await this.createFullName.fill(input.fullName);
    await this.createEmail.fill(input.email);
    if (input.role) {
      await this.createRole.selectOption(input.role);
    }
    if (input.managerLabel) {
      await this.createManager.selectOption({ label: input.managerLabel });
    }
    if (input.startDate) {
      await this.createStartDate.fill(input.startDate);
    }
    await this.createPassword.fill(input.temporaryPassword);
    await this.createSubmit.click();
    await expect(this.createModal).toHaveCount(0);
    await expect(this.feedback).toContainText(input.email);
  }

  async assignManager(userId: number, managerLabel: string) {
    await this.assignManagerButton(userId).click();
    await expect(this.assignManagerModal).toBeVisible();
    await this.assignManagerSelect.selectOption({ label: managerLabel });
    await this.assignManagerSubmit.click();
    await expect(this.assignManagerModal).toHaveCount(0);
    await expect(this.feedback).toContainText(managerLabel);
  }

  async toggleStatus(userId: number) {
    await this.toggleStatusButton(userId).click();
    await expect(this.statusModal).toBeVisible();
    await this.statusConfirm.click();
    await expect(this.statusModal).toHaveCount(0);
  }
}

export class SignupPage {
  readonly page: Page;
  readonly form: Locator;
  readonly fullName: Locator;
  readonly email: Locator;
  readonly password: Locator;
  readonly confirmPassword: Locator;
  readonly submit: Locator;
  readonly error: Locator;

  constructor(page: Page) {
    this.page = page;
    this.form = page.getByTestId("signup-form");
    this.fullName = page.getByTestId("signup-full-name");
    this.email = page.getByTestId("signup-email");
    this.password = page.getByTestId("signup-password");
    this.confirmPassword = page.getByTestId("signup-confirm-password");
    this.submit = page.getByTestId("signup-submit");
    this.error = page.getByTestId("signup-error");
  }

  async goto() {
    await this.page.goto("/signup");
    await expect(this.form).toBeVisible();
  }

  async signup(fullName: string, email: string, password: string) {
    await this.fullName.fill(fullName);
    await this.email.fill(email);
    await this.password.fill(password);
    await this.confirmPassword.fill(password);
    await this.submit.click();
  }
}

export class ForgotPasswordPage {
  readonly page: Page;
  readonly form: Locator;
  readonly email: Locator;
  readonly submit: Locator;
  readonly success: Locator;
  readonly sendAnother: Locator;
  readonly loginLink: Locator;

  constructor(page: Page) {
    this.page = page;
    this.form = page.getByTestId("forgot-form");
    this.email = page.getByTestId("forgot-email");
    this.submit = page.getByTestId("forgot-submit");
    this.success = page.getByTestId("forgot-success");
    this.sendAnother = page.getByTestId("forgot-send-another");
    this.loginLink = page.getByTestId("forgot-login-link");
  }

  async goto() {
    await this.page.goto("/forgot-password");
    await expect(this.form).toBeVisible();
  }

  async submitEmail(email: string) {
    await this.email.fill(email);
    await this.submit.click();
  }
}

export class ProfilePage {
  readonly page: Page;
  readonly details: Locator;
  readonly fullName: Locator;
  readonly role: Locator;
  readonly email: Locator;
  readonly manager: Locator;
  readonly profileForm: Locator;
  readonly fullNameInput: Locator;
  readonly profileSave: Locator;
  readonly profileMessage: Locator;
  readonly passwordForm: Locator;
  readonly currentPassword: Locator;
  readonly newPassword: Locator;
  readonly confirmPassword: Locator;
  readonly passwordSave: Locator;
  readonly passwordMessage: Locator;

  constructor(page: Page) {
    this.page = page;
    this.details = page.getByTestId("profile-details");
    this.fullName = page.getByTestId("profile-full-name");
    this.role = page.getByTestId("profile-role");
    this.email = page.getByTestId("profile-email");
    this.manager = page.getByTestId("profile-manager");
    this.profileForm = page.getByTestId("profile-form");
    this.fullNameInput = page.getByTestId("profile-full-name-input");
    this.profileSave = page.getByTestId("profile-save");
    this.profileMessage = page.getByTestId("profile-message");
    this.passwordForm = page.getByTestId("password-form");
    this.currentPassword = page.getByTestId("password-current");
    this.newPassword = page.getByTestId("password-new");
    this.confirmPassword = page.getByTestId("password-confirm");
    this.passwordSave = page.getByTestId("password-save");
    this.passwordMessage = page.getByTestId("password-message");
  }

  async goto() {
    await this.page.goto("/profile");
    await expect(this.details).toBeVisible();
  }

  async updateFullName(name: string) {
    await this.fullNameInput.fill(name);
    await this.profileSave.click();
    await expect(this.profileMessage).toContainText("Profile saved.");
  }

  async changePassword(currentPassword: string, newPassword: string) {
    await this.currentPassword.fill(currentPassword);
    await this.newPassword.fill(newPassword);
    await this.confirmPassword.fill(newPassword);
    await this.passwordSave.click();
    await expect(this.passwordMessage).toContainText("Password changed.");
  }
}
