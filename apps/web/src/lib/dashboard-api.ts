import { DashboardResponse, type DashboardSummary, type Role } from '@onboarding-diary/shared';
import { apiRequest } from './api';

export const dashboardKeys = {
  all: ['dashboard'] as const,
  /** Keyed by role too: a self-demoted admin must not see their cached all-recruits summary. */
  summary: (role: Role, query: string) => ['dashboard', role, query] as const,
};

export async function getDashboard(query: string): Promise<DashboardSummary> {
  return (await apiRequest(`/dashboard${query ? `?${query}` : ''}`, { schema: DashboardResponse }))
    .data;
}
