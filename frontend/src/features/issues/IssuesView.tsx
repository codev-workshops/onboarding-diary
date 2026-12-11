"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useRouter, useSearchParams } from "next/navigation";
import { useCallback, useState } from "react";
import {
  Alert,
  Button,
  Card,
  EmptyState,
  PageHeader,
  Pagination,
  Select,
  Spinner,
  Table,
  type TableColumn,
} from "@/components/ui";
import { errorMessage } from "@/lib/api/errors";
import { useAuth } from "@/features/auth/useAuth";
import { issuesApi, type Issue, type IssuePayload, type IssuePriority, type IssueStatus } from "./api";
import { formatTimestamp, PRIORITY_OPTIONS, PriorityBadge, STATUS_OPTIONS, StatusBadge } from "./IssueBadges";
import { IssueDetailView } from "./IssueDetailView";
import { IssueFormModal } from "./IssueFormModal";

const PAGE_SIZE = 10;
const VALID_STATUSES = new Set<string>(["OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED"]);
const VALID_PRIORITIES = new Set<string>(["LOW", "MEDIUM", "HIGH"]);

function parseStatus(value: string | null): IssueStatus | "" {
  return value && VALID_STATUSES.has(value) ? (value as IssueStatus) : "";
}

function parsePriority(value: string | null): IssuePriority | "" {
  return value && VALID_PRIORITIES.has(value) ? (value as IssuePriority) : "";
}

function parsePage(value: string | null): number {
  const num = Number(value);
  return Number.isInteger(num) && num >= 0 ? num : 0;
}

