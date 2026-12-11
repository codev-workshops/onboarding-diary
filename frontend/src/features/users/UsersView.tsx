"use client";

import { useQuery, useQueryClient } from "@tanstack/react-query";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { useMemo, useState } from "react";
import {
  Alert,
  Badge,
  Button,
  Card,
  EmptyState,
  Input,
  PageHeader,
  Pagination,
  Select,
  Spinner,
  Table,
  type BadgeTone,
  type TableColumn,
} from "@/components/ui";
import { useAuth } from "@/features/auth/AuthContext";
import { errorMessage } from "@/lib/api/errors";
import { listUsers, type Role, type UserProfile } from "./api";
import {
  AssignManagerModal,
  ConfirmPasswordResetModal,
  ConfirmStatusModal,
  CreateUserModal,
  EditUserModal,
} from "./UserModals";

const PAGE_SIZE = 10;

const ROLE_LABELS: Record<Role, string> = {
  ADMIN: "Admin",
  MANAGER: "Manager",
  RECRUIT: "Recruit",
};

const ROLE_TONES: Record<Role, BadgeTone> = {
  ADMIN: "info",
  MANAGER: "warning",
  RECRUIT: "neutral",
};

const ROLE_FILTER_OPTIONS = [
  { value: "ADMIN", label: "Admin" },
  { value: "MANAGER", label: "Manager" },
  { value: "RECRUIT", label: "Recruit" },
];

const STATUS_FILTER_OPTIONS = [
  { value: "true", label: "Active" },
  { value: "false", label: "Inactive" },
];

type ActiveFilter = "" | "true" | "false";
type RoleFilter = "" | Role;
type Feedback = { tone: "success" | "info"; text: string } | null;

function parseRole(value: string | null): RoleFilter {
  return value === "ADMIN" || value === "MANAGER" || value === "RECRUIT" ? value : "";
}

function parseActive(value: string | null): ActiveFilter {
  return value === "true" || value === "false" ? value : "";
}

function parsePage(value: string | null): number {
  const parsed = Number.parseInt(value ?? "0", 10);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : 0;
}

