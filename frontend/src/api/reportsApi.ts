import axios from 'axios';
import { apiClient } from './client';
import type { CategoryBreakdownRow } from './dashboardApi';
import type { ChecklistProgressDto } from './checklistsApi';

export type ReportType =
  | 'TASKS'
  | 'ISSUES'
  | 'FEEDBACK'
  | 'COMBINED'
  | 'RECRUIT_PROGRESS'
  | 'TEAM_ROLLUP'
  | 'OPEN_RISKS'
  | 'FEEDBACK_THEMES';

export interface ReportParams {
  type: ReportType;
  date_from?: string;
  date_to?: string;
  recruit_id?: string;
  manager_id?: string;
  department_id?: string;
  include_notes?: boolean;
  include_drafts?: boolean;
}

export interface ManagementReportFilterParams {
  recruit_id?: string;
  manager_id?: string;
  department_id?: string;
  date_from?: string;
  date_to?: string;
}

export interface RecruitProgressSummaryResponse {
  recruitId: string;
  recruitName: string;
  recruitEmail: string;
  departmentName: string | null;
  managerName: string | null;
  recruitSince: string | null;
  dateFrom: string | null;
  dateTo: string | null;
  generatedAt: string;
  totalTasks: number;
  completedTasks: number;
  completionPercent: number;
  blockedTasks: number;
  overdueTasks: number;
  estimatedHours: number;
  loggedHours: number;
  tasksByCategory: CategoryBreakdownRow[];
  tasksByPriority: Record<string, number>;
  issuesBySeverity: Record<string, number>;
  issuesByStatus: Record<string, number>;
  issuesByResolutionTime: Record<string, number>;
  averageDaysToResolve: number | null;
  resolvedIssuesCount: number;
  feedbackByType: Record<string, number>;
  checklists: ChecklistProgressDto[];
}

export interface TeamRollupRow {
  recruitId: string;
  recruitName: string;
  recruitEmail: string;
  departmentName: string | null;
  managerName: string | null;
  recruitSince: string | null;
  tasksPublished: number;
  tasksCompleted: number;
  completionPercent: number;
  tasksBlocked: number;
  tasksOverdue: number;
  estimatedHours: number;
  loggedHours: number;
  openHighCriticalIssues: number;
  feedbackPositive: number;
  feedbackSuggestion: number;
  feedbackConcern: number;
  lastActivityDate: string | null;
}

export interface TeamRollupResponse {
  dateFrom: string | null;
  dateTo: string | null;
  generatedAt: string;
  rows: TeamRollupRow[];
}

export interface OpenRiskRow {
  issueId: string;
  recruitId: string;
  recruitName: string;
  managerName: string | null;
  title: string;
  severity: string;
  status: string;
  publishedDate: string;
  daysOpen: number;
  blockedTaskCount: number;
  blockedTaskTitles: string[];
}

export interface OpenRisksResponse {
  dateFrom: string | null;
  dateTo: string | null;
  generatedAt: string;
  rows: OpenRiskRow[];
}

export interface FeedbackThemeRow {
  cohort: string;
  departmentName: string;
  recruitCount: number;
  positiveCount: number;
  positivePercent: number;
  suggestionCount: number;
  suggestionPercent: number;
  concernCount: number;
  concernPercent: number;
  openCount: number;
  closedCount: number;
  totalFeedback: number;
}

export interface FeedbackThemesResponse {
  dateFrom: string | null;
  dateTo: string | null;
  generatedAt: string;
  rows: FeedbackThemeRow[];
}

export async function getRecruitProgressSummary(
  recruitId: string,
  params?: { date_from?: string; date_to?: string },
): Promise<RecruitProgressSummaryResponse> {
  const { data } = await apiClient.get<RecruitProgressSummaryResponse>(
    `/api/reports/recruit-progress/${recruitId}`,
    { params },
  );
  return data;
}

export async function getTeamRollup(
  params?: ManagementReportFilterParams,
): Promise<TeamRollupResponse> {
  const { data } = await apiClient.get<TeamRollupResponse>('/api/reports/team-rollup', { params });
  return data;
}

export async function getOpenRisks(
  params?: ManagementReportFilterParams,
): Promise<OpenRisksResponse> {
  const { data } = await apiClient.get<OpenRisksResponse>('/api/reports/open-risks', { params });
  return data;
}

export async function getFeedbackThemes(
  params?: ManagementReportFilterParams,
): Promise<FeedbackThemesResponse> {
  const { data } = await apiClient.get<FeedbackThemesResponse>('/api/reports/feedback-themes', { params });
  return data;
}

function filenameFromDisposition(disposition: string | undefined, fallback: string): string {
  const match = disposition?.match(/filename="?([^";]+)"?/i);
  return match?.[1] ?? fallback;
}

export async function downloadReportCsv(params: ReportParams): Promise<void> {
  let response;
  try {
    response = await apiClient.get<Blob>('/api/reports/export', {
      params: { ...params, format: 'CSV' },
      responseType: 'blob',
    });
  } catch (err) {
    // Error bodies arrive as Blob because of responseType; decode them so the UI can show the server message.
    if (axios.isAxiosError(err) && err.response?.data instanceof Blob) {
      try {
        err.response.data = JSON.parse(await err.response.data.text());
      } catch {
        // keep original error payload
      }
    }
    throw err;
  }
  const blobUrl = window.URL.createObjectURL(new Blob([response.data], { type: 'text/csv;charset=utf-8;' }));
  const link = document.createElement('a');
  link.href = blobUrl;
  link.setAttribute(
    'download',
    filenameFromDisposition(response.headers?.['content-disposition'], `onboarding-${params.type.toLowerCase()}.csv`)
  );
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.URL.revokeObjectURL(blobUrl);
}
