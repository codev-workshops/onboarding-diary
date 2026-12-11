import createClient from "openapi-fetch";
import type { UserProfile } from "@/features/auth/useAuth";
import { authFetch } from "@/lib/api/client";
import { unwrap, type ProblemDetail } from "@/lib/api/errors";

export type FeedbackDirection = "MANAGER_TO_RECRUIT" | "RECRUIT_TO_MANAGER";

export type FeedbackItem = {
  id: number;
  authorId: number | null;
  authorName: string;
  recipientId: number;
  recipientName: string;
  direction: FeedbackDirection;
  rating: number | null;
  body: string;
  anonymous: boolean;
  createdAt: string;
};

export type CreateFeedbackRequest = {
  recipientId: number;
  body: string;
  rating?: number | null;
  anonymous?: boolean;
};

export interface AnonymousFeedbackSummary {
  eligible: boolean;
  minCohortSize: number;
  cohortSize: number;
  feedbackCount: number | null;
  ratedFeedbackCount: number | null;
  averageRating: number | null;
  comments: string[];
}

export type AnonymousSummaryParams = {
  from?: string;
  to?: string;
};

export type PageResponse<T> = {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
};

export type FeedbackListParams = {
  direction?: FeedbackDirection;
  recipientId?: number;
  authorId?: number;
  page?: number;
  size?: number;
  sort?: string;
};

export type FeedbackPaths = {
  "/api/v1/feedback": {
    get: {
      parameters: {
        query?: FeedbackListParams;
      };
      responses: {
        200: { content: { "application/json": PageResponse<FeedbackItem> } };
        401: { content: { "application/problem+json": ProblemDetail } };
        403: { content: { "application/problem+json": ProblemDetail } };
      };
    };
    post: {
      requestBody: {
        content: { "application/json": CreateFeedbackRequest };
      };
      responses: {
        201: { content: { "application/json": FeedbackItem } };
        400: { content: { "application/problem+json": ProblemDetail } };
        401: { content: { "application/problem+json": ProblemDetail } };
        403: { content: { "application/problem+json": ProblemDetail } };
        404: { content: { "application/problem+json": ProblemDetail } };
      };
    };
  };
  "/api/v1/feedback/anonymous-summary": {
    get: {
      parameters: {
        query?: AnonymousSummaryParams;
      };
      responses: {
        200: { content: { "application/json": AnonymousFeedbackSummary } };
        401: { content: { "application/problem+json": ProblemDetail } };
        403: { content: { "application/problem+json": ProblemDetail } };
      };
    };
  };
  "/api/v1/feedback/{id}": {
    get: {
      parameters: {
        path: { id: number };
      };
      responses: {
        200: { content: { "application/json": FeedbackItem } };
        401: { content: { "application/problem+json": ProblemDetail } };
        404: { content: { "application/problem+json": ProblemDetail } };
      };
    };
    delete: {
      parameters: {
        path: { id: number };
      };
      responses: {
        204: { content?: never };
        401: { content: { "application/problem+json": ProblemDetail } };
        403: { content: { "application/problem+json": ProblemDetail } };
        404: { content: { "application/problem+json": ProblemDetail } };
      };
    };
  };
  "/api/v1/users": {
    get: {
      parameters: {
        query?: {
          role?: UserProfile["role"];
          active?: boolean;
          managerId?: number;
          q?: string;
          page?: number;
          size?: number;
          sort?: string;
        };
      };
      responses: {
        200: { content: { "application/json": PageResponse<UserProfile> } };
        401: { content: { "application/problem+json": ProblemDetail } };
        403: { content: { "application/problem+json": ProblemDetail } };
      };
    };
  };
};

const baseUrl =
  typeof window === "undefined" ? (process.env.BACKEND_URL ?? "http://localhost:8080") : window.location.origin;

/** Typed feedback client matching docs/api-spec.md `/api/v1/feedback*` (mock-first until backend lands). */
export const feedbackClient = createClient<FeedbackPaths>({
  baseUrl,
  fetch: (request) => authFetch(request),
});

export function listFeedback(params: FeedbackListParams = {}) {
  return unwrap(feedbackClient.GET("/api/v1/feedback", { params: { query: params } }));
}

export function createFeedback(body: CreateFeedbackRequest) {
  return unwrap(feedbackClient.POST("/api/v1/feedback", { body }));
}

export function deleteFeedback(id: number) {
  return unwrap(feedbackClient.DELETE("/api/v1/feedback/{id}", { params: { path: { id } } }));
}

export function getAnonymousFeedbackSummary(params: AnonymousSummaryParams = {}) {
  return unwrap(feedbackClient.GET("/api/v1/feedback/anonymous-summary", { params: { query: params } }));
}

export function listTeamRecruits() {
  return unwrap(
    feedbackClient.GET("/api/v1/users", {
      params: { query: { role: "RECRUIT", active: true, size: 100 } },
    }),
  );
}
