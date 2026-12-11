import { http, HttpResponse } from "msw";
import type {
  AssignManagerRequest,
  CreateUserRequest,
  Role,
  UpdateUserRequest,
  UpdateUserStatusRequest,
  UserPageResponse,
  UserProfile,
} from "@/features/users/api";
import { problem } from "./problem";

const VALID_ROLES = new Set<Role>(["ADMIN", "MANAGER", "RECRUIT"]);

function seedUsers(): UserProfile[] {
  return [
    {
      id: 1,
      email: "admin@onboarding.local",
      fullName: "Ada Admin",
      role: "ADMIN",
      managerId: null,
      managerName: null,
      startDate: null,
      active: true,
      mustChangePassword: false,
    },
    {
      id: 2,
      email: "manager@onboarding.local",
      fullName: "Morgan Manager",
      role: "MANAGER",
      managerId: null,
      managerName: null,
      startDate: null,
      active: true,
      mustChangePassword: false,
    },
    {
      id: 3,
      email: "recruit@onboarding.local",
      fullName: "Riley Recruit",
      role: "RECRUIT",
      managerId: 2,
      managerName: "Morgan Manager",
      startDate: "2026-01-05",
      active: true,
      mustChangePassword: false,
    },
    {
      id: 4,
      email: "jordan.manager@onboarding.local",
      fullName: "Jordan Manager",
      role: "MANAGER",
      managerId: null,
      managerName: null,
      startDate: null,
      active: true,
      mustChangePassword: false,
    },
    {
      id: 5,
      email: "casey.recruit@onboarding.local",
      fullName: "Casey Recruit",
      role: "RECRUIT",
      managerId: 2,
      managerName: "Morgan Manager",
      startDate: "2026-02-10",
      active: true,
      mustChangePassword: false,
    },
    {
      id: 6,
      email: "taylor.recruit@onboarding.local",
      fullName: "Taylor Recruit",
      role: "RECRUIT",
      managerId: 4,
      managerName: "Jordan Manager",
      startDate: "2026-03-01",
      active: true,
      mustChangePassword: false,
    },
    {
      id: 7,
      email: "sam.inactive@onboarding.local",
      fullName: "Sam Inactive",
      role: "RECRUIT",
      managerId: null,
      managerName: null,
      startDate: "2025-11-15",
      active: false,
      mustChangePassword: false,
    },
  ];
}

let users = seedUsers();

/** Restores the seeded users list (call between tests). */
export function resetUsersMocks() {
  users = seedUsers();
}

function caller(request: Request): UserProfile | undefined {
  const match = /^Bearer mock-access-(\d+)$/.exec(request.headers.get("Authorization") ?? "");
  return match ? users.find((user) => user.id === Number(match[1]) && user.active) : undefined;
}

const unauthorized = () => problem(401, "Authentication is required.");
const forbidden = () => problem(403, "You do not have permission to perform this action.");
const notFound = () => problem(404, "User not found.");

function findActiveManager(managerId: number): UserProfile | undefined {
  return users.find((user) => user.id === managerId && user.role === "MANAGER" && user.active);
}

