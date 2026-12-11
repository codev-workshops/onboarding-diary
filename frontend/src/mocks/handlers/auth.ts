import { http, HttpResponse } from "msw";
import type { components } from "@/lib/api/schema";
import { problem } from "./problem";

type Schemas = components["schemas"];
type UserProfile = Schemas["UserProfile"];
type AuthResponse = Schemas["AuthResponse"];

/** Same dev accounts as the V2 Flyway seed. */
export const MOCK_PASSWORD = ["Password", "123"].join("");
export const MOCK_RESET_TOKEN = "mock-reset-token";

type MockUser = { profile: UserProfile; password: string };

function seedUsers(): MockUser[] {
  const base = { active: true, mustChangePassword: false, managerId: null, managerName: null, startDate: null };
  return [
    {
      password: MOCK_PASSWORD,
      profile: { ...base, id: 1, email: "admin@onboarding.local", fullName: "Ada Admin", role: "ADMIN" },
    },
    {
      password: MOCK_PASSWORD,
      profile: { ...base, id: 2, email: "manager@onboarding.local", fullName: "Morgan Manager", role: "MANAGER" },
    },
    {
      password: MOCK_PASSWORD,
      profile: {
        ...base,
        id: 3,
        email: "recruit@onboarding.local",
        fullName: "Riley Recruit",
        role: "RECRUIT",
        managerId: 2,
        managerName: "Morgan Manager",
        startDate: "2026-01-05",
      },
    },
  ];
}

let users = seedUsers();
let refreshTokens = new Map<string, number>();
let tokenCounter = 0;

/** Restores the seeded users and forgets issued tokens (called between tests). */
export function resetAuthMocks() {
  users = seedUsers();
  refreshTokens = new Map();
  tokenCounter = 0;
}

export function mockAccessToken(userId: number) {
  return `mock-access-${userId}`;
}

function issueTokens(user: MockUser): AuthResponse {
  tokenCounter += 1;
  const refreshToken = `mock-refresh-${user.profile.id}-${tokenCounter}`;
  refreshTokens.set(refreshToken, user.profile.id);
  return {
    accessToken: mockAccessToken(user.profile.id),
    refreshToken,
    tokenType: "Bearer",
    expiresIn: 3600,
    user: user.profile,
  };
}

function caller(request: Request) {
  const match = /^Bearer mock-access-(\d+)$/.exec(request.headers.get("Authorization") ?? "");
  return match ? users.find((user) => user.profile.id === Number(match[1]) && user.profile.active) : undefined;
}

const unauthorized = () => problem(401, "Authentication is required.");
const noContent = () => new HttpResponse(null, { status: 204 });

export const authHandlers = [
  http.post<never, Schemas["LoginRequest"]>("*/api/v1/auth/login", async ({ request }) => {
    const { email, password } = await request.json();
    const user = users.find((u) => u.profile.email === email.trim().toLowerCase());
    if (!user || !user.profile.active || user.password !== password) return problem(401, "Invalid email or password.");
    return HttpResponse.json<AuthResponse>(issueTokens(user));
  }),

  http.post<never, Schemas["SignupRequest"]>("*/api/v1/auth/signup", async ({ request }) => {
    const { email, password, fullName } = await request.json();
    const normalized = email.trim().toLowerCase();
    if (users.some((u) => u.profile.email === normalized)) {
      return problem(409, "An account with this email already exists.");
    }
    const user: MockUser = {
      password,
      profile: {
        id: Math.max(...users.map((u) => u.profile.id)) + 1,
        email: normalized,
        fullName: fullName.trim(),
        role: "RECRUIT",
        managerId: null,
        managerName: null,
        startDate: null,
        active: true,
        mustChangePassword: false,
      },
    };
    users.push(user);
    return HttpResponse.json<AuthResponse>(issueTokens(user), { status: 201 });
  }),

  http.post<never, Schemas["RefreshRequest"]>("*/api/v1/auth/refresh", async ({ request }) => {
    const { refreshToken } = await request.json();
    const userId = refreshTokens.get(refreshToken);
    const user = users.find((u) => u.profile.id === userId && u.profile.active);
    refreshTokens.delete(refreshToken);
    if (!user) return problem(401, "Refresh token is invalid or has expired.");
    return HttpResponse.json<AuthResponse>(issueTokens(user));
  }),

  http.post("*/api/v1/auth/logout", async ({ request }) => {
    if (!caller(request)) return unauthorized();
    const text = await request.text();
    const body = text ? (JSON.parse(text) as Schemas["LogoutRequest"]) : {};
    if (body.refreshToken) refreshTokens.delete(body.refreshToken);
    return noContent();
  }),

  http.get("*/api/v1/auth/me", ({ request }) => {
    const user = caller(request);
    return user ? HttpResponse.json<UserProfile>(user.profile) : unauthorized();
  }),

  http.put<never, Schemas["UpdateProfileRequest"]>("*/api/v1/auth/me", async ({ request }) => {
    const user = caller(request);
    if (!user) return unauthorized();
    const { fullName } = await request.json();
    user.profile = { ...user.profile, fullName: fullName.trim() };
    return HttpResponse.json<UserProfile>(user.profile);
  }),

  http.post<never, Schemas["ChangePasswordRequest"]>("*/api/v1/auth/password/change", async ({ request }) => {
    const user = caller(request);
    if (!user) return unauthorized();
    const { currentPassword, newPassword } = await request.json();
    if (currentPassword !== user.password) {
      const message = "Current password is incorrect.";
      return problem(400, message, [{ field: "currentPassword", message }]);
    }
    user.password = newPassword;
    return noContent();
  }),

  http.post("*/api/v1/auth/password/forgot", () => new HttpResponse(null, { status: 202 })),

  http.post<never, Schemas["ResetPasswordRequest"]>("*/api/v1/auth/password/reset", async ({ request }) => {
    const { token } = await request.json();
    if (token !== MOCK_RESET_TOKEN) {
      const message = "Reset token is invalid or has expired.";
      return problem(400, message, [{ field: "token", message }]);
    }
    return noContent();
  }),
];