export function UsersView() {
  const { user: currentUser } = useAuth();
  const isAdmin = currentUser?.role === "ADMIN";
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const queryClient = useQueryClient();

  const [search, setSearch] = useState(() => searchParams.get("q") ?? "");
  const [roleFilter, setRoleFilter] = useState<RoleFilter>(() => parseRole(searchParams.get("role")));
  const [activeFilter, setActiveFilter] = useState<ActiveFilter>(() => parseActive(searchParams.get("active")));
  const [page, setPage] = useState<number>(() => parsePage(searchParams.get("page")));

  const [feedback, setFeedback] = useState<Feedback>(null);
  const [createOpen, setCreateOpen] = useState(false);
  const [editingUser, setEditingUser] = useState<UserProfile | null>(null);
  const [assigningUser, setAssigningUser] = useState<UserProfile | null>(null);
  const [statusUser, setStatusUser] = useState<UserProfile | null>(null);
  const [resetUser, setResetUser] = useState<UserProfile | null>(null);

  const syncUrl = (next: { q: string; role: RoleFilter; active: ActiveFilter; page: number }) => {
    const params = new URLSearchParams();
    if (next.q.trim()) params.set("q", next.q.trim());
    if (isAdmin && next.role) params.set("role", next.role);
    if (next.active) params.set("active", next.active);
    if (next.page > 0) params.set("page", String(next.page));
    const queryString = params.toString();
    router.replace(queryString ? `${pathname}?${queryString}` : pathname, { scroll: false });
  };

  const updateSearch = (value: string) => {
    setSearch(value);
    setPage(0);
    syncUrl({ q: value, role: roleFilter, active: activeFilter, page: 0 });
  };

  const updateRole = (value: RoleFilter) => {
    setRoleFilter(value);
    setPage(0);
    syncUrl({ q: search, role: value, active: activeFilter, page: 0 });
  };

  const updateActive = (value: ActiveFilter) => {
    setActiveFilter(value);
    setPage(0);
    syncUrl({ q: search, role: roleFilter, active: value, page: 0 });
  };

  const updatePage = (nextPage: number) => {
    setPage(nextPage);
    syncUrl({ q: search, role: roleFilter, active: activeFilter, page: nextPage });
  };

  const clearFilters = () => {
    setSearch("");
    setRoleFilter("");
    setActiveFilter("");
    setPage(0);
    syncUrl({ q: "", role: "", active: "", page: 0 });
  };

  const hasFilters = Boolean(search.trim() || (isAdmin && roleFilter) || activeFilter);

  const usersQuery = useQuery({
    queryKey: [
      "users",
      {
        q: search.trim() || undefined,
        role: isAdmin && roleFilter ? roleFilter : undefined,
        active: activeFilter === "" ? undefined : activeFilter === "true",
        page,
        size: PAGE_SIZE,
      },
    ],
    queryFn: () =>
      listUsers({
        q: search.trim() || undefined,
        role: isAdmin && roleFilter ? roleFilter : undefined,
        active: activeFilter === "" ? undefined : activeFilter === "true",
        page,
        size: PAGE_SIZE,
      }),
    enabled: Boolean(currentUser),
  });

  const managersQuery = useQuery({
    queryKey: ["users", "active-managers"],
    queryFn: () => listUsers({ role: "MANAGER", active: true, size: 100 }),
    enabled: isAdmin,
  });

  const managers = managersQuery.data?.items ?? [];

  const refreshUsers = () => {
    void queryClient.invalidateQueries({ queryKey: ["users"] });
  };

  const columns = useMemo<TableColumn<UserProfile>[]>(() => {
    const base: TableColumn<UserProfile>[] = [
      {
        key: "name",
        header: "Name",
        cell: (row) => (
          <div>
            <div className="font-medium" data-testid={`users-name-${row.id}`}>
              {row.fullName}
            </div>
            <div className="text-muted text-xs" data-testid={`users-email-${row.id}`}>
              {row.email}
            </div>
          </div>
        ),
      },
      {
        key: "role",
        header: "Role",
        cell: (row) => (
          <Badge tone={ROLE_TONES[row.role]} data-testid={`users-role-badge-${row.id}`}>
            {ROLE_LABELS[row.role]}
          </Badge>
        ),
      },
      {
        key: "manager",
        header: "Manager",
        cell: (row) => (
          <span data-testid={`users-manager-${row.id}`}>
            {row.role === "RECRUIT" ? (row.managerName ?? "Unassigned") : "—"}
          </span>
        ),
      },
      {
        key: "startDate",
        header: "Start date",
        cell: (row) => <span data-testid={`users-start-date-${row.id}`}>{row.startDate ?? "—"}</span>,
      },
      {
        key: "status",
        header: "Status",
        cell: (row) => (
          <Badge tone={row.active ? "success" : "danger"} data-testid={`users-status-badge-${row.id}`}>
            {row.active ? "Active" : "Inactive"}
          </Badge>
        ),
      },
    ];

    if (isAdmin) {
      base.push({
        key: "actions",
        header: "Actions",
        cell: (row) => {
          const isSelf = currentUser?.id === row.id;
          return (
            <div className="flex flex-wrap gap-2">
              <Button
                variant="secondary"
                className="px-2.5 py-1 text-xs"
                onClick={() => setEditingUser(row)}
                data-testid={`users-edit-${row.id}`}
              >
                Edit
              </Button>
              {row.role === "RECRUIT" ? (
                <Button
                  variant="secondary"
                  className="px-2.5 py-1 text-xs"
                  onClick={() => setAssigningUser(row)}
                  data-testid={`users-assign-manager-${row.id}`}
                >
                  Manager
                </Button>
              ) : null}
              <Button
                variant="secondary"
                className="px-2.5 py-1 text-xs"
                disabled={isSelf && row.active}
                onClick={() => setStatusUser(row)}
                data-testid={`users-toggle-status-${row.id}`}
              >
                {row.active ? "Deactivate" : "Reactivate"}
              </Button>
              <Button
                variant="ghost"
                className="px-2.5 py-1 text-xs"
                onClick={() => setResetUser(row)}
                data-testid={`users-reset-password-${row.id}`}
              >
                Reset password
              </Button>
            </div>
          );
        },
      });
    }

    return base;
  }, [currentUser?.id, isAdmin]);

  if (!currentUser) return null;

  const pageData = usersQuery.data;
  const rows = pageData?.items ?? [];
  const isEmptyBeyondLastPage = Boolean(pageData && rows.length === 0 && page > 0 && pageData.totalElements > 0);
  const lastValidPage = pageData ? Math.max(0, Math.ceil(pageData.totalElements / Math.max(pageData.size, 1)) - 1) : 0;

  return (
    <div data-testid="users-page">
      <PageHeader
        title={isAdmin ? "Users" : "My recruits"}
        description={
          isAdmin ? "Manage user accounts, roles, and recruit manager assignments." : "Recruits assigned to you."
        }
        actions={
          isAdmin ? (
            <Button onClick={() => setCreateOpen(true)} data-testid="users-create-button">
              Create user
            </Button>
          ) : undefined
        }
      />

      {feedback ? (
        <Alert tone={feedback.tone} className="mb-6" data-testid="users-feedback">
          {feedback.text}
        </Alert>
      ) : null}

      <Card className="mb-6" data-testid="users-filters">
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          <Input
            label="Search"
            type="search"
            placeholder="Name or email"
            value={search}
            onChange={(event) => updateSearch(event.target.value)}
            data-testid="users-filter-search"
          />
          {isAdmin ? (
            <Select
              label="Role"
              placeholder="All roles"
              options={ROLE_FILTER_OPTIONS}
              value={roleFilter}
              onChange={(event) => updateRole(event.target.value as RoleFilter)}
              data-testid="users-filter-role"
            />
          ) : null}
          <Select
            label="Status"
            placeholder="All statuses"
            options={STATUS_FILTER_OPTIONS}
            value={activeFilter}
            onChange={(event) => updateActive(event.target.value as ActiveFilter)}
            data-testid="users-filter-status"
          />
          {hasFilters ? (
            <div className="flex items-end">
              <Button variant="secondary" onClick={clearFilters} data-testid="users-filter-clear">
                Clear filters
              </Button>
            </div>
          ) : null}
        </div>
      </Card>

      {usersQuery.isPending ? (
        <div className="flex justify-center py-12">
          <Spinner showLabel label="Loading users…" data-testid="users-loading" />
        </div>
      ) : usersQuery.isError ? (
        <Alert tone="danger" title="Could not load users" data-testid="users-error">
          <p>{errorMessage(usersQuery.error)}</p>
          <div className="mt-3">
            <Button variant="secondary" onClick={() => void usersQuery.refetch()} data-testid="users-retry">
              Retry
            </Button>
          </div>
        </Alert>
      ) : rows.length === 0 ? (
        <>
          <EmptyState
            title={
              isEmptyBeyondLastPage
                ? "No users on this page"
                : hasFilters
                  ? "No matching users"
                  : isAdmin
                    ? "No users yet"
                    : "No recruits assigned"
            }
            description={
              isEmptyBeyondLastPage
                ? "The remaining users are on an earlier page."
                : hasFilters
                  ? "Try adjusting or clearing your search and filters."
                  : isAdmin
                    ? "Create the first account to get started."
                    : "Recruits assigned to you by an admin will appear here."
            }
            action={
              isEmptyBeyondLastPage ? (
                <Button
                  variant="secondary"
                  onClick={() => updatePage(lastValidPage)}
                  data-testid="users-empty-prev-page"
                >
                  Go to previous page
                </Button>
              ) : hasFilters ? (
                <Button variant="secondary" onClick={clearFilters} data-testid="users-empty-clear">
                  Clear filters
                </Button>
              ) : isAdmin ? (
                <Button onClick={() => setCreateOpen(true)} data-testid="users-empty-create">
                  Create user
                </Button>
              ) : undefined
            }
            data-testid="users-empty"
          />
          {isEmptyBeyondLastPage && pageData ? (
            <Pagination
              page={pageData.page}
              size={pageData.size}
              totalElements={pageData.totalElements}
              onPageChange={updatePage}
              data-testid="users-pagination"
            />
          ) : null}
        </>
      ) : (
        <>
          <Table
            columns={columns}
            rows={rows}
            rowKey={(row) => row.id}
            rowTestId={(row) => `users-row-${row.id}`}
            caption={isAdmin ? "Users list" : "Assigned recruits"}
            data-testid="users-table"
          />
          {pageData ? (
            <Pagination
              page={pageData.page}
              size={pageData.size}
              totalElements={pageData.totalElements}
              onPageChange={updatePage}
              data-testid="users-pagination"
            />
          ) : null}
        </>
      )}

      {isAdmin ? (
        <>
          <CreateUserModal
            open={createOpen}
            onClose={() => setCreateOpen(false)}
            managers={managers}
            onCreated={(created) => {
              setCreateOpen(false);
              setFeedback({ tone: "success", text: `Created user ${created.fullName} (${created.email}).` });
              refreshUsers();
            }}
          />
          <EditUserModal
            user={editingUser}
            onClose={() => setEditingUser(null)}
            onUpdated={(updated) => {
              setEditingUser(null);
              setFeedback({ tone: "success", text: `Updated ${updated.fullName}.` });
              refreshUsers();
            }}
          />
          <AssignManagerModal
            user={assigningUser}
            managers={managers}
            onClose={() => setAssigningUser(null)}
            onAssigned={(updated) => {
              setAssigningUser(null);
              setFeedback({
                tone: "success",
                text: updated.managerName
                  ? `Assigned ${updated.managerName} as manager for ${updated.fullName}.`
                  : `Unassigned manager for ${updated.fullName}.`,
              });
              refreshUsers();
            }}
          />
          <ConfirmStatusModal
            user={statusUser}
            onClose={() => setStatusUser(null)}
            onUpdated={(updated) => {
              setStatusUser(null);
              setFeedback({
                tone: "success",
                text: updated.active ? `Reactivated ${updated.fullName}.` : `Deactivated ${updated.fullName}.`,
              });
              refreshUsers();
            }}
          />
          <ConfirmPasswordResetModal
            user={resetUser}
            onClose={() => setResetUser(null)}
            onReset={(target) => {
              setResetUser(null);
              setFeedback({ tone: "success", text: `Password reset triggered for ${target.email}.` });
            }}
          />
        </>
      ) : null}
    </div>
  );
}
