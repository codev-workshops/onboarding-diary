import { Badge, type BadgeTone, type SelectOption } from "@/components/ui";
import type { UserProfile } from "@/features/auth/AuthContext";
import type { Issue, IssuePriority, IssueStatus } from "./api";

export const ISSUE_STATUS_META: Record<IssueStatus, { label: string; tone: BadgeTone }> = {
  OPEN: { label: "Open", tone: "info" },
  IN_PROGRESS: { label: "In progress", tone: "warning" },
  RESOLVED: { label: "Resolved", tone: "success" },
  CLOSED: { label: "Closed", tone: "neutral" },
};

export const ISSUE_PRIORITY_META: Record<IssuePriority, { label: string; tone: BadgeTone }> = {
  HIGH: { label: "High", tone: "danger" },
  MEDIUM: { label: "Medium", tone: "warning" },
  LOW: { label: "Low", tone: "neutral" },
};

export const STATUS_OPTIONS: SelectOption[] = [
  { value: "OPEN", label: ISSUE_STATUS_META.OPEN.label },
  { value: "IN_PROGRESS", label: ISSUE_STATUS_META.IN_PROGRESS.label },
  { value: "RESOLVED", label: ISSUE_STATUS_META.RESOLVED.label },
  { value: "CLOSED", label: ISSUE_STATUS_META.CLOSED.label },
];

export const PRIORITY_OPTIONS: SelectOption[] = [
  { value: "HIGH", label: ISSUE_PRIORITY_META.HIGH.label },
  { value: "MEDIUM", label: ISSUE_PRIORITY_META.MEDIUM.label },
  { value: "LOW", label: ISSUE_PRIORITY_META.LOW.label },
];

export function StatusBadge({ status, "data-testid": testId }: { status: IssueStatus; "data-testid"?: string }) {
  const meta = ISSUE_STATUS_META[status];
  return (
    <Badge tone={meta.tone} data-testid={testId}>
      {meta.label}
    </Badge>
  );
}

export function PriorityBadge({
  priority,
  "data-testid": testId,
}: {
  priority: IssuePriority;
  "data-testid"?: string;
}) {
  const meta = ISSUE_PRIORITY_META[priority];
  return (
    <Badge tone={meta.tone} data-testid={testId}>
      {meta.label}
    </Badge>
  );
}

export type StatusTransitionAction = {
  key: "start" | "resolve" | "close" | "reopen";
  label: string;
  nextStatus: IssueStatus;
  variant: "primary" | "secondary";
};

/** Returns allowed G6 status transitions for the given user and issue. */
export function getStatusTransitions(user: UserProfile, issue: Issue): StatusTransitionAction[] {
  if (user.role === "MANAGER" || user.role === "ADMIN") {
    switch (issue.status) {
      case "OPEN":
        return [
          { key: "start", label: "Start", nextStatus: "IN_PROGRESS", variant: "primary" },
          { key: "resolve", label: "Resolve", nextStatus: "RESOLVED", variant: "secondary" },
          { key: "close", label: "Close", nextStatus: "CLOSED", variant: "secondary" },
        ];
      case "IN_PROGRESS":
        return [
          { key: "resolve", label: "Resolve", nextStatus: "RESOLVED", variant: "primary" },
          { key: "close", label: "Close", nextStatus: "CLOSED", variant: "secondary" },
          { key: "reopen", label: "Reopen", nextStatus: "OPEN", variant: "secondary" },
        ];
      case "RESOLVED":
        return [
          { key: "close", label: "Close", nextStatus: "CLOSED", variant: "primary" },
          { key: "reopen", label: "Reopen", nextStatus: "OPEN", variant: "secondary" },
        ];
      case "CLOSED":
        return [{ key: "reopen", label: "Reopen", nextStatus: "OPEN", variant: "secondary" }];
    }
  }

  if (user.role === "RECRUIT" && issue.reporterId === user.id && issue.status === "RESOLVED") {
    return [
      { key: "close", label: "Close", nextStatus: "CLOSED", variant: "primary" },
      { key: "reopen", label: "Reopen", nextStatus: "OPEN", variant: "secondary" },
    ];
  }

  return [];
}

export function canEditIssue(user: UserProfile, issue: Issue) {
  if (user.role === "ADMIN") return true;
  return user.role === "RECRUIT" && issue.reporterId === user.id && issue.status === "OPEN";
}

export function formatTimestamp(iso: string) {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return date.toLocaleString("en-GB", {
    year: "numeric",
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
    timeZone: "UTC",
  });
}