export const usersHandlers = [
  http.get("*/api/v1/users", ({ request }) => {
    const actor = caller(request);
    if (!actor) return unauthorized();
    if (actor.role !== "ADMIN" && actor.role !== "MANAGER") return forbidden();

    const url = new URL(request.url);
    const roleParam = url.searchParams.get("role");
    const activeParam = url.searchParams.get("active");
    const managerIdParam = url.searchParams.get("managerId");
    const q = (url.searchParams.get("q") ?? "").trim().toLowerCase();
    const page = Math.max(0, Number.parseInt(url.searchParams.get("page") ?? "0", 10) || 0);
    const rawSize = Number.parseInt(url.searchParams.get("size") ?? "20", 10) || 20;
    const size = Math.min(100, Math.max(1, rawSize));

    let filtered = actor.role === "MANAGER" ? users.filter((u) => u.managerId === actor.id) : [...users];

    if (roleParam && VALID_ROLES.has(roleParam as Role)) {
      filtered = filtered.filter((u) => u.role === roleParam);
    }
    if (activeParam === "true" || activeParam === "false") {
      const wantActive = activeParam === "true";
      filtered = filtered.filter((u) => u.active === wantActive);
    }
    if (managerIdParam && /^\d+$/.test(managerIdParam)) {
      const wantManagerId = Number(managerIdParam);
      filtered = filtered.filter((u) => u.managerId === wantManagerId);
    }
    if (q) {
      filtered = filtered.filter((u) => u.fullName.toLowerCase().includes(q) || u.email.toLowerCase().includes(q));
    }

    const totalElements = filtered.length;
    const start = page * size;
    const items = filtered.slice(start, start + size);

    return HttpResponse.json<UserPageResponse>({ items, page, size, totalElements });
  }),

  http.get("*/api/v1/users/:id", ({ request, params }) => {
    const actor = caller(request);
    if (!actor) return unauthorized();
    const id = Number(params.id);
    const target = users.find((u) => u.id === id);
    if (!target) return notFound();

    if (actor.role === "RECRUIT" && target.id !== actor.id) return notFound();
    if (actor.role === "MANAGER" && target.id !== actor.id && target.managerId !== actor.id) return notFound();

    return HttpResponse.json<UserProfile>(target);
  }),

  http.post<never, CreateUserRequest>("*/api/v1/users", async ({ request }) => {
    const actor = caller(request);
    if (!actor) return unauthorized();
    if (actor.role !== "ADMIN") return forbidden();

    const body = await request.json();
    const normalizedEmail = body.email.trim().toLowerCase();
    if (users.some((u) => u.email.toLowerCase() === normalizedEmail)) {
      return problem(409, "An account with this email already exists.");
    }

    let managerId: number | null = null;
    let managerName: string | null = null;
    if (body.managerId != null) {
      if (body.role !== "RECRUIT") {
        return problem(400, "Only recruits can be assigned a manager.", [
          { field: "managerId", message: "Only recruits can be assigned a manager." },
        ]);
      }
      const manager = findActiveManager(body.managerId);
      if (!manager) {
        return problem(400, "Selected manager must be an active manager.", [
          { field: "managerId", message: "Selected manager must be an active manager." },
        ]);
      }
      managerId = manager.id;
      managerName = manager.fullName;
    }

    const created: UserProfile = {
      id: Math.max(0, ...users.map((u) => u.id)) + 1,
      email: normalizedEmail,
      fullName: body.fullName.trim(),
      role: body.role,
      managerId,
      managerName,
      startDate: body.startDate ? body.startDate : null,
      active: true,
      mustChangePassword: true,
    };
    users.push(created);
    return HttpResponse.json<UserProfile>(created, { status: 201 });
  }),

  http.put<{ id: string }, UpdateUserRequest>("*/api/v1/users/:id", async ({ request, params }) => {
    const actor = caller(request);
    if (!actor) return unauthorized();
    if (actor.role !== "ADMIN") return forbidden();

    const id = Number(params.id);
    const index = users.findIndex((u) => u.id === id);
    if (index === -1) return notFound();
    const existing = users[index];

    const body = await request.json();
    const normalizedEmail = body.email.trim().toLowerCase();
    if (users.some((u) => u.id !== id && u.email.toLowerCase() === normalizedEmail)) {
      return problem(409, "An account with this email already exists.");
    }

    if (existing.role === "MANAGER" && body.role !== "MANAGER" && users.some((u) => u.managerId === existing.id)) {
      return problem(409, "Cannot change role while this manager still has assigned recruits.");
    }

    const nextFullName = body.fullName.trim();
    const updated: UserProfile = {
      ...existing,
      email: normalizedEmail,
      fullName: nextFullName,
      role: body.role,
      startDate: body.startDate ? body.startDate : null,
      ...(body.role !== "RECRUIT" ? { managerId: null, managerName: null } : {}),
    };
    users[index] = updated;

    if (updated.role === "MANAGER" && existing.fullName !== nextFullName) {
      users = users.map((u) => (u.managerId === updated.id ? { ...u, managerName: nextFullName } : u));
    }

    return HttpResponse.json<UserProfile>(updated);
  }),

  http.put<{ id: string }, AssignManagerRequest>("*/api/v1/users/:id/manager", async ({ request, params }) => {
    const actor = caller(request);
    if (!actor) return unauthorized();
    if (actor.role !== "ADMIN") return forbidden();

    const id = Number(params.id);
    const index = users.findIndex((u) => u.id === id);
    if (index === -1) return notFound();
    const existing = users[index];

    if (existing.role !== "RECRUIT") {
      return problem(400, "Only recruits can be assigned a manager.");
    }

    const { managerId } = await request.json();
    if (managerId === null) {
      const updated: UserProfile = { ...existing, managerId: null, managerName: null };
      users[index] = updated;
      return HttpResponse.json<UserProfile>(updated);
    }

    const manager = findActiveManager(managerId);
    if (!manager) {
      return problem(400, "Selected manager must be an active manager.", [
        { field: "managerId", message: "Selected manager must be an active manager." },
      ]);
    }

    const updated: UserProfile = { ...existing, managerId: manager.id, managerName: manager.fullName };
    users[index] = updated;
    return HttpResponse.json<UserProfile>(updated);
  }),

  http.put<{ id: string }, UpdateUserStatusRequest>("*/api/v1/users/:id/status", async ({ request, params }) => {
    const actor = caller(request);
    if (!actor) return unauthorized();
    if (actor.role !== "ADMIN") return forbidden();

    const id = Number(params.id);
    const index = users.findIndex((u) => u.id === id);
    if (index === -1) return notFound();
    const existing = users[index];

    const { active } = await request.json();
    if (!active && existing.id === actor.id) {
      return problem(409, "You cannot deactivate your own account.");
    }

    const updated: UserProfile = { ...existing, active };
    users[index] = updated;
    return HttpResponse.json<UserProfile>(updated);
  }),

  http.post<{ id: string }>("*/api/v1/users/:id/password-reset", ({ request, params }) => {
    const actor = caller(request);
    if (!actor) return unauthorized();
    if (actor.role !== "ADMIN") return forbidden();

    const id = Number(params.id);
    if (!users.some((u) => u.id === id)) return notFound();

    return new HttpResponse(null, { status: 202 });
  }),
];
