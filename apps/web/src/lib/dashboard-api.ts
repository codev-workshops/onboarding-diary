import { DashboardResponse, type DashboardSummary } from '@onboarding-diary/shared';
import { apiRequest } from './api';

export const dashboardKeys = {
  all: ['dashboard'] as const,
  summary: (query: string) => ['dashboard', query] as const,
};

export async function getDashboard(query: string): Promise<DashboardSummary> {
  return (await apiRequest(`/dashboard${query ? `?${query}` : ''}`, { schema: DashboardResponse }))
    .data;
}
