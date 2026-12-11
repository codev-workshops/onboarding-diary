"use client";

import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useState, type ReactNode } from "react";
import {
  Alert,
  Badge,
  Button,
  Card,
  EmptyState,
  Input,
  PageHeader,
  Select,
  Spinner,
  Table,
  Tabs,
  type BadgeTone,
  type TabItem,
  type TableColumn,
} from "@/components/ui";
import { useAuth } from "@/features/auth/AuthContext";
import { useDashboardRecruits } from "@/features/dashboard/useDashboard";
import { errorMessage } from "@/lib/api/errors";
import {
  downloadReportCsv,
  type AnonymousFeedbackSummary,
  type FeedbackSummaryRow,
  type IssueAgingRow,
  type RecruitProgressRow,
  type ReportFilters,
  type ReportTabId,
  type TaskReportRow,
} from "./api";
import { useFeedbackReport, useIssuesReport, useRecruitProgressReport, useTasksReport } from "./useReports";

const VALID_TABS: readonly ReportTabId[] = ["recruit-progress", "tasks", "issues", "feedback"];

function parseTab(raw: string | null): ReportTabId {
  return VALID_TABS.includes(raw as ReportTabId) ? (raw as ReportTabId) : "recruit-progress";
}

function parseRecruitId(raw: string): number | undefined {
  if (!raw) return undefined;
  const parsed = Number(raw);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : undefined;
}

function formatCategory(category: string): string {
  return category
    .toLowerCase()
    .split("_")
    .map((part) => (part ? part[0].toUpperCase() + part.slice(1) : ""))
    .join(" ");
}

function completionTone(percent: number): BadgeTone {
  if (percent >= 80) return "success";
  if (percent >= 40) return "info";
  return "warning";
}

const RECRUIT_PROGRESS_COLUMNS: TableColumn<RecruitProgressRow>[] = [
  {
    key: "recruit",
    header: "Recruit",
    cell: (row) => (
      <div>
        <div className="font-medium">{row.recruitName}</div>
        <div className="text-muted text-xs">{row.recruitEmail}</div>
      </div>
    ),
  },
  {
    key: "completion",
    header: "Completion",
    cell: (row) => <Badge tone={completionTone(row.completionPercent)}>{row.completionPercent}%</Badge>,
  },
  {
    key: "tasks",
    header: "Tasks done",
    cell: (row) => `${row.tasksDone} / ${row.tasksTotal}`,
  },
  {
    key: "overdue",
    header: "Overdue",
    cell: (row) => <Badge tone={row.overdueTasks > 0 ? "danger" : "neutral"}>{row.overdueTasks}</Badge>,
  },
  {
    key: "openIssues",
    header: "Open issues",
    cell: (row) => <Badge tone={row.openIssues > 0 ? "warning" : "neutral"}>{row.openIssues}</Badge>,
  },
];

const TASK_REPORT_COLUMNS: TableColumn<TaskReportRow>[] = [
  {
    key: "category",
    header: "Category",
    cell: (row) => <span className="font-medium">{formatCategory(row.category)}</span>,
  },
  { key: "todo", header: "To do", cell: (row) => row.todo },
  { key: "inProgress", header: "In progress", cell: (row) => row.inProgress },
  {
    key: "blocked",
    header: "Blocked",
    cell: (row) => <Badge tone={row.blocked > 0 ? "danger" : "neutral"}>{row.blocked}</Badge>,
  },
  {
    key: "done",
    header: "Done",
    cell: (row) => <Badge tone="success">{row.done}</Badge>,
  },
  {
    key: "total",
    header: "Total",
    cell: (row) => <span className="font-semibold">{row.total}</span>,
  },
];

const ISSUE_AGING_COLUMNS: TableColumn<IssueAgingRow>[] = [
  {
    key: "ageBucket",
    header: "Age bucket",
    cell: (row) => <span className="font-medium">{row.ageBucket}</span>,
  },
  { key: "low", header: "Low", cell: (row) => row.low },
  {
    key: "medium",
    header: "Medium",
    cell: (row) => <Badge tone={row.medium > 0 ? "warning" : "neutral"}>{row.medium}</Badge>,
  },
  {
    key: "high",
    header: "High",
    cell: (row) => <Badge tone={row.high > 0 ? "danger" : "neutral"}>{row.high}</Badge>,
  },
  {
    key: "total",
    header: "Total",
    cell: (row) => <span className="font-semibold">{row.total}</span>,
  },
];

const FEEDBACK_REPORT_COLUMNS: TableColumn<FeedbackSummaryRow>[] = [
  {
    key: "recruit",
    header: "Recruit",
    cell: (row) => <span className="font-medium">{row.recruitName}</span>,
  },
  { key: "feedbackCount", header: "Feedback count", cell: (row) => row.feedbackCount },
  {
    key: "averageRating",
    header: "Average rating",
    cell: (row) =>
      row.averageRating !== null ? (
        <Badge tone="info">{row.averageRating.toFixed(1)} / 5</Badge>
      ) : (
        <span className="text-muted">No ratings</span>
      ),
  },
];

