"use client";

import { useQuery } from "@tanstack/react-query";
import { ApiError } from "@/lib/api/errors";
import { fetchDashboardRecruits, fetchDashboardSummary } from "./api";

export const dashboardKeys = {
  all: ["dashboard"] as const,
  summary: (userId?: number) => [...dashboardKeys.all, "summary", userId] as const,
  recruits: (userId?: number) => [...dashboardKeys.all, "recruits", userId] as const,
};

function shouldRetry(failureCount: number, error: unknown): boolean {
  if (error instanceof ApiError && error.status >= 400 && error.status < 500) return false;
  return failureCount < 1;
}

export function useDashboardSummary(userId?: number) {
  return useQuery({
    queryKey: dashboardKeys.summary(userId),
    queryFn: fetchDashboardSummary,
    enabled: userId !== undefined,
    retry: shouldRetry,
  });
}

export function useDashboardRecruits(enabled: boolean, userId?: number) {
  return useQuery({
    queryKey: dashboardKeys.recruits(userId),
    queryFn: fetchDashboardRecruits,
    enabled: enabled && userId !== undefined,
    retry: shouldRetry,
  });
}
