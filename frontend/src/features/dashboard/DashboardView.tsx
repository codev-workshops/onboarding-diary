"use client";

import Link from "next/link";
import {
  Alert,
  Badge,
  Button,
  buttonClasses,
  Card,
  EmptyState,
  PageHeader,
  Spinner,
  Table,
  type BadgeTone,
  type TableColumn,
} from "@/components/ui";
import { useAuth } from "@/features/auth/AuthContext";
import { ApiStatusCard } from "@/features/health/ApiStatusCard";
import { errorMessage } from "@/lib/api/errors";
import type { DashboardSummary, RecruitProgressItem } from "./api";
import { useDashboardRecruits, useDashboardSummary } from "./useDashboard";

const ROLE_DESCRIPTIONS = {
  RECRUIT: "Track your onboarding tasks, issues, feedback and notes.",
  MANAGER: "Follow how your recruits are progressing.",
  ADMIN: "Oversee onboarding across the organisation.",
} as const;

type StatCardItem = {
  id: string;
  label: string;
  value: number;
  hint?: string;
  badge?: { label: string; tone: BadgeTone };
};

function buildStatCards(summary: DashboardSummary): StatCardItem[] {
  if (summary.role === "RECRUIT") {
    const totalTasks = summary.tasksTodo + summary.tasksInProgress + summary.tasksBlocked + summary.tasksDone;
    return [
      {
        id: "tasks-done",
        label: "Tasks done",
        value: summary.tasksDone,
        hint: `Of ${totalTasks} total tasks`,
        badge: { label: "Done", tone: "success" },
      },
      {
        id: "tasks-in-progress",
        label: "Tasks in progress",
        value: summary.tasksInProgress,
        hint: `To do: ${summary.tasksTodo} · Blocked: ${summary.tasksBlocked}`,
        badge: { label: "Active", tone: "info" },
      },
      {
        id: "tasks-overdue",
        label: "Overdue tasks",
        value: summary.tasksOverdue,
        hint: summary.tasksOverdue > 0 ? "Needs attention" : "All caught up",
        badge: {
          label: summary.tasksOverdue > 0 ? "Action needed" : "On track",
          tone: summary.tasksOverdue > 0 ? "danger" : "success",
        },
      },
      {
        id: "open-issues",
        label: "Open issues",
        value: summary.openIssues,
        hint: summary.openIssues > 0 ? "Active blockers" : "No open blockers",
        badge: {
          label: summary.openIssues > 0 ? "Open" : "Clear",
          tone: summary.openIssues > 0 ? "warning" : "neutral",
        },
      },
      {
        id: "feedback",
        label: "Feedback",
        value: summary.feedbackCount,
        hint: "Given and received",
      },
      {
        id: "notes",
        label: "Diary notes",
        value: summary.notesCount,
        hint: "Your recorded entries",
      },
    ];
  }

  const totalTasks = summary.tasksTodo + summary.tasksInProgress + summary.tasksBlocked + summary.tasksDone;

  if (summary.role === "MANAGER") {
    return [
      {
        id: "recruits",
        label: "Team recruits",
        value: summary.recruitsCount,
        hint: "Assigned to you",
        badge: { label: "Team", tone: "info" },
      },
      {
        id: "tasks-done",
        label: "Team tasks done",
        value: summary.tasksDone,
        hint: `${totalTasks} total · ${summary.tasksInProgress} in progress · ${summary.tasksBlocked} blocked`,
        badge: { label: "Done", tone: "success" },
      },
      {
        id: "tasks-overdue",
        label: "Overdue tasks",
        value: summary.tasksOverdue,
        hint: summary.tasksOverdue > 0 ? "Across your team" : "No overdue tasks",
        badge: {
          label: summary.tasksOverdue > 0 ? "Overdue" : "On track",
          tone: summary.tasksOverdue > 0 ? "danger" : "success",
        },
      },
      {
        id: "open-issues",
        label: "Open issues",
        value: summary.openIssues,
        hint: "Raised by your recruits",
        badge: {
          label: summary.openIssues > 0 ? "Open" : "Clear",
          tone: summary.openIssues > 0 ? "warning" : "neutral",
        },
      },
    ];
  }

  const hasTotalUsers = summary.totalUsers !== undefined && summary.adminsCount !== undefined;
  return [
    {
      id: "total-users",
      label: hasTotalUsers ? "Total users" : "Active team members",
      value: hasTotalUsers ? summary.totalUsers! : summary.managersCount + summary.recruitsCount,
      hint: hasTotalUsers
        ? `Admins: ${summary.adminsCount} · Managers: ${summary.managersCount} · Recruits: ${summary.recruitsCount}`
        : `Managers: ${summary.managersCount} · Recruits: ${summary.recruitsCount}`,
      badge: { label: "Org", tone: "info" },
    },
    {
      id: "tasks-done",
      label: "Tasks done",
      value: summary.tasksDone,
      hint: `${totalTasks} total · ${summary.tasksInProgress} in progress · ${summary.tasksBlocked} blocked`,
      badge: { label: "Done", tone: "success" },
    },
    {
      id: "tasks-overdue",
      label: "Overdue tasks",
      value: summary.tasksOverdue,
      hint: summary.tasksOverdue > 0 ? "Organisation-wide" : "No overdue tasks",
      badge: {
        label: summary.tasksOverdue > 0 ? "Overdue" : "On track",
        tone: summary.tasksOverdue > 0 ? "danger" : "success",
      },
    },
    {
      id: "open-issues",
      label: "Open issues",
      value: summary.openIssues,
      hint: "Active across all teams",
      badge: {
        label: summary.openIssues > 0 ? "Open" : "Clear",
        tone: summary.openIssues > 0 ? "warning" : "neutral",
      },
    },
  ];
}

