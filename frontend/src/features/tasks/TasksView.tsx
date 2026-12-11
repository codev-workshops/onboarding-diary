"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useCallback, useEffect, useState } from "react";
import {
  Alert,
  Badge,
  Button,
  Card,
  EmptyState,
  PageHeader,
  Pagination,
  Select,
  Spinner,
  Table,
  type BadgeTone,
  type TableColumn,
} from "@/components/ui";
import { useAuth, type UserProfile } from "@/features/auth/AuthContext";
import { errorMessage } from "@/lib/api/errors";
import {
  TASK_CATEGORIES,
  TASK_CATEGORY_LABELS,
  TASK_STATUSES,
  TASK_STATUS_ACTIONS,
  TASK_STATUS_LABELS,
  isTaskOverdue,
  listRecruits,
  listTasks,
  updateTaskStatus,
  type TaskCategory,
  type TaskResponse,
  type TaskStatus,
} from "./api";
import { DeleteTaskModal } from "./DeleteTaskModal";
import { TaskFormModal } from "./TaskFormModal";

const PAGE_SIZE = 10;

const STATUS_TONES: Record<TaskStatus, BadgeTone> = {
  TODO: "neutral",
  IN_PROGRESS: "info",
  BLOCKED: "warning",
  DONE: "success",
};

const STATUS_OPTIONS = TASK_STATUSES.map((status) => ({
  value: status,
  label: TASK_STATUS_LABELS[status],
}));

const CATEGORY_OPTIONS = TASK_CATEGORIES.map((category) => ({
  value: category,
  label: TASK_CATEGORY_LABELS[category],
}));

type Filters = {
  status: TaskStatus | "";
  category: TaskCategory | "";
  overdue: boolean;
  recruitId: string;
  page: number;
};

type Feedback = { tone: "success" | "danger"; text: string } | null;

function parseFilters(params: URLSearchParams): Filters {
  const statusParam = params.get("status") ?? "";
  const categoryParam = params.get("category") ?? "";
  const recruitIdParam = params.get("recruitId") ?? "";
  const pageParam = Number(params.get("page") ?? "0");

  return {
    status: TASK_STATUSES.includes(statusParam as TaskStatus) ? (statusParam as TaskStatus) : "",
    category: TASK_CATEGORIES.includes(categoryParam as TaskCategory) ? (categoryParam as TaskCategory) : "",
    overdue: params.get("overdue") === "true",
    recruitId: /^\d+$/.test(recruitIdParam) ? recruitIdParam : "",
    page: Number.isInteger(pageParam) && pageParam > 0 ? pageParam : 0,
  };
}

function buildSearchString(filters: Filters): string {
  const next = new URLSearchParams();
  if (filters.status) next.set("status", filters.status);
  if (filters.category) next.set("category", filters.category);
  if (filters.overdue) next.set("overdue", "true");
  if (filters.recruitId) next.set("recruitId", filters.recruitId);
  if (filters.page > 0) next.set("page", String(filters.page));
  return next.toString();
}

function canManageTask(user: UserProfile, task: TaskResponse) {
  if (user.role === "ADMIN" || user.role === "MANAGER") return true;
  return task.createdBy === user.id;
}

const ROLE_DESCRIPTIONS: Record<UserProfile["role"], string> = {
  RECRUIT: "Track and update your onboarding tasks.",
  MANAGER: "Follow and manage onboarding tasks for your recruits.",
  ADMIN: "View and manage onboarding tasks across the organisation.",
};