function ReportAnonymousSummary({
  summary,
  filteredByRecruit,
}: {
  summary: AnonymousFeedbackSummary;
  filteredByRecruit: boolean;
}) {
  const isSuppressed = filteredByRecruit || !summary.eligible;

  return (
    <Card data-testid="report-anonymous-summary">
      <div className="flex flex-col gap-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h2 className="text-base font-semibold">Anonymous cohort summary</h2>
            <p className="text-muted text-xs">
              Aggregated anonymous recruit feedback for the selected scope with identities removed.
            </p>
          </div>
          <Badge tone={isSuppressed ? "neutral" : "info"} data-testid="report-anonymous-cohort">
            Cohort: {summary.cohortSize} {summary.cohortSize === 1 ? "recruit" : "recruits"}
          </Badge>
        </div>

        {isSuppressed ? (
          <Alert tone="info" title="Anonymous feedback suppressed" data-testid="report-anonymous-summary-suppressed">
            {filteredByRecruit
              ? "Anonymous feedback is suppressed when filtering by a single recruit to protect privacy."
              : `Anonymous feedback is only shown for groups of ${summary.minCohortSize} or more recruits (currently ${summary.cohortSize}).`}
          </Alert>
        ) : (
          <div className="flex flex-col gap-4">
            <dl className="grid grid-cols-1 gap-3 sm:grid-cols-3">
              <div className="rounded-control border-border bg-neutral-soft border p-3">
                <dt className="text-muted text-xs font-medium">Cohort size</dt>
                <dd className="mt-1 text-lg font-semibold" data-testid="report-anonymous-cohort-size">
                  {summary.cohortSize}
                </dd>
              </div>
              <div className="rounded-control border-border bg-neutral-soft border p-3">
                <dt className="text-muted text-xs font-medium">Anonymous submissions</dt>
                <dd className="mt-1 text-lg font-semibold" data-testid="report-anonymous-count">
                  {summary.feedbackCount ?? 0}
                </dd>
              </div>
              <div className="rounded-control border-border bg-neutral-soft border p-3">
                <dt className="text-muted text-xs font-medium">Average rating</dt>
                <dd className="mt-1 text-lg font-semibold" data-testid="report-anonymous-rating">
                  {summary.averageRating !== null ? `${summary.averageRating.toFixed(1)} / 5` : "No ratings"}
                </dd>
              </div>
            </dl>

            {summary.comments.length > 0 ? (
              <div className="flex flex-col gap-2">
                <h3 className="text-sm font-medium">Anonymous comments</h3>
                <ul className="flex flex-col gap-2" data-testid="report-anonymous-comments">
                  {summary.comments.map((comment, index) => (
                    <li
                      key={`${index}-${comment.slice(0, 24)}`}
                      className="rounded-control border-border bg-neutral-soft border p-3 text-sm whitespace-pre-wrap"
                      data-testid="anonymous-comment-item"
                    >
                      {comment}
                    </li>
                  ))}
                </ul>
              </div>
            ) : (
              <p className="text-muted text-sm" data-testid="report-anonymous-comments-empty">
                No anonymous feedback recorded for this period.
              </p>
            )}
          </div>
        )}
      </div>
    </Card>
  );
}

function ReportPanelState({
  isPending,
  isError,
  error,
  onRetry,
  isEmpty,
  hasFilters,
  onResetFilters,
  children,
}: {
  isPending: boolean;
  isError: boolean;
  error: unknown;
  onRetry: () => void;
  isEmpty: boolean;
  hasFilters: boolean;
  onResetFilters: () => void;
  children: ReactNode;
}) {
  if (isPending) {
    return (
      <Card className="flex items-center justify-center py-10">
        <Spinner showLabel label="Loading report…" data-testid="report-loading" />
      </Card>
    );
  }

  if (isError) {
    return (
      <Alert tone="danger" title="Report unavailable" data-testid="report-error">
        <p>{errorMessage(error, "Unable to load this report right now.")}</p>
        <div className="mt-3">
          <Button variant="secondary" onClick={onRetry} data-testid="report-retry">
            Retry
          </Button>
        </div>
      </Alert>
    );
  }

  if (isEmpty) {
    return (
      <EmptyState
        title="No matching records"
        description={
          hasFilters
            ? "Try broadening the date range or clearing the recruit filter."
            : "Data will appear here once onboarding activity is recorded."
        }
        action={
          hasFilters ? (
            <Button variant="secondary" onClick={onResetFilters} data-testid="report-empty-reset">
              Clear filters
            </Button>
          ) : undefined
        }
        data-testid="report-empty"
      />
    );
  }

  return children;
}

