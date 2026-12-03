import { apiClient } from './client';

export type RecentEntryType = 'TASK' | 'ISSUE' | 'FEEDBACK' | 'NOTE';

export interface DashboardRecentEntry {
  entryType: RecentEntryType;
  id: string;
  title: string;
  status: string;
  entryDate: string;
  recruitId: string;
  recruitName: string;
  updatedAt: string;
}

export interface DashboardSummary {
  tasks: {
    total: number;
    completed: number;
    completionPercent: number;
    drafts: number;
    byPriority: Record<string, number>;
  };
  issues: {
    total: number;
    open: number;
    drafts: number;
    openBySeverity: Record<string, number>;
  };
  feedback: { total: number; drafts: number };
  notes: { total: number; drafts: number };
  recentEntries: DashboardRecentEntry[];
  pendingUsersCount?: number | null;
  unverifiedUsersCount?: number | null;
}

export async function getDashboard(params?: {
  recruit_id?: string;
  department_id?: string;
}): Promise<DashboardSummary> {
  const res = await apiClient.get<DashboardSummary>('/api/dashboard', { params });
  return res.data;
}
