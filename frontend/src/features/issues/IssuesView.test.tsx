import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http } from "msw";
import { afterEach, describe, expect, it } from "vitest";
import { resetIssuesMocks } from "@/mocks/handlers/issues";
import { problem } from "@/mocks/handlers/problem";
import { server } from "@/mocks/server";
import { routerMock, setLocation } from "@/test/navigation";
import { renderWithProviders, signInAs } from "@/test/render";
import type { Issue } from "./api";
import { IssuesView } from "./IssuesView";

afterEach(() => {
  resetIssuesMocks();
});

function makeManyIssues(count: number): Issue[] {
  return Array.from({ length: count }, (_, index) => ({
    id: 300 + index,
    reporterId: 3,
    reporterName: "Riley Recruit",
    assigneeId: 2,
    assigneeName: "Morgan Manager",
    taskId: null,
    title: `Paged issue ${index + 1}`,
    description: `Description for paged issue ${index + 1}`,
    priority: index % 2 === 0 ? "HIGH" : "LOW",
    status: "OPEN",
    resolvedAt: null,
    createdAt: new Date(Date.UTC(2026, 0, 20 - index)).toISOString(),
    updatedAt: new Date(Date.UTC(2026, 0, 20 - index)).toISOString(),
  }));
}

describe("IssuesView", () => {
  it("lists issues with priority and status badges, filters by status and priority, and syncs the URL", async () => {
    const user = userEvent.setup();
    signInAs("RECRUIT");
    setLocation("/issues");

    renderWithProviders(<IssuesView />);

    await screen.findByTestId("issues-table");
    expect(screen.getByTestId("issue-row-101")).toBeInTheDocument();
    expect(screen.getByTestId("issue-priority-101")).toHaveTextContent("High");
    expect(screen.getByTestId("issue-status-101")).toHaveTextContent("Open");
    expect(screen.getByTestId("raise-issue-button")).toBeInTheDocument();

    await user.selectOptions(screen.getByTestId("issues-filter-status"), "RESOLVED");
    await waitFor(() => {
      expect(screen.getByTestId("issue-row-103")).toBeInTheDocument();
      expect(screen.queryByTestId("issue-row-101")).not.toBeInTheDocument();
    });
    expect(routerMock.replace).toHaveBeenLastCalledWith("/issues?status=RESOLVED");

    await user.selectOptions(screen.getByTestId("issues-filter-priority"), "LOW");
    await screen.findByTestId("issues-empty");
    expect(routerMock.replace).toHaveBeenLastCalledWith("/issues?status=RESOLVED&priority=LOW");

    await user.click(screen.getByTestId("issues-filter-clear"));
    await waitFor(() => {
      expect(screen.getByTestId("issue-row-101")).toBeInTheDocument();
      expect(screen.getByTestId("issue-row-104")).toBeInTheDocument();
    });
    expect(routerMock.replace).toHaveBeenLastCalledWith("/issues");
  });

  it("initializes filters from URL search params and paginates across pages", async () => {
    const user = userEvent.setup();
    resetIssuesMocks(makeManyIssues(12), []);
    signInAs("RECRUIT");
    setLocation("/issues?status=OPEN");

    renderWithProviders(<IssuesView />);

    await screen.findByTestId("issues-table");
    expect(screen.getByTestId("issues-pagination-status")).toHaveTextContent("Page 1 of 2");
    expect(screen.getByTestId("issue-row-300")).toBeInTheDocument();
    expect(screen.queryByTestId("issue-row-310")).not.toBeInTheDocument();

    await user.click(screen.getByTestId("issues-pagination-next"));
    await waitFor(() => {
      expect(screen.getByTestId("issues-pagination-status")).toHaveTextContent("Page 2 of 2");
      expect(screen.getByTestId("issue-row-310")).toBeInTheDocument();
    });
    expect(routerMock.replace).toHaveBeenLastCalledWith("/issues?status=OPEN&page=1");
  });

  it("shows an error alert with retry when loading issues fails", async () => {
    const user = userEvent.setup();
    signInAs("RECRUIT");
    server.use(http.get("*/api/v1/issues", () => problem(500, "Backend unavailable."), { once: true }));

    renderWithProviders(<IssuesView />);

    await screen.findByTestId("issues-error");
    await user.click(screen.getByTestId("issues-retry"));
    await screen.findByTestId("issues-table");
  });

  it("lets a recruit validate and raise a new issue", async () => {
    const user = userEvent.setup();
    signInAs("RECRUIT");

    renderWithProviders(<IssuesView />);

    await screen.findByTestId("issues-table");
    await user.click(screen.getByTestId("raise-issue-button"));
    await screen.findByTestId("raise-issue-modal");

    // Empty submit triggers Zod field errors
    await user.click(screen.getByTestId("issue-form-submit"));
    expect(await screen.findByText("Title is required.")).toBeInTheDocument();
    expect(screen.getByText("Description is required.")).toBeInTheDocument();

    await user.type(screen.getByTestId("issue-title-input"), "Laptop charger missing");
    await user.type(screen.getByTestId("issue-description-input"), "No USB-C charger was included in the welcome kit.");
    await user.selectOptions(screen.getByTestId("issue-priority-select"), "HIGH");
    await user.type(screen.getByTestId("issue-task-id-input"), "abc");
    await user.click(screen.getByTestId("issue-form-submit"));
    expect(await screen.findByText("Task ID must be a positive whole number.")).toBeInTheDocument();

    await user.clear(screen.getByTestId("issue-task-id-input"));
    await user.type(screen.getByTestId("issue-task-id-input"), "42");
    await user.click(screen.getByTestId("issue-form-submit"));

    await waitFor(() => expect(screen.queryByTestId("raise-issue-modal")).not.toBeInTheDocument());
    expect(await screen.findByTestId("issues-banner")).toHaveTextContent("Issue raised.");
    expect(await screen.findByText("Laptop charger missing")).toBeInTheDocument();
  });

  it("enforces G6 status transition and edit rules for RECRUIT", async () => {
    const user = userEvent.setup();
    signInAs("RECRUIT");

    renderWithProviders(<IssuesView />);

    // Open an OPEN issue: recruit can edit, cannot delete, and sees no status transition buttons
    await screen.findByTestId("issues-table");
    await user.click(screen.getByTestId("issue-open-101"));
    await screen.findByTestId("issue-detail-view");

    expect(screen.getByTestId("edit-issue-button")).toBeInTheDocument();
    expect(screen.queryByTestId("delete-issue-button")).not.toBeInTheDocument();
    expect(screen.queryByTestId("issue-status-actions")).not.toBeInTheDocument();

    // Edit OPEN issue
    await user.click(screen.getByTestId("edit-issue-button"));
    const titleInput = await screen.findByTestId("issue-title-input");
    await user.clear(titleInput);
    await user.type(titleInput, "VPN access still blocked");
    await user.click(screen.getByTestId("issue-form-submit"));
    await waitFor(() => expect(screen.queryByTestId("edit-issue-modal")).not.toBeInTheDocument());
    expect(screen.getByRole("heading", { name: "VPN access still blocked" })).toBeInTheDocument();

    // Go back and open a RESOLVED issue: recruit cannot edit, sees Close & Reopen buttons
    await user.click(screen.getByTestId("issue-detail-back"));
    await screen.findByTestId("issues-table");
    await user.click(screen.getByTestId("issue-open-103"));
    await screen.findByTestId("issue-detail-view");

    expect(screen.queryByTestId("edit-issue-button")).not.toBeInTheDocument();
    expect(screen.getByTestId("issue-transition-close")).toBeInTheDocument();
    expect(screen.getByTestId("issue-transition-reopen")).toBeInTheDocument();
    expect(screen.queryByTestId("issue-transition-start")).not.toBeInTheDocument();

    await user.click(screen.getByTestId("issue-transition-reopen"));
    await waitFor(() => expect(screen.getByTestId("issue-detail-status")).toHaveTextContent("Open"));
    expect(screen.getByTestId("edit-issue-button")).toBeInTheDocument();
  });

  it("enforces G6 status transitions for MANAGER (Start, Resolve, Close, Reopen) and hides Raise/Edit/Delete", async () => {
    const user = userEvent.setup();
    signInAs("MANAGER");

    renderWithProviders(<IssuesView />);

    await screen.findByTestId("issues-table");
    expect(screen.queryByTestId("raise-issue-button")).not.toBeInTheDocument();

    await user.click(screen.getByTestId("issue-open-101"));
    await screen.findByTestId("issue-detail-view");
    expect(screen.queryByTestId("edit-issue-button")).not.toBeInTheDocument();
    expect(screen.queryByTestId("delete-issue-button")).not.toBeInTheDocument();

    // OPEN -> IN_PROGRESS (Start)
    await user.click(screen.getByTestId("issue-transition-start"));
    await waitFor(() => expect(screen.getByTestId("issue-detail-status")).toHaveTextContent("In progress"));
    expect(screen.getByTestId("issue-transition-reopen")).toBeInTheDocument();

    // IN_PROGRESS -> RESOLVED (Resolve)
    await user.click(screen.getByTestId("issue-transition-resolve"));
    await waitFor(() => expect(screen.getByTestId("issue-detail-status")).toHaveTextContent("Resolved"));
    expect(screen.getByTestId("issue-detail-resolved-at")).toBeInTheDocument();

    // RESOLVED -> CLOSED (Close)
    await user.click(screen.getByTestId("issue-transition-close"));
    await waitFor(() => expect(screen.getByTestId("issue-detail-status")).toHaveTextContent("Closed"));

    // CLOSED -> OPEN (Reopen)
    await user.click(screen.getByTestId("issue-transition-reopen"));
    await waitFor(() => expect(screen.getByTestId("issue-detail-status")).toHaveTextContent("Open"));
  });

  it("allows ADMIN to edit any issue and delete an issue with confirmation", async () => {
    const user = userEvent.setup();
    signInAs("ADMIN");

    renderWithProviders(<IssuesView />);

    await screen.findByTestId("issues-table");
    expect(screen.queryByTestId("raise-issue-button")).not.toBeInTheDocument();

    // Open a CLOSED issue — admin can still edit and delete it
    await user.click(screen.getByTestId("issue-open-104"));
    await screen.findByTestId("issue-detail-view");
    expect(screen.getByTestId("edit-issue-button")).toBeInTheDocument();
    expect(screen.getByTestId("delete-issue-button")).toBeInTheDocument();

    await user.click(screen.getByTestId("delete-issue-button"));
    await screen.findByTestId("delete-issue-modal");
    await user.click(screen.getByTestId("confirm-delete-issue"));

    await screen.findByTestId("issues-table");
    expect(screen.getByTestId("issues-banner")).toHaveTextContent("Issue deleted.");
    expect(screen.queryByTestId("issue-row-104")).not.toBeInTheDocument();
  });

  it("supports comment thread CRUD (oldest first, add, edit own, delete own, and admin delete any)", async () => {
    const user = userEvent.setup();
    signInAs("RECRUIT");

    renderWithProviders(<IssuesView />);

    await screen.findByTestId("issues-table");
    await user.click(screen.getByTestId("issue-open-101"));
    await screen.findByTestId("comments-list");

    // Oldest first: comment 201 (Riley) then 202 (Morgan)
    const items = within(screen.getByTestId("comments-list")).getAllByRole("listitem");
    expect(items).toHaveLength(2);
    expect(items[0]).toHaveAttribute("data-testid", "comment-item-201");
    expect(items[1]).toHaveAttribute("data-testid", "comment-item-202");

    // Recruit can edit/delete own comment (201), but not manager's comment (202)
    expect(screen.getByTestId("comment-edit-201")).toBeInTheDocument();
    expect(screen.getByTestId("comment-delete-201")).toBeInTheDocument();
    expect(screen.queryByTestId("comment-edit-202")).not.toBeInTheDocument();
    expect(screen.queryByTestId("comment-delete-202")).not.toBeInTheDocument();

    // Edit own comment
    await user.click(screen.getByTestId("comment-edit-201"));
    const editInput = screen.getByTestId("comment-edit-input-201");
    await user.clear(editInput);
    await user.type(editInput, "Updated IT ticket reference to #4419.");
    await user.click(screen.getByTestId("comment-edit-save-201"));
    await waitFor(() =>
      expect(screen.getByTestId("comment-body-201")).toHaveTextContent("Updated IT ticket reference to #4419."),
    );

    // Add a new comment
    await user.type(screen.getByTestId("comment-body-input"), "Thanks for escalating!");
    await user.click(screen.getByTestId("comment-submit"));
    await waitFor(() => expect(screen.getByText("Thanks for escalating!")).toBeInTheDocument());

    // Delete own comment with confirmation
    await user.click(screen.getByTestId("comment-delete-201"));
    await screen.findByTestId("delete-comment-modal");
    await user.click(screen.getByTestId("confirm-delete-comment"));
    await waitFor(() => expect(screen.queryByTestId("comment-item-201")).not.toBeInTheDocument());
  });

  it("allows ADMIN to delete another user's comment but not edit it", async () => {
    const user = userEvent.setup();
    signInAs("ADMIN");

    renderWithProviders(<IssuesView />);

    await screen.findByTestId("issues-table");
    await user.click(screen.getByTestId("issue-open-101"));
    await screen.findByTestId("comments-list");

    expect(screen.queryByTestId("comment-edit-202")).not.toBeInTheDocument();
    expect(screen.getByTestId("comment-delete-202")).toBeInTheDocument();

    await user.click(screen.getByTestId("comment-delete-202"));
    await screen.findByTestId("delete-comment-modal");
    await user.click(screen.getByTestId("confirm-delete-comment"));

    await waitFor(() => expect(screen.queryByTestId("comment-item-202")).not.toBeInTheDocument());
    expect(screen.getByTestId("comments-banner")).toHaveTextContent("Comment deleted.");
  });

  it("steps back to the previous page after deleting the only issue on the last page", async () => {
    const user = userEvent.setup();
    resetIssuesMocks(makeManyIssues(11), []);
    signInAs("ADMIN");
    setLocation("/issues?page=1");

    renderWithProviders(<IssuesView />);

    await screen.findByTestId("issue-row-310");
    await user.click(screen.getByTestId("issue-open-310"));
    await screen.findByTestId("issue-detail-view");

    await user.click(screen.getByTestId("delete-issue-button"));
    await screen.findByTestId("delete-issue-modal");
    await user.click(screen.getByTestId("confirm-delete-issue"));

    await screen.findByTestId("issues-table");
    expect(screen.getByTestId("issue-row-300")).toBeInTheDocument();
    expect(screen.getByTestId("issues-pagination-status")).toHaveTextContent("Page 1 of 1");
  });
});