export function IssuesView() {
  const { user } = useAuth();
  const router = useRouter();
  const searchParams = useSearchParams();
  const queryClient = useQueryClient();

  const [status, setStatus] = useState<IssueStatus | "">(() => parseStatus(searchParams.get("status")));
  const [priority, setPriority] = useState<IssuePriority | "">(() => parsePriority(searchParams.get("priority")));
  const [page, setPage] = useState<number>(() => parsePage(searchParams.get("page")));
  const [selectedIssueId, setSelectedIssueId] = useState<number | null>(null);
  const [raiseOpen, setRaiseOpen] = useState(false);
  const [banner, setBanner] = useState<{ tone: "success" | "danger"; text: string } | null>(null);

  const syncUrl = useCallback(
    (nextStatus: IssueStatus | "", nextPriority: IssuePriority | "", nextPage: number) => {
      const params = new URLSearchParams();
      if (nextStatus) params.set("status", nextStatus);
      if (nextPriority) params.set("priority", nextPriority);
      if (nextPage > 0) params.set("page", String(nextPage));
      const query = params.toString();
      router.replace(query ? `/issues?${query}` : "/issues");
    },
    [router],
  );

  const handleStatusChange = (value: string) => {
    const next = parseStatus(value);
    setStatus(next);
    setPage(0);
    syncUrl(next, priority, 0);
  };

  const handlePriorityChange = (value: string) => {
    const next = parsePriority(value);
    setPriority(next);
    setPage(0);
    syncUrl(status, next, 0);
  };

  const handlePageChange = (nextPage: number) => {
    setPage(nextPage);
    syncUrl(status, priority, nextPage);
  };

  const clearFilters = () => {
    setStatus("");
    setPriority("");
    setPage(0);
    syncUrl("", "", 0);
  };

  const issuesQuery = useQuery({
    queryKey: ["issues", { status, priority, page, size: PAGE_SIZE }],
    queryFn: () =>
      issuesApi.list({
        ...(status ? { status } : {}),
        ...(priority ? { priority } : {}),
        page,
        size: PAGE_SIZE,
      }),
    enabled: Boolean(user),
  });

  const createMutation = useMutation({
    mutationFn: (payload: IssuePayload) => issuesApi.create(payload),
    onSuccess: async () => {
      setPage(0);
      syncUrl(status, priority, 0);
      setBanner({ tone: "success", text: "Issue raised." });
      await queryClient.invalidateQueries({ queryKey: ["issues"] });
    },
  });

  if (!user) return null;

  if (selectedIssueId !== null) {
    return (
      <div data-testid="issues-page">
        <IssueDetailView
          issueId={selectedIssueId}
          onBack={() => setSelectedIssueId(null)}
          onDeleted={() => {
            if ((issuesQuery.data?.items.length ?? 0) <= 1 && page > 0) {
              handlePageChange(page - 1);
            }
            setBanner({ tone: "success", text: "Issue deleted." });
          }}
        />
      </div>
    );
  }

  const hasFilters = Boolean(status || priority);
  const items = issuesQuery.data?.items ?? [];
  const totalElements = issuesQuery.data?.totalElements ?? 0;

  const columns: TableColumn<Issue>[] = [
    {
      key: "title",
      header: "Issue",
      cell: (issue) => (
        <div className="flex flex-col items-start gap-1">
          <Button
            variant="ghost"
            className="text-primary h-auto px-0 py-0 text-left font-semibold hover:bg-transparent hover:underline"
            onClick={() => {
              setBanner(null);
              setSelectedIssueId(issue.id);
            }}
            data-testid={`issue-open-${issue.id}`}
          >
            {issue.title}
          </Button>
          {issue.taskId ? <span className="text-muted text-xs">Task #{issue.taskId}</span> : null}
        </div>
      ),
    },
    {
      key: "priority",
      header: "Priority",
      cell: (issue) => <PriorityBadge priority={issue.priority} data-testid={`issue-priority-${issue.id}`} />,
    },
    {
      key: "status",
      header: "Status",
      cell: (issue) => <StatusBadge status={issue.status} data-testid={`issue-status-${issue.id}`} />,
    },
    {
      key: "reporter",
      header: "Reporter",
      cell: (issue) => issue.reporterName,
    },
    {
      key: "assignee",
      header: "Assignee",
      cell: (issue) => issue.assigneeName ?? "Unassigned",
    },
    {
      key: "createdAt",
      header: "Created",
      cell: (issue) => <span className="text-muted whitespace-nowrap">{formatTimestamp(issue.createdAt)}</span>,
    },
  ];

  return (
    <div className="flex flex-col gap-6" data-testid="issues-page">
      <PageHeader
        title="Issues"
        description="Blockers and questions raised during onboarding."
        actions={
          user.role === "RECRUIT" ? (
            <Button
              onClick={() => {
                setBanner(null);
                setRaiseOpen(true);
              }}
              data-testid="raise-issue-button"
            >
              Raise issue
            </Button>
          ) : null
        }
      />

      {banner ? (
        <Alert tone={banner.tone} data-testid="issues-banner">
          {banner.text}
        </Alert>
      ) : null}

      <Card data-testid="issues-filters">
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-[1fr_1fr_auto] lg:items-end">
          <Select
            label="Status"
            placeholder="All statuses"
            options={STATUS_OPTIONS}
            value={status}
            onChange={(event) => handleStatusChange(event.target.value)}
            data-testid="issues-filter-status"
          />
          <Select
            label="Priority"
            placeholder="All priorities"
            options={PRIORITY_OPTIONS}
            value={priority}
            onChange={(event) => handlePriorityChange(event.target.value)}
            data-testid="issues-filter-priority"
          />
          {hasFilters ? (
            <Button variant="secondary" onClick={clearFilters} data-testid="issues-filter-clear">
              Clear filters
            </Button>
          ) : null}
        </div>
      </Card>

      {issuesQuery.isPending ? (
        <div className="py-12">
          <Spinner showLabel label="Loading issues…" data-testid="issues-loading" />
        </div>
      ) : issuesQuery.isError ? (
        <Alert tone="danger" title="Could not load issues" data-testid="issues-error">
          <p>{errorMessage(issuesQuery.error)}</p>
          <Button variant="secondary" className="mt-3" onClick={() => issuesQuery.refetch()} data-testid="issues-retry">
            Retry
          </Button>
        </Alert>
      ) : items.length === 0 ? (
        <EmptyState
          title={totalElements > 0 ? "No issues on this page" : hasFilters ? "No matching issues" : "No issues yet"}
          description={
            totalElements > 0
              ? "Earlier pages still have issues. Return to the last available page."
              : hasFilters
                ? "Try adjusting or clearing your status and priority filters."
                : user.role === "RECRUIT"
                  ? "Hit a blocker during onboarding? Raise an issue so your manager can help."
                  : "No issues have been raised in your scope yet."
          }
          action={
            totalElements > 0 ? (
              <Button
                variant="secondary"
                onClick={() => handlePageChange(Math.max(0, Math.ceil(totalElements / PAGE_SIZE) - 1))}
                data-testid="issues-empty-prev-page"
              >
                Go to last page
              </Button>
            ) : hasFilters ? (
              <Button variant="secondary" onClick={clearFilters} data-testid="issues-empty-clear">
                Clear filters
              </Button>
            ) : user.role === "RECRUIT" ? (
              <Button onClick={() => setRaiseOpen(true)} data-testid="issues-empty-raise">
                Raise issue
              </Button>
            ) : null
          }
          data-testid="issues-empty"
        />
      ) : (
        <div>
          <Table
            columns={columns}
            rows={items}
            rowKey={(issue) => issue.id}
            rowTestId={(issue) => `issue-row-${issue.id}`}
            caption="Onboarding issues"
            data-testid="issues-table"
          />
          <Pagination
            page={issuesQuery.data?.page ?? page}
            size={issuesQuery.data?.size ?? PAGE_SIZE}
            totalElements={totalElements}
            onPageChange={handlePageChange}
            data-testid="issues-pagination"
          />
        </div>
      )}

      {user.role === "RECRUIT" ? (
        <IssueFormModal
          open={raiseOpen}
          mode="create"
          onClose={() => setRaiseOpen(false)}
          onSubmitIssue={async (payload) => {
            await createMutation.mutateAsync(payload);
          }}
        />
      ) : null}
    </div>
  );
}
