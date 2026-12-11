import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import type { ReactNode } from "react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { AuthProvider } from "@/features/auth/AuthContext";
import { problem } from "@/mocks/handlers/problem";
import { resetTaskMocks } from "@/mocks/handlers/tasks";
import { server } from "@/mocks/server";
import { routerMock, setLocation } from "@/test/navigation";
import { renderWithProviders, signInAs } from "@/test/render";
import type { TaskResponse } from "./api";
import { TasksView } from "./TasksView";

afterEach(() => {
  resetTaskMocks();
});

describe("TasksView", () => {
  it("lists recruit tasks with status/overdue badges and enforces own-created edit/delete controls", async () => {
    setLocation("/tasks");
    signInAs("RECRUIT");
    renderWithProviders(<TasksView />);

    const table = await screen.findByTestId("tasks-table");
    expect(within(table).getByTestId("task-row-1")).toBeInTheDocument();
    expect(within(table).getByTestId("task-row-2")).toBeInTheDocument();
    expect(within(table).getByTestId("task-row-3")).toBeInTheDocument();
    expect(within(table).getByTestId("task-row-4")).toBeInTheDocument();
    // Out-of-scope recruits' tasks are not visible.
    expect(within(table).queryByTestId("task-row-5")).not.toBeInTheDocument();
    expect(within(table).queryByTestId("task-row-6")).not.toBeInTheDocument();

    // Recruit filter is hidden for RECRUIT.
    expect(screen.queryByTestId("tasks-filter-recruit")).not.toBeInTheDocument();

    // Overdue badge shown on overdue TODO task (id 1), not on past-due DONE task (id 4).
    expect(screen.getByTestId("task-overdue-1")).toHaveTextContent("Overdue");
    expect(screen.queryByTestId("task-overdue-4")).not.toBeInTheDocument();

    // Status badges.
    expect(screen.getByTestId("task-status-1")).toHaveTextContent("To do");
    expect(screen.getByTestId("task-status-2")).toHaveTextContent("In progress");
    expect(screen.getByTestId("task-status-3")).toHaveTextContent("Blocked");
    expect(screen.getByTestId("task-status-4")).toHaveTextContent("Done");

    // Own-created tasks (1, 3) have Edit/Delete; manager-created tasks (2, 4) do not.
    expect(screen.getByTestId("task-edit-1")).toBeInTheDocument();
    expect(screen.getByTestId("task-delete-1")).toBeInTheDocument();
    expect(screen.queryByTestId("task-edit-2")).not.toBeInTheDocument();
    expect(screen.queryByTestId("task-delete-2")).not.toBeInTheDocument();
    expect(screen.queryByTestId("task-edit-4")).not.toBeInTheDocument();
    expect(screen.queryByTestId("task-delete-4")).not.toBeInTheDocument();
  });

  it("filters by status, category, and overdue toggle, and syncs filters to the URL", async () => {
    const user = userEvent.setup();
    setLocation("/tasks");
    signInAs("RECRUIT");
    renderWithProviders(<TasksView />);

    await screen.findByTestId("tasks-table");

    await user.selectOptions(screen.getByTestId("tasks-filter-status"), "TODO");
    await waitFor(() => {
      expect(screen.getByTestId("task-row-1")).toBeInTheDocument();
      expect(screen.queryByTestId("task-row-2")).not.toBeInTheDocument();
    });
    expect(routerMock.replace).toHaveBeenCalledWith("/tasks?status=TODO", { scroll: false });

    await user.selectOptions(screen.getByTestId("tasks-filter-category"), "TRAINING");
    expect(await screen.findByTestId("tasks-empty")).toBeInTheDocument();
    expect(routerMock.replace).toHaveBeenLastCalledWith("/tasks?status=TODO&category=TRAINING", { scroll: false });

    await user.click(screen.getByTestId("tasks-empty-clear"));
    await waitFor(() => {
      expect(screen.getByTestId("task-row-2")).toBeInTheDocument();
    });

    await user.click(screen.getByTestId("tasks-filter-overdue"));
    await waitFor(() => {
      expect(screen.getByTestId("task-row-1")).toBeInTheDocument();
      expect(screen.queryByTestId("task-row-2")).not.toBeInTheDocument();
      expect(screen.queryByTestId("task-row-4")).not.toBeInTheDocument();
    });
    expect(routerMock.replace).toHaveBeenLastCalledWith("/tasks?overdue=true", { scroll: false });
  });

  it("reads initial filters from the URL", async () => {
    setLocation("/tasks?status=BLOCKED");
    signInAs("RECRUIT");
    renderWithProviders(<TasksView />);

    const table = await screen.findByTestId("tasks-table");
    expect(within(table).getByTestId("task-row-3")).toBeInTheDocument();
    expect(within(table).queryByTestId("task-row-1")).not.toBeInTheDocument();
    expect(screen.getByTestId("tasks-filter-status")).toHaveValue("BLOCKED");
  });

  it("paginates tasks across multiple pages", async () => {
    const manyTasks: TaskResponse[] = Array.from({ length: 12 }, (_, index) => ({
      id: index + 1,
      recruitId: 3,
      recruitName: "Riley Recruit",
      createdBy: 3,
      createdByName: "Riley Recruit",
      title: `Task item ${index + 1}`,
      description: null,
      category: "ORIENTATION",
      status: "TODO",
      dueDate: `2026-06-${String(index + 10).padStart(2, "0")}`,
      completedAt: null,
      createdAt: "2026-01-10T09:00:00Z",
      updatedAt: "2026-01-10T09:00:00Z",
    }));
    resetTaskMocks(manyTasks);

    const user = userEvent.setup();
    setLocation("/tasks");
    signInAs("RECRUIT");
    renderWithProviders(<TasksView />);

    await screen.findByTestId("tasks-table");
    expect(screen.getByTestId("tasks-pagination-status")).toHaveTextContent("Page 1 of 2");
    expect(screen.getByTestId("task-row-1")).toBeInTheDocument();
    expect(screen.queryByTestId("task-row-11")).not.toBeInTheDocument();

    await user.click(screen.getByTestId("tasks-pagination-next"));
    expect(await screen.findByTestId("task-row-11")).toBeInTheDocument();
    expect(screen.getByTestId("tasks-pagination-status")).toHaveTextContent("Page 2 of 2");

    await user.click(screen.getByTestId("tasks-pagination-prev"));
    expect(await screen.findByTestId("task-row-1")).toBeInTheDocument();
  });

  it("returns to the previous page when deleting the last task on the final page", async () => {
    const elevenTasks: TaskResponse[] = Array.from({ length: 11 }, (_, index) => ({
      id: index + 1,
      recruitId: 3,
      recruitName: "Riley Recruit",
      createdBy: 3,
      createdByName: "Riley Recruit",
      title: `Task item ${index + 1}`,
      description: null,
      category: "ORIENTATION",
      status: "TODO",
      dueDate: `2026-06-${String(index + 10).padStart(2, "0")}`,
      completedAt: null,
      createdAt: "2026-01-10T09:00:00Z",
      updatedAt: "2026-01-10T09:00:00Z",
    }));
    resetTaskMocks(elevenTasks);

    const user = userEvent.setup();
    setLocation("/tasks");
    signInAs("RECRUIT");
    renderWithProviders(<TasksView />);

    await screen.findByTestId("tasks-table");
    await user.click(screen.getByTestId("tasks-pagination-next"));
    expect(await screen.findByTestId("task-row-11")).toBeInTheDocument();

    await user.click(screen.getByTestId("task-delete-11"));
    await user.click(screen.getByTestId("task-delete-confirm"));

    expect(await screen.findByTestId("task-row-1")).toBeInTheDocument();
    expect(screen.getByTestId("tasks-pagination-status")).toHaveTextContent("Page 1 of 1");
  });

  it("validates and creates a task as a recruit", async () => {
    const user = userEvent.setup();
    setLocation("/tasks");
    signInAs("RECRUIT");
    renderWithProviders(<TasksView />);

    await screen.findByTestId("tasks-table");
    await user.click(screen.getByTestId("tasks-create-button"));

    expect(screen.getByTestId("task-form-modal")).toBeInTheDocument();
    expect(screen.queryByTestId("task-form-recruit")).not.toBeInTheDocument();

    // Submit empty title triggers Zod validation.
    await user.click(screen.getByTestId("task-form-submit"));
    expect(await screen.findByTestId("task-form-title-error")).toHaveTextContent("Title is required.");

    await user.type(screen.getByTestId("task-form-title"), "Shadow buddy deployment");
    await user.selectOptions(screen.getByTestId("task-form-category"), "MEETING");
    await user.type(screen.getByTestId("task-form-due-date"), "2026-12-20");
    await user.type(screen.getByTestId("task-form-description"), "Pair with onboarding buddy.");
    await user.click(screen.getByTestId("task-form-submit"));

    expect(await screen.findByTestId("tasks-feedback")).toHaveTextContent("Task created.");
    expect(await screen.findByText("Shadow buddy deployment")).toBeInTheDocument();
  });

  it("edits an own-created task", async () => {
    const user = userEvent.setup();
    setLocation("/tasks");
    signInAs("RECRUIT");
    renderWithProviders(<TasksView />);

    await screen.findByTestId("tasks-table");
    await user.click(screen.getByTestId("task-edit-1"));

    const titleInput = screen.getByTestId("task-form-title");
    expect(titleInput).toHaveValue("Set up local dev environment");
    await user.clear(titleInput);
    await user.type(titleInput, "Set up dev container");
    await user.selectOptions(screen.getByTestId("task-form-category"), "DOCUMENTATION");
    await user.click(screen.getByTestId("task-form-submit"));

    expect(await screen.findByTestId("tasks-feedback")).toHaveTextContent("Task updated.");
    expect(await screen.findByTestId("task-title-1")).toHaveTextContent("Set up dev container");
    expect(screen.getByTestId("task-category-1")).toHaveTextContent("Documentation");
  });

  it("transitions task statuses per G5 and invalidates tasks and dashboard queries", async () => {
    const user = userEvent.setup();
    setLocation("/tasks");
    signInAs("RECRUIT");

    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    const invalidateSpy = vi.spyOn(client, "invalidateQueries");
    const Wrapper = ({ children }: { children: ReactNode }) => (
      <QueryClientProvider client={client}>
        <AuthProvider>{children}</AuthProvider>
      </QueryClientProvider>
    );
    render(<TasksView />, { wrapper: Wrapper });

    await screen.findByTestId("tasks-table");

    // TODO -> IN_PROGRESS (Start)
    await user.click(screen.getByTestId("task-action-start-1"));
    await waitFor(() => {
      expect(screen.getByTestId("task-status-1")).toHaveTextContent("In progress");
    });
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ["tasks"] });
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: ["dashboard"] });

    // IN_PROGRESS -> DONE (Mark done)
    await user.click(screen.getByTestId("task-action-done-1"));
    await waitFor(() => {
      expect(screen.getByTestId("task-status-1")).toHaveTextContent("Done");
      expect(screen.queryByTestId("task-overdue-1")).not.toBeInTheDocument();
    });

    // DONE -> IN_PROGRESS (Reopen)
    await user.click(screen.getByTestId("task-action-reopen-1"));
    await waitFor(() => {
      expect(screen.getByTestId("task-status-1")).toHaveTextContent("In progress");
    });

    // IN_PROGRESS -> BLOCKED (Block)
    await user.click(screen.getByTestId("task-action-block-1"));
    await waitFor(() => {
      expect(screen.getByTestId("task-status-1")).toHaveTextContent("Blocked");
    });
  });

  it("shows 409 conflict error when a status transition is rejected", async () => {
    server.use(
      http.patch("*/api/v1/tasks/:id/status", () => problem(409, "Cannot transition task from TODO to DONE.")),
    );
    const user = userEvent.setup();
    setLocation("/tasks");
    signInAs("RECRUIT");
    renderWithProviders(<TasksView />);

    await screen.findByTestId("tasks-table");
    await user.click(screen.getByTestId("task-action-start-1"));

    expect(await screen.findByTestId("tasks-feedback")).toHaveTextContent("Cannot transition task from TODO to DONE.");
  });

  it("confirms before deleting a task", async () => {
    const user = userEvent.setup();
    setLocation("/tasks");
    signInAs("RECRUIT");
    renderWithProviders(<TasksView />);

    await screen.findByTestId("tasks-table");
    await user.click(screen.getByTestId("task-delete-1"));
    expect(screen.getByTestId("task-delete-modal")).toBeInTheDocument();

    // Cancel keeps the task.
    await user.click(screen.getByTestId("task-delete-cancel"));
    expect(screen.queryByTestId("task-delete-modal")).not.toBeInTheDocument();
    expect(screen.getByTestId("task-row-1")).toBeInTheDocument();

    // Confirm deletes the task.
    await user.click(screen.getByTestId("task-delete-1"));
    await user.click(screen.getByTestId("task-delete-confirm"));

    expect(await screen.findByTestId("tasks-feedback")).toHaveTextContent("Task deleted.");
    await waitFor(() => {
      expect(screen.queryByTestId("task-row-1")).not.toBeInTheDocument();
    });
  });

  it("shows team scope, recruit filter, and recruit creation selector for MANAGER", async () => {
    const user = userEvent.setup();
    setLocation("/tasks");
    signInAs("MANAGER");
    renderWithProviders(<TasksView />);

    const table = await screen.findByTestId("tasks-table");
    // Sees Riley (id 1..4) and Alex (id 5), not Casey (id 6).
    expect(within(table).getByTestId("task-row-1")).toBeInTheDocument();
    expect(within(table).getByTestId("task-row-5")).toBeInTheDocument();
    expect(within(table).queryByTestId("task-row-6")).not.toBeInTheDocument();

    // Manager can edit/delete team tasks even if recruit created them.
    expect(screen.getByTestId("task-edit-1")).toBeInTheDocument();
    expect(screen.getByTestId("task-delete-1")).toBeInTheDocument();

    // Filter by recruit.
    const recruitFilter = screen.getByTestId("tasks-filter-recruit");
    await waitFor(() => {
      expect(within(recruitFilter).getByRole("option", { name: "Alex Newhire" })).toBeInTheDocument();
    });
    await user.selectOptions(recruitFilter, "104");
    await waitFor(() => {
      expect(screen.getByTestId("task-row-5")).toBeInTheDocument();
      expect(screen.queryByTestId("task-row-1")).not.toBeInTheDocument();
    });

    // Create task for a recruit requires selecting a recruit.
    await user.click(screen.getByTestId("tasks-create-button"));
    await user.type(screen.getByTestId("task-form-title"), "Review sprint board");
    await user.click(screen.getByTestId("task-form-submit"));
    expect(await screen.findByTestId("task-form-recruit-error")).toHaveTextContent("Recruit is required.");

    await user.selectOptions(screen.getByTestId("task-form-recruit"), "104");
    await user.click(screen.getByTestId("task-form-submit"));

    expect(await screen.findByTestId("tasks-feedback")).toHaveTextContent("Task created.");
    expect(await screen.findByText("Review sprint board")).toBeInTheDocument();
  });

  it("shows org-wide tasks and management controls for ADMIN", async () => {
    setLocation("/tasks");
    signInAs("ADMIN");
    renderWithProviders(<TasksView />);

    const table = await screen.findByTestId("tasks-table");
    expect(within(table).getByTestId("task-row-1")).toBeInTheDocument();
    expect(within(table).getByTestId("task-row-5")).toBeInTheDocument();
    expect(within(table).getByTestId("task-row-6")).toBeInTheDocument();
    expect(screen.getByTestId("task-edit-6")).toBeInTheDocument();
    expect(screen.getByTestId("task-delete-6")).toBeInTheDocument();
  });

  it("shows an error state with retry when loading tasks fails", async () => {
    let fail = true;
    server.use(
      http.get("*/api/v1/tasks", () => {
        if (fail) return HttpResponse.error();
        return undefined;
      }),
    );

    const user = userEvent.setup();
    setLocation("/tasks");
    signInAs("RECRUIT");
    renderWithProviders(<TasksView />);

    expect(await screen.findByTestId("tasks-error")).toBeInTheDocument();
    fail = false;
    await user.click(screen.getByTestId("tasks-retry"));
    expect(await screen.findByTestId("tasks-table")).toBeInTheDocument();
  });
});
