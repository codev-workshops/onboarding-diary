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
    blocked: number;
    overdue: number;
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
  /** Admin-only counters that ignore the Recruit / Department filters. */
  system?: DashboardSystemCounters | null;
}

export interface DashboardSystemCounters {
  pendingAccounts: number;
  awaitingEmailVerification: number;
  unacknowledgedNotifications: number;
  /** Present only while the latest SMTP connectivity check has failed. */
  smtpWarning: { lastCheckedAt: string | null; reason: string | null } | null;
}

export interface TagCount {
  tag: string;
  count: number;
}

export async function getDashboard(params?: {
  recruit_id?: string;
  department_id?: string;
}): Promise<DashboardSummary> {
  const res = await apiClient.get<DashboardSummary>('/api/dashboard', { params });
  return res.data;
}

export async function getDashboardTags(params?: {
  recruit_id?: string;
  department_id?: string;
}): Promise<TagCount[]> {
  const res = await apiClient.get<TagCount[]>('/api/dashboard/tags', { params });
  return res.data;
}