function completionTone(percent: number): BadgeTone {
  if (percent >= 80) return "success";
  if (percent >= 40) return "info";
  return "warning";
}

const RECRUIT_COLUMNS: TableColumn<RecruitProgressItem>[] = [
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
    cell: (row) => (
      <Badge tone={completionTone(row.completionPercent)} data-testid={`recruit-completion-${row.recruitId}`}>
        {row.completionPercent}%
      </Badge>
    ),
  },
  {
    key: "tasks",
    header: "Tasks done",
    cell: (row) => (
      <span data-testid={`recruit-tasks-${row.recruitId}`}>
        {row.tasksDone} / {row.tasksTotal}
      </span>
    ),
  },
  {
    key: "overdue",
    header: "Overdue",
    cell: (row) => (
      <Badge tone={row.overdueTasks > 0 ? "danger" : "neutral"} data-testid={`recruit-overdue-${row.recruitId}`}>
        {row.overdueTasks}
      </Badge>
    ),
  },
  {
    key: "openIssues",
    header: "Open issues",
    cell: (row) => (
      <Badge tone={row.openIssues > 0 ? "warning" : "neutral"} data-testid={`recruit-issues-${row.recruitId}`}>
        {row.openIssues}
      </Badge>
    ),
  },
];

export function DashboardView() {
  const { user } = useAuth();
  const canViewRecruits = user?.role === "MANAGER" || user?.role === "ADMIN";
  const summaryQuery = useDashboardSummary(user?.id);
  const recruitsQuery = useDashboardRecruits(canViewRecruits, user?.id);

  if (!user) return null;

  const statCards = summaryQuery.data ? buildStatCards(summaryQuery.data) : [];

  return (
    <div data-testid="dashboard-page">
      <PageHeader
        title={`Welcome, ${user.fullName}`}
        description={ROLE_DESCRIPTIONS[user.role]}
        actions={
          canViewRecruits ? (
            <Link href="/reports" className={buttonClasses("secondary")} data-testid="dashboard-view-reports">
              View reports
            </Link>
          ) : undefined
        }
      />

      <div className="flex flex-col gap-6">
        <section aria-labelledby="dashboard-summary-heading" data-testid="dashboard-summary-section">
          <h2 id="dashboard-summary-heading" className="mb-3 text-lg font-semibold">
            Overview
          </h2>
          {summaryQuery.isPending ? (
            <Card className="flex items-center justify-center py-8">
              <Spinner showLabel label="Loading dashboard summary…" data-testid="dashboard-summary-loading" />
            </Card>
          ) : summaryQuery.isError ? (
            <Alert tone="danger" title="Dashboard summary unavailable" data-testid="dashboard-summary-error">
              <p>{errorMessage(summaryQuery.error, "Unable to load your dashboard summary right now.")}</p>
              <div className="mt-3">
                <Button
                  variant="secondary"
                  onClick={() => summaryQuery.refetch()}
                  data-testid="dashboard-summary-retry"
                >
                  Retry
                </Button>
              </div>
            </Alert>
          ) : (
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-4" data-testid="dashboard-summary-cards">
              {statCards.map((stat) => (
                <Card key={stat.id} className="flex flex-col gap-2 p-5" data-testid={`stat-${stat.id}`}>
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-muted text-sm font-medium">{stat.label}</span>
                    {stat.badge ? <Badge tone={stat.badge.tone}>{stat.badge.label}</Badge> : null}
                  </div>
                  <p className="text-3xl font-bold" data-testid={`stat-${stat.id}-value`}>
                    {stat.value}
                  </p>
                  {stat.hint ? <p className="text-muted text-xs">{stat.hint}</p> : null}
                </Card>
              ))}
            </div>
          )}
        </section>

        {canViewRecruits ? (
          <section aria-labelledby="dashboard-recruits-heading" data-testid="dashboard-recruits-section">
            <h2 id="dashboard-recruits-heading" className="mb-3 text-lg font-semibold">
              {user.role === "ADMIN" ? "Recruit progress across organisation" : "Team recruit progress"}
            </h2>
            {recruitsQuery.isPending ? (
              <Card className="flex items-center justify-center py-8">
                <Spinner showLabel label="Loading recruit progress…" data-testid="dashboard-recruits-loading" />
              </Card>
            ) : recruitsQuery.isError ? (
              <Alert tone="danger" title="Recruit progress unavailable" data-testid="dashboard-recruits-error">
                <p>{errorMessage(recruitsQuery.error, "Unable to load recruit progress right now.")}</p>
                <div className="mt-3">
                  <Button
                    variant="secondary"
                    onClick={() => recruitsQuery.refetch()}
                    data-testid="dashboard-recruits-retry"
                  >
                    Retry
                  </Button>
                </div>
              </Alert>
            ) : recruitsQuery.data.items.length === 0 ? (
              <EmptyState
                title="No recruits found"
                description={
                  user.role === "ADMIN"
                    ? "Recruits will appear here once accounts are created."
                    : "Recruits assigned to you will appear here."
                }
                data-testid="dashboard-recruits-empty"
              />
            ) : (
              <Table
                columns={RECRUIT_COLUMNS}
                rows={recruitsQuery.data.items}
                rowKey={(row) => row.recruitId}
                rowTestId={(row) => `recruit-row-${row.recruitId}`}
                caption="Per-recruit onboarding progress"
                data-testid="dashboard-recruits-table"
              />
            )}
          </section>
        ) : null}

        <ApiStatusCard />
      </div>
    </div>
  );
}
