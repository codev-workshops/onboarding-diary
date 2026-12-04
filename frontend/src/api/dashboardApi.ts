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
    blockedByPriority: Record<string, number>;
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

export type PeriodGranularity = 'DAY' | 'WEEK' | 'MONTH';
export type TrendRangeMode = 'LAST_12_MONTHS' | 'ALL_TIME' | 'CUSTOM';

export interface TaskVelocityPoint {
  periodStart: string;
  periodEnd: string;
  label: string;
  partial: boolean;
  createdCount: number;
  completedCount: number;
}

export interface IssueTrendPoint {
  periodStart: string;
  periodEnd: string;
  label: string;
  partial: boolean;
  openedCount: number;
  resolvedCount: number;
}

export interface DashboardTrendsResponse {
  granularity: PeriodGranularity;
  range: TrendRangeMode;
  dateFrom: string;
  dateTo: string;
  taskCompletion: TaskVelocityPoint[];
  issueTrend: IssueTrendPoint[];
  averageDaysToResolve: number | null;
  resolvedIssuesInRange: number;
}

export interface CategoryBreakdownRow {
  categoryId: string | null;
  categoryName: string;
  scope: string;
  other: boolean;
  total: number;
  todo: number;
  inProgress: number;
  blocked: number;
  completed: number;
  completionPercent: number;
}

export interface DashboardCategoriesResponse {
  totalTasks: number;
  totalCategories: number;
  items: CategoryBreakdownRow[];
}

export interface OverdueBucket {
  key: string;
  label: string;
  count: number;
}

export interface DashboardOverdueBucketsResponse {
  totalOverdue: number;
  buckets: OverdueBucket[];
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

export async function getDashboardTrends(params?: {
  granularity?: PeriodGranularity;
  range?: TrendRangeMode;
  date_from?: string;
  date_to?: string;
  recruit_id?: string;
  department_id?: string;
}): Promise<DashboardTrendsResponse> {
  const res = await apiClient.get<DashboardTrendsResponse>('/api/dashboard/trends', { params });
  return res.data;
}

export async function getDashboardCategories(params?: {
  recruit_id?: string;
  department_id?: string;
  limit?: number;
}): Promise<DashboardCategoriesResponse> {
  const res = await apiClient.get<DashboardCategoriesResponse>('/api/dashboard/categories', { params });
  return res.data;
}

export async function getDashboardOverdueBuckets(params?: {
  recruit_id?: string;
  department_id?: string;
}): Promise<DashboardOverdueBucketsResponse> {
  const res = await apiClient.get<DashboardOverdueBucketsResponse>('/api/dashboard/overdue-buckets', { params });
  return res.data;
}