export function TasksView() {
  const { user } = useAuth();
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const queryClient = useQueryClient();

  const [filters, setFilters] = useState<Filters>(() => parseFilters(searchParams));
  const [feedback, setFeedback] = useState<Feedback>(null);
  const [formOpen, setFormOpen] = useState(false);
  const [editingTask, setEditingTask] = useState<TaskResponse | null>(null);
  const [deletingTask, setDeletingTask] = useState<TaskResponse | null>(null);
  const [pendingStatusTaskId, setPendingStatusTaskId] = useState<number | null>(null);

  const highlightParam = Number(searchParams.get("highlight") ?? "");
  const highlightId = Number.isInteger(highlightParam) && highlightParam > 0 ? highlightParam : null;

  const isManagerOrAdmin = user?.role === "MANAGER" || user?.role === "ADMIN";

  const updateFilters = (patch: Partial<Filters>) => {
    setFilters((current) => {
      const next: Filters = {
        ...current,
        ...patch,
        page: patch.page !== undefined ? patch.page : 0,
      };
      const qs = buildSearchString(next);
      router.replace(qs ? `${pathname}?${qs}` : pathname, { scroll: false });
      return next;
    });
  };

  const clearFilters = () => {
    updateFilters({ status: "", category: "", overdue: false, recruitId: "", page: 0 });
  };

  const hasActiveFilters = Boolean(filters.status || filters.category || filters.overdue || filters.recruitId);

  const queryParams = {
    page: filters.page,
    size: PAGE_SIZE,
    sort: "dueDate,asc",
    ...(filters.status ? { status: filters.status } : {}),
    ...(filters.category ? { category: filters.category } : {}),
    ...(filters.overdue ? { overdue: true } : {}),
    ...(isManagerOrAdmin && filters.recruitId ? { recruitId: Number(filters.recruitId) } : {}),
  };

  const tasksQuery = useQuery({
    queryKey: ["tasks", queryParams],
    queryFn: () => listTasks(queryParams),
    enabled: Boolean(user),
  });

  useEffect(() => {
    if (!highlightId || !tasksQuery.data?.items.some((task) => task.id === highlightId)) return;
    const row = document.querySelector(`[data-testid="task-row-${highlightId}"]`);
    if (row && typeof row.scrollIntoView === "function") {
      row.scrollIntoView({ behavior: "smooth", block: "center" });
    }
  }, [highlightId, tasksQuery.data]);

  const recruitsQuery = useQuery({
    queryKey: ["users", "recruits"],
    queryFn: () => listRecruits(),
    enabled: Boolean(user && isManagerOrAdmin),
  });

  const statusMutation = useMutation({
    mutationFn: ({ id, status }: { id: number; status: TaskStatus }) => updateTaskStatus(id, { status }),
    onMutate: ({ id }) => {
      setFeedback(null);
      setPendingStatusTaskId(id);
    },
    onSuccess: async (updated) => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ["tasks"] }),
        queryClient.invalidateQueries({ queryKey: ["dashboard"] }),
      ]);
      setFeedback({
        tone: "success",
        text: `Moved "${updated.title}" to ${TASK_STATUS_LABELS[updated.status]}.`,
      });
    },
    onError: (error) => {
      setFeedback({ tone: "danger", text: errorMessage(error) });
    },
    onSettled: () => {
      setPendingStatusTaskId(null);
    },
  });

  const closeFormModal = useCallback(() => {
    setFormOpen(false);
    setEditingTask(null);
  }, []);

  const closeDeleteModal = useCallback(() => {
    setDeletingTask(null);
  }, []);

  if (!user) return null;

  const recruits = recruitsQuery.data?.items ?? [];
  const recruitOptions = recruits.map((recruit) => ({
    value: String(recruit.id),
    label: recruit.fullName,
  }));

  const openCreateModal = () => {
    setEditingTask(null);
    setFormOpen(true);
  };

  const openEditModal = (task: TaskResponse) => {
    setEditingTask(task);
    setFormOpen(true);
  };

  const columns: TableColumn<TaskResponse>[] = [
    {
      key: "title",
      header: "Task",
      cell: (task) => (
        <div
          className={`min-w-44 ${
            task.id === highlightId ? "bg-primary-soft/60 ring-primary/40 rounded-control px-2 py-1 ring-1" : ""
          }`}
          data-highlighted={task.id === highlightId ? "true" : undefined}
        >
          <p className="text-foreground font-medium" data-testid={`task-title-${task.id}`}>
            {task.title}
          </p>
          {task.description ? (
            <p className="text-muted mt-0.5 line-clamp-2 text-xs" data-testid={`task-description-${task.id}`}>
              {task.description}
            </p>
          ) : null}
        </div>
      ),
    },
    ...(isManagerOrAdmin
      ? [
          {
            key: "recruit",
            header: "Recruit",
            cell: (task: TaskResponse) => (
              <span data-testid={`task-recruit-${task.id}`}>{task.recruitName ?? `Recruit #${task.recruitId}`}</span>
            ),
          },
        ]
      : []),
    {
      key: "category",
      header: "Category",
      cell: (task) => (
        <Badge tone="neutral" data-testid={`task-category-${task.id}`}>
          {TASK_CATEGORY_LABELS[task.category]}
        </Badge>
      ),
    },
    {
      key: "status",
      header: "Status",
      cell: (task) => (
        <Badge tone={STATUS_TONES[task.status]} data-testid={`task-status-${task.id}`}>
          {TASK_STATUS_LABELS[task.status]}
        </Badge>
      ),
    },
    {
      key: "dueDate",
      header: "Due date",
      cell: (task) => {
        const overdue = isTaskOverdue(task);
        return (
          <div className="flex flex-wrap items-center gap-2 whitespace-nowrap">
            <span data-testid={`task-due-date-${task.id}`}>{task.dueDate ?? "—"}</span>
            {overdue ? (
              <Badge tone="danger" data-testid={`task-overdue-${task.id}`}>
                Overdue
              </Badge>
            ) : null}
          </div>
        );
      },
    },
    {
      key: "actions",
      header: "Actions",
      cell: (task) => {
        const editable = canManageTask(user, task);
        const busy = pendingStatusTaskId === task.id;
        return (
          <div className="flex flex-wrap items-center gap-2">
            {TASK_STATUS_ACTIONS[task.status].map((action) => (
              <Button
                key={action.targetStatus}
                variant={action.variant}
                className="px-2.5 py-1 text-xs"
                loading={busy}
                disabled={busy}
                onClick={() => statusMutation.mutate({ id: task.id, status: action.targetStatus })}
                data-testid={`task-action-${action.testIdSuffix}-${task.id}`}
              >
                {action.label}
              </Button>
            ))}
            {editable ? (
              <>
                <Button
                  variant="ghost"
                  className="px-2.5 py-1 text-xs"
                  onClick={() => openEditModal(task)}
                  data-testid={`task-edit-${task.id}`}
                >
                  Edit
                </Button>
                <Button
                  variant="ghost"
                  className="text-danger hover:bg-danger-soft hover:text-danger px-2.5 py-1 text-xs"
                  onClick={() => setDeletingTask(task)}
                  data-testid={`task-delete-${task.id}`}
                >
                  Delete
                </Button>
              </>
            ) : null}
          </div>
        );
      },
    },
  ];

  return (
    <div data-testid="tasks-page">
      <PageHeader
        title="Tasks"
        description={ROLE_DESCRIPTIONS[user.role]}
        actions={
          <Button onClick={openCreateModal} data-testid="tasks-create-button">
            New task
          </Button>
        }
      />

      {feedback ? (
        <Alert tone={feedback.tone} className="mb-6" data-testid="tasks-feedback">
          {feedback.text}
        </Alert>
      ) : null}

      <Card className="mb-6" data-testid="tasks-filters">
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          <Select
            label="Status"
            placeholder="All statuses"
            options={STATUS_OPTIONS}
            value={filters.status}
            onChange={(event) => updateFilters({ status: event.target.value as TaskStatus | "" })}
            data-testid="tasks-filter-status"
          />

          <Select
            label="Category"
            placeholder="All categories"
            options={CATEGORY_OPTIONS}
            value={filters.category}
            onChange={(event) => updateFilters({ category: event.target.value as TaskCategory | "" })}
            data-testid="tasks-filter-category"
          />

          {isManagerOrAdmin ? (
            <Select
              label="Recruit"
              placeholder="All recruits"
              options={recruitOptions}
              value={filters.recruitId}
              onChange={(event) => updateFilters({ recruitId: event.target.value })}
              data-testid="tasks-filter-recruit"
            />
          ) : null}

          <div className="flex flex-col justify-end gap-2">
            <label className="text-foreground inline-flex cursor-pointer items-center gap-2 py-2 text-sm font-medium">
              <input
                type="checkbox"
                checked={filters.overdue}
                onChange={(event) => updateFilters({ overdue: event.target.checked })}
                className="border-border accent-primary focus-visible:outline-primary size-4 rounded focus-visible:outline-2 focus-visible:outline-offset-2"
                data-testid="tasks-filter-overdue"
              />
              Overdue only
            </label>
          </div>
        </div>

        {hasActiveFilters ? (
          <div className="mt-4 flex justify-end">
            <Button variant="ghost" onClick={clearFilters} data-testid="tasks-filter-clear">
              Clear filters
            </Button>
          </div>
        ) : null}
      </Card>

      {tasksQuery.isPending ? (
        <div className="flex justify-center py-12">
          <Spinner label="Loading tasks…" showLabel data-testid="tasks-loading" />
        </div>
      ) : tasksQuery.isError ? (
        <Alert tone="danger" title="Could not load tasks" data-testid="tasks-error">
          <p>{errorMessage(tasksQuery.error)}</p>
          <div className="mt-3">
            <Button variant="secondary" onClick={() => tasksQuery.refetch()} data-testid="tasks-retry">
              Retry
            </Button>
          </div>
        </Alert>
      ) : tasksQuery.data.items.length === 0 ? (
        <EmptyState
          title={
            filters.page > 0 && tasksQuery.data.totalElements > 0
              ? "No tasks on this page"
              : hasActiveFilters
                ? "No matching tasks"
                : "No tasks yet"
          }
          description={
            filters.page > 0 && tasksQuery.data.totalElements > 0
              ? "Return to the previous page to see remaining tasks."
              : hasActiveFilters
                ? "Try adjusting or clearing your filters to see more tasks."
                : "Create your first onboarding task to start tracking progress."
          }
          action={
            filters.page > 0 && tasksQuery.data.totalElements > 0 ? (
              <Button
                variant="secondary"
                onClick={() => updateFilters({ page: filters.page - 1 })}
                data-testid="tasks-empty-prev-page"
              >
                Previous page
              </Button>
            ) : hasActiveFilters ? (
              <Button variant="secondary" onClick={clearFilters} data-testid="tasks-empty-clear">
                Clear filters
              </Button>
            ) : (
              <Button onClick={openCreateModal} data-testid="tasks-empty-create">
                New task
              </Button>
            )
          }
          data-testid="tasks-empty"
        />
      ) : (
        <>
          <Table
            columns={columns}
            rows={tasksQuery.data.items}
            rowKey={(task) => task.id}
            rowTestId={(task) => `task-row-${task.id}`}
            caption="Onboarding tasks"
            data-testid="tasks-table"
          />
          <Pagination
            page={tasksQuery.data.page}
            size={tasksQuery.data.size}
            totalElements={tasksQuery.data.totalElements}
            onPageChange={(nextPage) => updateFilters({ page: nextPage })}
            data-testid="tasks-pagination"
          />
        </>
      )}

      <TaskFormModal
        open={formOpen}
        task={editingTask}
        isManagerOrAdmin={isManagerOrAdmin}
        recruits={recruits}
        onClose={closeFormModal}
        onSuccess={(message) => setFeedback({ tone: "success", text: message })}
      />

      <DeleteTaskModal
        task={deletingTask}
        onClose={closeDeleteModal}
        onSuccess={(message) => {
          setFeedback({ tone: "success", text: message });
          if (tasksQuery.data?.items.length === 1 && filters.page > 0) {
            updateFilters({ page: filters.page - 1 });
          }
        }}
      />
    </div>
  );
}
