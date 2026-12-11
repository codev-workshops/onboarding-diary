import createClient from "openapi-fetch";
import { authFetch } from "@/lib/api/client";
import { unwrap, type ProblemDetail } from "@/lib/api/errors";
import type { components } from "@/lib/api/schema";

export type Role = components["schemas"]["Role"];
export type UserProfile = components["schemas"]["UserProfile"];
export type PageMeta = components["schemas"]["PageMeta"];

export type UserPageResponse = PageMeta & {
  items: UserProfile[];
};

export type ListUsersQuery = {
  page?: number;
  size?: number;
  sort?: string;
  role?: Role;
  active?: boolean;
  managerId?: number;
  q?: string;
};

export type CreateUserRequest = {
  email: string;
  fullName: string;
  role: Role;
  managerId?: number | null;
  startDate?: string | null;
  temporaryPassword: string;
};

export type UpdateUserRequest = {
  email: string;
  fullName: string;
  role: Role;
  startDate?: string | null;
};

export type AssignManagerRequest = {
  managerId: number | null;
};

export type UpdateUserStatusRequest = {
  active: boolean;
};

type ProblemResponse = {
  content: {
    "application/problem+json": ProblemDetail;
  };
};

/** OpenAPI-shaped paths matching docs/api-spec.md `/api/v1/users*` endpoints. */
export interface UsersPaths {
  "/api/v1/users": {
    get: {
      parameters: {
        query?: ListUsersQuery;
      };
      responses: {
        200: { content: { "application/json": UserPageResponse } };
        401: ProblemResponse;
        403: ProblemResponse;
      };
    };
    post: {
      requestBody: {
        content: { "application/json": CreateUserRequest };
      };
      responses: {
        201: { content: { "application/json": UserProfile } };
        400: ProblemResponse;
        401: ProblemResponse;
        403: ProblemResponse;
        409: ProblemResponse;
      };
    };
  };
  "/api/v1/users/{id}": {
    get: {
      parameters: {
        path: { id: number };
      };
      responses: {
        200: { content: { "application/json": UserProfile } };
        401: ProblemResponse;
        403: ProblemResponse;
        404: ProblemResponse;
      };
    };
    put: {
      parameters: {
        path: { id: number };
      };
      requestBody: {
        content: { "application/json": UpdateUserRequest };
      };
      responses: {
        200: { content: { "application/json": UserProfile } };
        400: ProblemResponse;
        401: ProblemResponse;
        403: ProblemResponse;
        404: ProblemResponse;
        409: ProblemResponse;
      };
    };
  };
  "/api/v1/users/{id}/manager": {
    put: {
      parameters: {
        path: { id: number };
      };
      requestBody: {
        content: { "application/json": AssignManagerRequest };
      };
      responses: {
        200: { content: { "application/json": UserProfile } };
        400: ProblemResponse;
        401: ProblemResponse;
        403: ProblemResponse;
        404: ProblemResponse;
      };
    };
  };
  "/api/v1/users/{id}/status": {
    put: {
      parameters: {
        path: { id: number };
      };
      requestBody: {
        content: { "application/json": UpdateUserStatusRequest };
      };
      responses: {
        200: { content: { "application/json": UserProfile } };
        400: ProblemResponse;
        401: ProblemResponse;
        403: ProblemResponse;
        404: ProblemResponse;
        409: ProblemResponse;
      };
    };
  };
  "/api/v1/users/{id}/password-reset": {
    post: {
      parameters: {
        path: { id: number };
      };
      responses: {
        202: { content?: never };
        401: ProblemResponse;
        403: ProblemResponse;
        404: ProblemResponse;
      };
    };
  };
}

const baseUrl =
  typeof window === "undefined" ? (process.env.BACKEND_URL ?? "http://localhost:8080") : window.location.origin;

export const usersClient = createClient<UsersPaths>({
  baseUrl,
  fetch: (request) => authFetch(request),
});

export function listUsers(query: ListUsersQuery) {
  return unwrap(usersClient.GET("/api/v1/users", { params: { query } }));
}

export function getUser(id: number) {
  return unwrap(usersClient.GET("/api/v1/users/{id}", { params: { path: { id } } }));
}

export function createUser(body: CreateUserRequest) {
  return unwrap(usersClient.POST("/api/v1/users", { body }));
}

export function updateUser(id: number, body: UpdateUserRequest) {
  return unwrap(usersClient.PUT("/api/v1/users/{id}", { params: { path: { id } }, body }));
}

export function assignManager(id: number, body: AssignManagerRequest) {
  return unwrap(usersClient.PUT("/api/v1/users/{id}/manager", { params: { path: { id } }, body }));
}

export function updateUserStatus(id: number, body: UpdateUserStatusRequest) {
  return unwrap(usersClient.PUT("/api/v1/users/{id}/status", { params: { path: { id } }, body }));
}

export function triggerPasswordReset(id: number) {
  return unwrap(usersClient.POST("/api/v1/users/{id}/password-reset", { params: { path: { id } } }));
}
