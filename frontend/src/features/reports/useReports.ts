"use client";

import { useQuery } from "@tanstack/react-query";
import { ApiError } from "@/lib/api/errors";
import {
  fetchFeedbackReport,
  fetchIssuesReport,
  fetchRecruitProgressReport,
  fetchTasksReport,
  type ReportFilters,
  type ReportTabId,
} from "./api";

export const reportKeys = {
  all: ["reports"] as const,
  tab: (tab: ReportTabId, filters: ReportFilters) => [...reportKeys.all, tab, filters] as const,
};

function shouldRetry(failureCount: number, error: unknown): boolean {
  if (error instanceof ApiError && error.status >= 400 && error.status < 500) return false;
  return failureCount < 1;
}

export function useRecruitProgressReport(filters: ReportFilters, enabled: boolean) {
  return useQuery({
    queryKey: reportKeys.tab("recruit-progress", filters),
    queryFn: () => fetchRecruitProgressReport(filters),
    enabled,
    retry: shouldRetry,
  });
}

export function useTasksReport(filters: ReportFilters, enabled: boolean) {
  return useQuery({
    queryKey: reportKeys.tab("tasks", filters),
    queryFn: () => fetchTasksReport(filters),
    enabled,
    retry: shouldRetry,
  });
}

export function useIssuesReport(filters: ReportFilters, enabled: boolean) {
  return useQuery({
    queryKey: reportKeys.tab("issues", filters),
    queryFn: () => fetchIssuesReport(filters),
    enabled,
    retry: shouldRetry,
  });
}

export function useFeedbackReport(filters: ReportFilters, enabled: boolean) {
  return useQuery({
    queryKey: reportKeys.tab("feedback", filters),
    queryFn: () => fetchFeedbackReport(filters),
    enabled,
    retry: shouldRetry,
  });
}
