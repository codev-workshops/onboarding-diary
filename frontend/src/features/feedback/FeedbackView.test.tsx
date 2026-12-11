import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { afterEach, describe, expect, it } from "vitest";
import { resetFeedbackMocks } from "@/mocks/handlers/feedback";
import { server } from "@/mocks/server";
import { routerMock, setLocation } from "@/test/navigation";
import { renderWithProviders, signInAs } from "@/test/render";
import type { FeedbackItem } from "./api";
import { FeedbackView } from "./FeedbackView";

afterEach(() => {
  resetFeedbackMocks();
});

describe("FeedbackView", () => {
  it("lists feedback with author, recipient, direction, rating, and timestamp, and filters by direction", async () => {
    const user = userEvent.setup();
    setLocation("/feedback");
    signInAs("MANAGER");
    renderWithProviders(<FeedbackView />);

    const list = await screen.findByTestId("feedback-list");
    expect(within(list).getByTestId("feedback-item-101")).toBeInTheDocument();
    expect(within(list).getByTestId("feedback-author-101")).toHaveTextContent("Morgan Manager");
    expect(within(list).getByTestId("feedback-recipient-101")).toHaveTextContent("Riley Recruit");
    expect(within(list).getByTestId("feedback-direction-101")).toHaveTextContent("Manager → Recruit");
    expect(within(list).getByTestId("feedback-rating-101")).toHaveTextContent("5/5");
    expect(within(list).getByTestId("feedback-timestamp-101")).toHaveAttribute("datetime", "2026-02-10T14:30:00Z");

    // Item 103 has no rating.
    expect(within(list).getByTestId("feedback-item-103")).toBeInTheDocument();
    expect(within(list).queryByTestId("feedback-rating-103")).not.toBeInTheDocument();

    // Non-admin users do not see delete buttons.
    expect(within(list).queryByTestId("feedback-delete-101")).not.toBeInTheDocument();

    // Filter to MANAGER_TO_RECRUIT.
    await user.click(screen.getByTestId("feedback-direction-tabs-MANAGER_TO_RECRUIT"));
    expect(routerMock.replace).toHaveBeenCalledWith("/feedback?direction=MANAGER_TO_RECRUIT", { scroll: false });
    await waitFor(() => {
      expect(screen.queryByTestId("feedback-item-102")).not.toBeInTheDocument();
    });
    expect(screen.getByTestId("feedback-item-101")).toBeInTheDocument();
    expect(screen.getByTestId("feedback-item-103")).toBeInTheDocument();

    // Filter to RECRUIT_TO_MANAGER.
    await user.click(screen.getByTestId("feedback-direction-tabs-RECRUIT_TO_MANAGER"));
    expect(routerMock.replace).toHaveBeenCalledWith("/feedback?direction=RECRUIT_TO_MANAGER", { scroll: false });
    await waitFor(() => {
      expect(screen.queryByTestId("feedback-item-101")).not.toBeInTheDocument();
    });
    expect(screen.getByTestId("feedback-item-102")).toBeInTheDocument();
    expect(screen.getByTestId("feedback-item-104")).toBeInTheDocument();

    // Back to ALL clears the direction query param.
    await user.click(screen.getByTestId("feedback-direction-tabs-ALL"));
    expect(routerMock.replace).toHaveBeenCalledWith("/feedback", { scroll: false });
    expect(await screen.findByTestId("feedback-item-101")).toBeInTheDocument();
  });

  it("initializes direction filter from URL search params and supports pagination", async () => {
    const user = userEvent.setup();
    const manyItems: FeedbackItem[] = Array.from({ length: 12 }, (_, index) => ({
      id: 300 + index,
      authorId: 2,
      authorName: "Morgan Manager",
      recipientId: 3,
      recipientName: "Riley Recruit",
      direction: "MANAGER_TO_RECRUIT",
      rating: 4,
      body: `Feedback entry #${index + 1}`,
      createdAt: new Date(Date.UTC(2026, 1, 20 - index, 10, 0, 0)).toISOString(),
    }));
    resetFeedbackMocks(manyItems);

    setLocation("/feedback?direction=MANAGER_TO_RECRUIT");
    signInAs("MANAGER");
    renderWithProviders(<FeedbackView />);

    expect(await screen.findByTestId("feedback-item-300")).toBeInTheDocument();
    expect(screen.getByTestId("feedback-pagination-status")).toHaveTextContent("Page 1 of 2");
    expect(screen.queryByTestId("feedback-item-310")).not.toBeInTheDocument();

    await user.click(screen.getByTestId("feedback-pagination-next"));
    expect(routerMock.replace).toHaveBeenCalledWith("/feedback?direction=MANAGER_TO_RECRUIT&page=1", { scroll: false });
    expect(await screen.findByTestId("feedback-item-310")).toBeInTheDocument();
    expect(screen.getByTestId("feedback-pagination-status")).toHaveTextContent("Page 2 of 2");

    await user.click(screen.getByTestId("feedback-pagination-prev"));
    expect(await screen.findByTestId("feedback-item-300")).toBeInTheDocument();
    expect(screen.getByTestId("feedback-pagination-status")).toHaveTextContent("Page 1 of 2");
  });

  it("resets direction filter when URL query params are cleared", async () => {
    setLocation("/feedback?direction=MANAGER_TO_RECRUIT");
    signInAs("MANAGER");
    const { rerender } = renderWithProviders(<FeedbackView />);

    expect(await screen.findByTestId("feedback-item-101")).toBeInTheDocument();
    expect(screen.queryByTestId("feedback-item-102")).not.toBeInTheDocument();

    setLocation("/feedback");
    rerender(<FeedbackView />);

    expect(await screen.findByTestId("feedback-item-102")).toBeInTheDocument();
  });

  it("shows empty state and handles fetch error with retry", async () => {
    const user = userEvent.setup();
    server.use(http.get("*/api/v1/feedback", () => HttpResponse.error(), { once: true }));
    resetFeedbackMocks([]);
    signInAs("RECRUIT");
    renderWithProviders(<FeedbackView />);

    expect(await screen.findByTestId("feedback-error")).toBeInTheDocument();
    await user.click(screen.getByTestId("feedback-retry"));
    expect(await screen.findByTestId("feedback-empty")).toBeInTheDocument();
    expect(screen.getByTestId("feedback-empty-give-button")).toBeInTheDocument();
  });

  it("allows a manager to validate and submit feedback to a team recruit", async () => {
    const user = userEvent.setup();
    setLocation("/feedback");
    signInAs("MANAGER");
    renderWithProviders(<FeedbackView />);

    await screen.findByTestId("feedback-list");
    await user.click(screen.getByTestId("give-feedback-button"));

    const modal = await screen.findByTestId("give-feedback-modal");
    const recipientSelect = await within(modal).findByTestId("give-feedback-recipient");

    // Submit empty form to trigger Zod validation errors.
    await user.click(within(modal).getByTestId("give-feedback-submit"));
    expect(await within(modal).findByTestId("give-feedback-recipient-error")).toHaveTextContent(
      "Recipient is required",
    );
    expect(await within(modal).findByTestId("give-feedback-body-error")).toHaveTextContent("Feedback is required");

    // Choose Jordan Recruit (id: 104), rating 4, and body.
    await user.selectOptions(recipientSelect, "104");
    await user.selectOptions(within(modal).getByTestId("give-feedback-rating"), "4");
    await user.type(within(modal).getByTestId("give-feedback-body"), "Excellent work pairing on the backend tests.");
    await user.click(within(modal).getByTestId("give-feedback-submit"));

    expect(await screen.findByTestId("feedback-status-message")).toHaveTextContent("Feedback submitted.");
    expect(screen.queryByTestId("give-feedback-modal")).not.toBeInTheDocument();
    expect(await screen.findByTestId("feedback-body-200")).toHaveTextContent(
      "Excellent work pairing on the backend tests.",
    );
  });

  it("allows a recruit to submit feedback to their own manager without a rating", async () => {
    const user = userEvent.setup();
    setLocation("/feedback");
    signInAs("RECRUIT");
    renderWithProviders(<FeedbackView />);

    const list = await screen.findByTestId("feedback-list");
    // Recruit only sees their own feedback (101 and 102), not Jordan's (103, 104).
    expect(within(list).getByTestId("feedback-item-101")).toBeInTheDocument();
    expect(within(list).getByTestId("feedback-item-102")).toBeInTheDocument();
    expect(within(list).queryByTestId("feedback-item-103")).not.toBeInTheDocument();

    await user.click(screen.getByTestId("give-feedback-button"));
    const modal = await screen.findByTestId("give-feedback-modal");
    const recipientSelect = within(modal).getByTestId("give-feedback-recipient");
    expect(recipientSelect).toHaveValue("2");

    await user.type(within(modal).getByTestId("give-feedback-body"), "Thank you for the clear onboarding roadmap.");
    await user.click(within(modal).getByTestId("give-feedback-submit"));

    expect(await screen.findByTestId("feedback-status-message")).toHaveTextContent("Feedback submitted.");
    expect(await screen.findByText("Thank you for the clear onboarding roadmap.")).toBeInTheDocument();
  });

  it("warns a recruit who has no assigned manager and disables submit", async () => {
    const user = userEvent.setup();
    server.use(
      http.get("*/api/v1/auth/me", () =>
        HttpResponse.json({
          id: 99,
          email: "newbie@onboarding.local",
          fullName: "New Recruit",
          role: "RECRUIT",
          managerId: null,
          managerName: null,
          startDate: null,
          active: true,
          mustChangePassword: false,
        }),
      ),
    );
    signInAs("RECRUIT");
    renderWithProviders(<FeedbackView />);

    await screen.findByTestId("give-feedback-button");
    await user.click(screen.getByTestId("give-feedback-button"));

    const modal = await screen.findByTestId("give-feedback-modal");
    expect(within(modal).getByTestId("give-feedback-no-manager")).toBeInTheDocument();
    expect(within(modal).getByTestId("give-feedback-submit")).toBeDisabled();
  });

  it("hides Give feedback for ADMIN and allows ADMIN moderation delete with confirmation", async () => {
    const user = userEvent.setup();
    setLocation("/feedback");
    signInAs("ADMIN");
    renderWithProviders(<FeedbackView />);

    const list = await screen.findByTestId("feedback-list");
    expect(screen.queryByTestId("give-feedback-button")).not.toBeInTheDocument();
    expect(within(list).getByTestId("feedback-delete-101")).toBeInTheDocument();

    // Open and cancel delete modal.
    await user.click(within(list).getByTestId("feedback-delete-101"));
    const modal = await screen.findByTestId("feedback-delete-modal");
    expect(within(modal).getByTestId("feedback-delete-message")).toHaveTextContent("Morgan Manager");
    await user.click(within(modal).getByTestId("feedback-delete-cancel"));
    expect(screen.queryByTestId("feedback-delete-modal")).not.toBeInTheDocument();
    expect(screen.getByTestId("feedback-item-101")).toBeInTheDocument();

    // Open and confirm delete.
    await user.click(screen.getByTestId("feedback-delete-101"));
    const confirmModal = await screen.findByTestId("feedback-delete-modal");
    await user.click(within(confirmModal).getByTestId("feedback-delete-confirm"));

    expect(await screen.findByTestId("feedback-status-message")).toHaveTextContent("Feedback deleted.");
    await waitFor(() => {
      expect(screen.queryByTestId("feedback-item-101")).not.toBeInTheDocument();
    });
  });

  it("shows an error inside the delete modal when deletion fails", async () => {
    const user = userEvent.setup();
    server.use(http.delete("*/api/v1/feedback/:id", () => HttpResponse.error()));
    signInAs("ADMIN");
    renderWithProviders(<FeedbackView />);

    await screen.findByTestId("feedback-list");
    await user.click(screen.getByTestId("feedback-delete-101"));
    const modal = await screen.findByTestId("feedback-delete-modal");
    await user.click(within(modal).getByTestId("feedback-delete-confirm"));

    expect(await within(modal).findByTestId("feedback-delete-error")).toHaveTextContent("Something went wrong");
  });
});