export function ReportsView() {
  const { user } = useAuth();
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();

  const searchKey = searchParams.toString();
  const [syncedSearch, setSyncedSearch] = useState(searchKey);
  const [activeTab, setActiveTab] = useState<ReportTabId>(() => parseTab(searchParams.get("tab")));
  const [from, setFrom] = useState(() => searchParams.get("from") ?? "");
  const [to, setTo] = useState(() => searchParams.get("to") ?? "");
  const [recruitIdRaw, setRecruitIdRaw] = useState(() => searchParams.get("recruitId") ?? "");

  const [exporting, setExporting] = useState(false);
  const [exportStatus, setExportStatus] = useState<string | null>(null);
  const [exportError, setExportError] = useState<string | null>(null);

  if (searchKey !== syncedSearch) {
    setSyncedSearch(searchKey);
    setActiveTab(parseTab(searchParams.get("tab")));
    setFrom(searchParams.get("from") ?? "");
    setTo(searchParams.get("to") ?? "");
    setRecruitIdRaw(searchParams.get("recruitId") ?? "");
    setExportStatus(null);
    setExportError(null);
  }

  const filters: ReportFilters = {
    ...(from ? { from } : {}),
    ...(to ? { to } : {}),
    ...(parseRecruitId(recruitIdRaw) !== undefined ? { recruitId: parseRecruitId(recruitIdRaw) } : {}),
  };
  const hasFilters = Boolean(from || to || recruitIdRaw);

  function syncUrl(next: { tab: ReportTabId; from: string; to: string; recruitId: string }) {
    const params = new URLSearchParams();
    if (next.tab !== "recruit-progress") params.set("tab", next.tab);
    if (next.from) params.set("from", next.from);
    if (next.to) params.set("to", next.to);
    if (next.recruitId) params.set("recruitId", next.recruitId);
    const query = params.toString();
    router.replace(query ? `${pathname}?${query}` : pathname);
  }

  function updateTab(tabId: string) {
    const nextTab = parseTab(tabId);
    setActiveTab(nextTab);
    setExportStatus(null);
    setExportError(null);
    syncUrl({ tab: nextTab, from, to, recruitId: recruitIdRaw });
  }

  function updateFrom(value: string) {
    setFrom(value);
    setExportStatus(null);
    setExportError(null);
    syncUrl({ tab: activeTab, from: value, to, recruitId: recruitIdRaw });
  }

  function updateTo(value: string) {
    setTo(value);
    setExportStatus(null);
    setExportError(null);
    syncUrl({ tab: activeTab, from, to: value, recruitId: recruitIdRaw });
  }

  function updateRecruit(value: string) {
    setRecruitIdRaw(value);
    setExportStatus(null);
    setExportError(null);
    syncUrl({ tab: activeTab, from, to, recruitId: value });
  }

  function resetFilters() {
    setFrom("");
    setTo("");
    setRecruitIdRaw("");
    setExportStatus(null);
    setExportError(null);
    syncUrl({ tab: activeTab, from: "", to: "", recruitId: "" });
  }

  async function handleExportCsv() {
    setExporting(true);
    setExportStatus(null);
    setExportError(null);
    try {
      const filename = await downloadReportCsv(activeTab, filters);
      setExportStatus(`Exported ${filename}`);
    } catch (error) {
      setExportError(errorMessage(error, "Unable to export CSV right now."));
    } finally {
      setExporting(false);
    }
  }

  const recruitsListQuery = useDashboardRecruits(Boolean(user), user?.id);
  const recruitProgressQuery = useRecruitProgressReport(filters, activeTab === "recruit-progress");
  const tasksQuery = useTasksReport(filters, activeTab === "tasks");
  const issuesQuery = useIssuesReport(filters, activeTab === "issues");
  const feedbackQuery = useFeedbackReport(filters, activeTab === "feedback");

  const recruitOptions = (recruitsListQuery.data?.items ?? []).map((recruit) => ({
    value: String(recruit.recruitId),
    label: recruit.recruitName,
  }));

  const tabs: TabItem[] = [
    {
      id: "recruit-progress",
      label: "Recruit progress",
      content: (
        <ReportPanelState
          isPending={recruitProgressQuery.isPending}
          isError={recruitProgressQuery.isError}
          error={recruitProgressQuery.error}
          onRetry={() => recruitProgressQuery.refetch()}
          isEmpty={(recruitProgressQuery.data?.items.length ?? 0) === 0}
          hasFilters={hasFilters}
          onResetFilters={resetFilters}
        >
          <Table
            columns={RECRUIT_PROGRESS_COLUMNS}
            rows={recruitProgressQuery.data?.items ?? []}
            rowKey={(row) => row.recruitId}
            rowTestId={(row) => `report-recruit-row-${row.recruitId}`}
            caption="Recruit progress report"
            data-testid="report-table-recruit-progress"
          />
        </ReportPanelState>
      ),
    },
    {
      id: "tasks",
      label: "Tasks by category",
      content: (
        <ReportPanelState
          isPending={tasksQuery.isPending}
          isError={tasksQuery.isError}
          error={tasksQuery.error}
          onRetry={() => tasksQuery.refetch()}
          isEmpty={(tasksQuery.data?.items.length ?? 0) === 0}
          hasFilters={hasFilters}
          onResetFilters={resetFilters}
        >
          <Table
            columns={TASK_REPORT_COLUMNS}
            rows={tasksQuery.data?.items ?? []}
            rowKey={(row) => row.category}
            rowTestId={(row) => `report-task-row-${row.category}`}
            caption="Tasks by category and status report"
            data-testid="report-table-tasks"
          />
        </ReportPanelState>
      ),
    },
    {
      id: "issues",
      label: "Issue aging",
      content: (
        <ReportPanelState
          isPending={issuesQuery.isPending}
          isError={issuesQuery.isError}
          error={issuesQuery.error}
          onRetry={() => issuesQuery.refetch()}
          isEmpty={(issuesQuery.data?.items.length ?? 0) === 0}
          hasFilters={hasFilters}
          onResetFilters={resetFilters}
        >
          <Table
            columns={ISSUE_AGING_COLUMNS}
            rows={issuesQuery.data?.items ?? []}
            rowKey={(row) => row.ageBucket}
            rowTestId={(row) => `report-issue-row-${row.ageBucket}`}
            caption="Issue aging report"
            data-testid="report-table-issues"
          />
        </ReportPanelState>
      ),
    },
    {
      id: "feedback",
      label: "Feedback summary",
      content: (
        <div className="flex flex-col gap-6">
          <ReportPanelState
            isPending={feedbackQuery.isPending}
            isError={feedbackQuery.isError}
            error={feedbackQuery.error}
            onRetry={() => feedbackQuery.refetch()}
            isEmpty={(feedbackQuery.data?.items.length ?? 0) === 0}
            hasFilters={hasFilters}
            onResetFilters={resetFilters}
          >
            <Table
              columns={FEEDBACK_REPORT_COLUMNS}
              rows={feedbackQuery.data?.items ?? []}
              rowKey={(row) => row.recruitId}
              rowTestId={(row) => `report-feedback-row-${row.recruitId}`}
              caption="Feedback summary report"
              data-testid="report-table-feedback"
            />
          </ReportPanelState>

          {!feedbackQuery.isPending && !feedbackQuery.isError && feedbackQuery.data?.anonymousSummary ? (
            <ReportAnonymousSummary
              summary={feedbackQuery.data.anonymousSummary}
              filteredByRecruit={filters.recruitId !== undefined}
            />
          ) : null}
        </div>
      ),
    },
  ];

  return (
    <div data-testid="reports-page">
      <PageHeader
        title="Reports"
        description={
          user?.role === "ADMIN"
            ? "Organisation-wide onboarding progress, tasks, issues and feedback."
            : "Onboarding progress, tasks, issues and feedback for your recruits."
        }
        actions={
          <Button onClick={handleExportCsv} loading={exporting} data-testid="report-export-csv">
            Export CSV
          </Button>
        }
      />

      <div className="flex flex-col gap-6">
        {exportStatus ? (
          <Alert tone="success" data-testid="report-export-status">
            {exportStatus}
          </Alert>
        ) : null}
        {exportError ? (
          <Alert tone="danger" title="Export failed" data-testid="report-export-error">
            {exportError}
          </Alert>
        ) : null}

        <Card className="p-4" data-testid="reports-filter-bar">
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4 lg:items-end">
            <Input
              type="date"
              label="From date"
              value={from}
              onChange={(event) => updateFrom(event.target.value)}
              data-testid="report-filter-from"
            />
            <Input
              type="date"
              label="To date"
              value={to}
              onChange={(event) => updateTo(event.target.value)}
              data-testid="report-filter-to"
            />
            <Select
              label="Recruit"
              placeholder="All recruits"
              options={recruitOptions}
              value={recruitIdRaw}
              onChange={(event) => updateRecruit(event.target.value)}
              data-testid="report-filter-recruit"
            />
            <div className="flex items-end">
              <Button
                variant="secondary"
                onClick={resetFilters}
                disabled={!hasFilters}
                data-testid="report-filter-reset"
              >
                Reset filters
              </Button>
            </div>
          </div>
        </Card>

        <Tabs tabs={tabs} value={activeTab} onChange={updateTab} label="Report views" data-testid="reports-tabs" />
      </div>
    </div>
  );
}
