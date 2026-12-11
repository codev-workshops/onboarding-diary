import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { problem } from "@/mocks/handlers/problem";
import { resetUsersMocks } from "@/mocks/handlers/users";
import { server } from "@/mocks/server";
import { routerMock, setLocation } from "@/test/navigation";
import { renderWithProviders, signInAs } from "@/test/render";
import { UsersView } from "./UsersView";

describe("UsersView", () => {
  beforeEach(() => {
    resetUsersMocks();
    setLocation("/users");
  });

  afterEach(() => {
    resetUsersMocks();
  });

  it("lists users for admin with role and status badges, supports filters and clearing", async () => {
    const user = userEvent.setup();
    signInAs("ADMIN");
    renderWithProviders(<UsersView />);

    const table = await screen.findByTestId("users-table");
    expect(within(table).getByTestId("users-row-1")).toBeInTheDocument();
    expect(within(table).getByTestId("users-role-badge-1")).toHaveTextContent("Admin");
    expect(within(table).getByTestId("users-status-badge-1")).toHaveTextContent("Active");
    expect(within(table).getByTestId("users-status-badge-7")).toHaveTextContent("Inactive");
    expect(within(table).getByTestId("users-toggle-status-1")).toBeDisabled();
    expect(within(table).queryByTestId("users-assign-manager-1")).not.toBeInTheDocument();
    expect(within(table).getByTestId("users-assign-manager-3")).toBeInTheDocument();

    await user.selectOptions(screen.getByTestId("users-filter-role"), "MANAGER");
    await waitFor(() => {
      expect(screen.getByTestId("users-row-2")).toBeInTheDocument();
      expect(screen.getByTestId("users-row-4")).toBeInTheDocument();
      expect(screen.queryByTestId("users-row-3")).not.toBeInTheDocument();
    });
    expect(routerMock.replace).toHaveBeenCalledWith("/users?role=MANAGER", { scroll: false });

    await user.selectOptions(screen.getByTestId("users-filter-status"), "false");
    expect(await screen.findByTestId("users-empty")).toBeInTheDocument();

    await user.click(screen.getByTestId("users-empty-clear"));
    expect(await screen.findByTestId("users-row-7")).toBeInTheDocument();

    await user.type(screen.getByTestId("users-filter-search"), "riley");
    await waitFor(() => {
      expect(screen.getByTestId("users-row-3")).toBeInTheDocument();
      expect(screen.queryByTestId("users-row-1")).not.toBeInTheDocument();
    });
  });

  it("paginates users across pages", async () => {
    const manyUsers = Array.from({ length: 12 }, (_, idx) => ({
      id: idx + 1,
      email: `user${idx + 1}@onboarding.local`,
      fullName: `User ${idx + 1}`,
      role: "RECRUIT" as const,
      managerId: null,
      managerName: null,
      startDate: null,
      active: true,
      mustChangePassword: false,
    }));
    server.use(
      http.get("*/api/v1/users", ({ request }) => {
        const url = new URL(request.url);
        const page = Number(url.searchParams.get("page") ?? "0");
        const size = Number(url.searchParams.get("size") ?? "10");
        const items = manyUsers.slice(page * size, page * size + size);
        return HttpResponse.json({ items, page, size, totalElements: manyUsers.length });
      }),
    );

    const user = userEvent.setup();
    signInAs("ADMIN");
    renderWithProviders(<UsersView />);

    expect(await screen.findByTestId("users-row-1")).toBeInTheDocument();
    expect(screen.getByTestId("users-pagination-status")).toHaveTextContent("Page 1 of 2");
    expect(screen.getByTestId("users-pagination-prev")).toBeDisabled();

    await user.click(screen.getByTestId("users-pagination-next"));
    expect(await screen.findByTestId("users-row-11")).toBeInTheDocument();
    expect(screen.getByTestId("users-pagination-status")).toHaveTextContent("Page 2 of 2");
    expect(screen.getByTestId("users-pagination-next")).toBeDisabled();
  });

  it("keeps pagination accessible when a later page becomes empty after deactivation", async () => {
    const activeUsers = Array.from({ length: 11 }, (_, idx) => ({
      id: idx + 1,
      email: `active${idx + 1}@onboarding.local`,
      fullName: `Active ${idx + 1}`,
      role: "RECRUIT" as const,
      managerId: null,
      managerName: null,
      startDate: null,
      active: true,
      mustChangePassword: false,
    }));
    server.use(
      http.get("*/api/v1/users", ({ request }) => {
        const url = new URL(request.url);
        const activeParam = url.searchParams.get("active");
        const page = Number(url.searchParams.get("page") ?? "0");
        const size = Number(url.searchParams.get("size") ?? "10");
        const list = activeParam === "true" ? activeUsers.filter((u) => u.active) : activeUsers;
        return HttpResponse.json({
          items: list.slice(page * size, page * size + size),
          page,
          size,
          totalElements: list.length,
        });
      }),
      http.put("*/api/v1/users/:id/status", ({ params }) => {
        const target = activeUsers.find((u) => u.id === Number(params.id));
        if (!target) return problem(404, "User not found.");
        target.active = false;
        return HttpResponse.json(target);
      }),
    );

    const user = userEvent.setup();
    signInAs("ADMIN");
    renderWithProviders(<UsersView />);

    await screen.findByTestId("users-table");
    await user.selectOptions(screen.getByTestId("users-filter-status"), "true");
    await user.click(screen.getByTestId("users-pagination-next"));
    expect(await screen.findByTestId("users-row-11")).toBeInTheDocument();

    await user.click(screen.getByTestId("users-toggle-status-11"));
    await user.click(await screen.findByTestId("status-user-confirm"));

    expect(await screen.findByTestId("users-empty")).toHaveTextContent("No users on this page");
    expect(screen.getByTestId("users-pagination")).toBeInTheDocument();

    await user.click(screen.getByTestId("users-empty-prev-page"));
    expect(await screen.findByTestId("users-row-1")).toBeInTheDocument();
  });

  it("validates and creates a recruit with a manager, and handles duplicate email conflicts", async () => {
    const user = userEvent.setup();
    signInAs("ADMIN");
    renderWithProviders(<UsersView />);
    await screen.findByTestId("users-table");

    await user.click(screen.getByTestId("users-create-button"));
    expect(await screen.findByTestId("create-user-modal")).toBeInTheDocument();

    // Validation errors on empty submit
    await user.click(screen.getByTestId("create-user-submit"));
    expect(await screen.findByTestId("create-user-full-name-error")).toHaveTextContent("Full name is required");
    expect(screen.getByTestId("create-user-email-error")).toHaveTextContent("Email is required");
    expect(screen.getByTestId("create-user-password-error")).toHaveTextContent("at least 10 characters");

    // Switching to ADMIN hides manager select; switching back to RECRUIT shows it
    await user.selectOptions(screen.getByTestId("create-user-role"), "ADMIN");
    expect(screen.queryByTestId("create-user-manager")).not.toBeInTheDocument();
    await user.selectOptions(screen.getByTestId("create-user-role"), "RECRUIT");
    expect(screen.getByTestId("create-user-manager")).toBeInTheDocument();

    // Duplicate email -> 409 problem+json
    await user.type(screen.getByTestId("create-user-full-name"), "Alex New");
    await user.type(screen.getByTestId("create-user-email"), "recruit@onboarding.local");
    await user.type(screen.getByTestId("create-user-password"), "TempPass123");
    await user.click(screen.getByTestId("create-user-submit"));
    expect(await screen.findByTestId("create-user-error")).toHaveTextContent("already exists");

    // Valid unique email + manager + start date
    await user.clear(screen.getByTestId("create-user-email"));
    await user.type(screen.getByTestId("create-user-email"), "alex.new@onboarding.local");
    await user.selectOptions(screen.getByTestId("create-user-manager"), "4");
    await user.type(screen.getByTestId("create-user-start-date"), "2026-04-01");
    await user.click(screen.getByTestId("create-user-submit"));

    expect(await screen.findByTestId("users-feedback")).toHaveTextContent("Created user Alex New");
    expect(screen.queryByTestId("create-user-modal")).not.toBeInTheDocument();
    expect(await screen.findByTestId("users-row-8")).toBeInTheDocument();
    expect(screen.getByTestId("users-manager-8")).toHaveTextContent("Jordan Manager");
  });

  it("edits a user and surfaces 409 conflict when demoting a manager with recruits", async () => {
    const user = userEvent.setup();
    signInAs("ADMIN");
    renderWithProviders(<UsersView />);
    await screen.findByTestId("users-table");

    // Attempt to change Morgan Manager (id 2, has recruits) to RECRUIT -> 409
    await user.click(screen.getByTestId("users-edit-2"));
    expect(await screen.findByTestId("edit-user-modal")).toBeInTheDocument();
    await user.selectOptions(screen.getByTestId("edit-user-role"), "RECRUIT");
    await user.click(screen.getByTestId("edit-user-submit"));
    expect(await screen.findByTestId("edit-user-error")).toHaveTextContent("still has assigned recruits");
    await user.click(screen.getByTestId("edit-user-cancel"));

    // Edit Riley Recruit's name
    await user.click(screen.getByTestId("users-edit-3"));
    const nameInput = await screen.findByTestId("edit-user-full-name");
    await user.clear(nameInput);
    await user.type(nameInput, "Riley Updated");
    await user.click(screen.getByTestId("edit-user-submit"));

    expect(await screen.findByTestId("users-feedback")).toHaveTextContent("Updated Riley Updated");
    await waitFor(() => {
      expect(screen.getByTestId("users-name-3")).toHaveTextContent("Riley Updated");
    });
  });

  it("assigns and unassigns a recruit's manager", async () => {
    const user = userEvent.setup();
    signInAs("ADMIN");
    renderWithProviders(<UsersView />);
    await screen.findByTestId("users-table");

    // Reassign Riley Recruit (id 3) from Morgan Manager (2) to Jordan Manager (4)
    await user.click(screen.getByTestId("users-assign-manager-3"));
    expect(await screen.findByTestId("assign-manager-modal")).toBeInTheDocument();
    await user.selectOptions(screen.getByTestId("assign-manager-select"), "4");
    await user.click(screen.getByTestId("assign-manager-submit"));

    expect(await screen.findByTestId("users-feedback")).toHaveTextContent(
      "Assigned Jordan Manager as manager for Riley Recruit.",
    );
    await waitFor(() => {
      expect(screen.getByTestId("users-manager-3")).toHaveTextContent("Jordan Manager");
    });

    // Unassign manager
    await user.click(screen.getByTestId("users-assign-manager-3"));
    await user.selectOptions(await screen.findByTestId("assign-manager-select"), "");
    await user.click(screen.getByTestId("assign-manager-submit"));

    expect(await screen.findByTestId("users-feedback")).toHaveTextContent("Unassigned manager for Riley Recruit.");
    await waitFor(() => {
      expect(screen.getByTestId("users-manager-3")).toHaveTextContent("Unassigned");
    });
  });

  it("deactivates and reactivates users with confirmation", async () => {
    const user = userEvent.setup();
    signInAs("ADMIN");
    renderWithProviders(<UsersView />);
    await screen.findByTestId("users-table");

    // Deactivate Riley Recruit (id 3)
    await user.click(screen.getByTestId("users-toggle-status-3"));
    expect(await screen.findByTestId("status-user-modal")).toBeInTheDocument();
    await user.click(screen.getByTestId("status-user-confirm"));

    expect(await screen.findByTestId("users-feedback")).toHaveTextContent("Deactivated Riley Recruit.");
    await waitFor(() => {
      expect(screen.getByTestId("users-status-badge-3")).toHaveTextContent("Inactive");
    });

    // Reactivate Sam Inactive (id 7)
    await user.click(screen.getByTestId("users-toggle-status-7"));
    await user.click(await screen.findByTestId("status-user-confirm"));

    expect(await screen.findByTestId("users-feedback")).toHaveTextContent("Reactivated Sam Inactive.");
    await waitFor(() => {
      expect(screen.getByTestId("users-status-badge-7")).toHaveTextContent("Active");
    });
  });

  it("triggers a password reset with confirmation feedback", async () => {
    const user = userEvent.setup();
    signInAs("ADMIN");
    renderWithProviders(<UsersView />);
    await screen.findByTestId("users-table");

    await user.click(screen.getByTestId("users-reset-password-3"));
    expect(await screen.findByTestId("reset-password-modal")).toBeInTheDocument();
    await user.click(screen.getByTestId("reset-password-confirm"));

    expect(await screen.findByTestId("users-feedback")).toHaveTextContent(
      "Password reset triggered for recruit@onboarding.local.",
    );
    expect(screen.queryByTestId("reset-password-modal")).not.toBeInTheDocument();
  });

  it("renders a read-only team recruits list for managers without admin controls", async () => {
    signInAs("MANAGER");
    renderWithProviders(<UsersView />);

    const table = await screen.findByTestId("users-table");
    // Morgan Manager (id 2) manages Riley (3) and Casey (5), not Taylor (6) or Ada (1)
    expect(within(table).getByTestId("users-row-3")).toBeInTheDocument();
    expect(within(table).getByTestId("users-row-5")).toBeInTheDocument();
    expect(within(table).queryByTestId("users-row-1")).not.toBeInTheDocument();
    expect(within(table).queryByTestId("users-row-6")).not.toBeInTheDocument();

    expect(screen.queryByTestId("users-create-button")).not.toBeInTheDocument();
    expect(screen.queryByTestId("users-filter-role")).not.toBeInTheDocument();
    expect(screen.queryByTestId("users-edit-3")).not.toBeInTheDocument();
    expect(screen.queryByTestId("users-assign-manager-3")).not.toBeInTheDocument();
    expect(screen.queryByTestId("users-toggle-status-3")).not.toBeInTheDocument();
    expect(screen.queryByTestId("users-reset-password-3")).not.toBeInTheDocument();
  });

  it("renders RFC 9457 problem+json error state and recovers on retry", async () => {
    let fail = true;
    server.use(
      http.get("*/api/v1/users", () => {
        if (fail) return problem(500, "Directory service unavailable.");
        return HttpResponse.json({
          items: [
            {
              id: 3,
              email: "recruit@onboarding.local",
              fullName: "Riley Recruit",
              role: "RECRUIT",
              managerId: 2,
              managerName: "Morgan Manager",
              startDate: "2026-01-05",
              active: true,
              mustChangePassword: false,
            },
          ],
          page: 0,
          size: 10,
          totalElements: 1,
        });
      }),
    );

    const user = userEvent.setup();
    signInAs("ADMIN");
    renderWithProviders(<UsersView />);

    expect(await screen.findByTestId("users-error")).toHaveTextContent("Directory service unavailable.");
    fail = false;
    await user.click(screen.getByTestId("users-retry"));
    expect(await screen.findByTestId("users-row-3")).toBeInTheDocument();
  });
});
