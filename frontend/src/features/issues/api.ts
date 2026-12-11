import createClient from "openapi-fetch";
import { authFetch } from "@/lib/api/client";
import { unwrap, type ProblemDetail } from "@/lib/api/errors";
import type { UserProfile } from "@/features/auth/AuthContext";

export type IssuePriority = "LOW" | "MEDIUM" | "HIGH";
export type IssueStatus = "OPEN" | "IN_PROGRESS" | "RESOLVED" | "CLOSED";

export type Issue = {
  id: number;
  reporterId: number;
  reporterName: string;
  assigneeId: number | null;
  assigneeName: string | null;
  taskId: number | null;
  title: string;
  description: string;
  priority: IssuePriority;
  status: IssueStatus;
  resolvedAt: string | null;
  createdAt: string;
  updatedAt: string;
};

export type IssueComment = {
  id: number;
  issueId: number;
  authorId: number;
  authorName: string;
  authorRole?: UserProfile["role"];
  body: string;
  createdAt: string;
  updatedAt: string;
};

export type PageResponse<T> = {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
};

export type IssueListParams = {
  status?: IssueStatus;
  priority?: IssuePriority;
  reporterId?: number;
  page?: number;
  size?: number;
  sort?: string;
};

export type IssuePayload = {
  title: string;
  description: string;
  priority: IssuePriority;
  taskId?: number | null;
};

export type IssueStatusPayload = {
  status: IssueStatus;
};

export type CommentPayload = {
  body: string;
};

type ProblemResponse = {
  content: { "application/problem+json": ProblemDetail };
};

export interface IssuesPaths {
  "/api/v1/issues": {
    get: {
      parameters: { query?: IssueListParams };
      responses: {
        200: { content: { "application/json": PageResponse<Issue> } };
        401: ProblemResponse;
        403: ProblemResponse;
      };
    };
    post: {
      requestBody: { content: { "application/json": IssuePayload } };
      responses: {
        201: { content: { "application/json": Issue } };
        400: ProblemResponse;
        401: ProblemResponse;
        403: ProblemResponse;
      };
    };
  };
  "/api/v1/issues/{id}": {
    get: {
      parameters: { path: { id: number } };
      responses: {
        200: { content: { "application/json": Issue } };
        401: ProblemResponse;
        404: ProblemResponse;
      };
    };
    put: {
      parameters: { path: { id: number } };
      requestBody: { content: { "application/json": IssuePayload } };
      responses: {
        200: { content: { "application/json": Issue } };
        400: ProblemResponse;
        401: ProblemResponse;
        403: ProblemResponse;
        404: ProblemResponse;
        409: ProblemResponse;
      };
    };
    delete: {
      parameters: { path: { id: number } };
      responses: {
        204: { content?: never };
        401: ProblemResponse;
        403: ProblemResponse;
        404: ProblemResponse;
      };
    };
  };
  "/api/v1/issues/{id}/status": {
    patch: {
      parameters: { path: { id: number } };
      requestBody: { content: { "application/json": IssueStatusPayload } };
      responses: {
        200: { content: { "application/json": Issue } };
        400: ProblemResponse;
        401: ProblemResponse;
        403: ProblemResponse;
        404: ProblemResponse;
        409: ProblemResponse;
      };
    };
  };
  "/api/v1/issues/{id}/comments": {
    get: {
      parameters: { path: { id: number }; query?: { page?: number; size?: number } };
      responses: {
        200: { content: { "application/json": PageResponse<IssueComment> | IssueComment[] } };
        401: ProblemResponse;
        404: ProblemResponse;
      };
    };
    post: {
      parameters: { path: { id: number } };
      requestBody: { content: { "application/json": CommentPayload } };
      responses: {
        201: { content: { "application/json": IssueComment } };
        400: ProblemResponse;
        401: ProblemResponse;
        404: ProblemResponse;
      };
    };
  };
  "/api/v1/issues/{id}/comments/{commentId}": {
    put: {
      parameters: { path: { id: number; commentId: number } };
      requestBody: { content: { "application/json": CommentPayload } };
      responses: {
        200: { content: { "application/json": IssueComment } };
        400: ProblemResponse;
        401: ProblemResponse;
        403: ProblemResponse;
        404: ProblemResponse;
      };
    };
    delete: {
      parameters: { path: { id: number; commentId: number } };
      responses: {
        204: { content?: never };
        401: ProblemResponse;
        403: ProblemResponse;
        404: ProblemResponse;
      };
    };
  };
}

const baseUrl =
  typeof window === "undefined" ? (process.env.BACKEND_URL ?? "http://localhost:8080") : window.location.origin;

export const issuesClient = createClient<IssuesPaths>({
  baseUrl,
  fetch: (request) => authFetch(request),
});

export const issuesApi = {
  list(params: IssueListParams = {}) {
    return unwrap(issuesClient.GET("/api/v1/issues", { params: { query: params } }));
  },
  get(id: number) {
    return unwrap(issuesClient.GET("/api/v1/issues/{id}", { params: { path: { id } } }));
  },
  create(body: IssuePayload) {
    return unwrap(issuesClient.POST("/api/v1/issues", { body }));
  },
  update(id: number, body: IssuePayload) {
    return unwrap(issuesClient.PUT("/api/v1/issues/{id}", { params: { path: { id } }, body }));
  },
  transitionStatus(id: number, status: IssueStatus) {
    return unwrap(issuesClient.PATCH("/api/v1/issues/{id}/status", { params: { path: { id } }, body: { status } }));
  },
  remove(id: number) {
    return unwrap(issuesClient.DELETE("/api/v1/issues/{id}", { params: { path: { id } } }));
  },
  async listComments(id: number): Promise<IssueComment[]> {
    const collected: IssueComment[] = [];
    for (let page = 0; ; page += 1) {
      const data = await unwrap(
        issuesClient.GET("/api/v1/issues/{id}/comments", { params: { path: { id }, query: { page, size: 100 } } }),
      );
      if (Array.isArray(data)) return data;
      collected.push(...data.items);
      if (collected.length >= data.totalElements || data.items.length === 0) {
        return collected;
      }
    }
  },
  addComment(id: number, body: CommentPayload) {
    return unwrap(issuesClient.POST("/api/v1/issues/{id}/comments", { params: { path: { id } }, body }));
  },
  updateComment(id: number, commentId: number, body: CommentPayload) {
    return unwrap(
      issuesClient.PUT("/api/v1/issues/{id}/comments/{commentId}", { params: { path: { id, commentId } }, body }),
    );
  },
  deleteComment(id: number, commentId: number) {
    return unwrap(
      issuesClient.DELETE("/api/v1/issues/{id}/comments/{commentId}", { params: { path: { id, commentId } } }),
    );
  },
};
