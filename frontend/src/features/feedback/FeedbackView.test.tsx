import { screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { afterEach, describe, expect, it, vi } from "vitest";
import { resetFeedbackMocks } from "@/mocks/handlers/feedback";
import { server } from "@/mocks/server";
import { routerMock, setLocation } from "@/test/navigation";
import { renderWithProviders, signInAs } from "@/test/render";
import type { CreateFeedbackRequest, FeedbackItem } from "./api";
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
      anonymous: false,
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

    // Choose Riley Recruit (id: 3), rating 4, and body.
    await user.selectOptions(recipientSelect, "3");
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

  it("allows a recruit to submit anonymous feedback, sends anonymous: true, and shows Anonymous badge", async () => {
    const user = userEvent.setup();
    let capturedPayload: CreateFeedbackRequest | null = null;
    server.use(
      http.post("*/api/v1/feedback", async ({ request }) => {
        capturedPayload = (await request.json()) as CreateFeedbackRequest;
        return HttpResponse.json<FeedbackItem>(
          {
            id: 250,
            authorId: 3,
            authorName: "Riley Recruit",
            recipientId: capturedPayload.recipientId,
            recipientName: "Morgan Manager",
            direction: "RECRUIT_TO_MANAGER",
            rating: capturedPayload.rating ?? null,
            body: capturedPayload.body,
            anonymous: Boolean(capturedPayload.anonymous),
            createdAt: "2026-02-15T12:00:00Z",
          },
          { status: 201 },
        );
      }),
    );

    setLocation("/feedback");
    signInAs("RECRUIT");
    renderWithProviders(<FeedbackView />);

    await screen.findByTestId("feedback-list");
    // Recruits do not see the manager/admin anonymous summary card.
    expect(screen.queryByTestId("anonymous-feedback-summary")).not.toBeInTheDocument();

    await user.click(screen.getByTestId("give-feedback-button"));
    const modal = await screen.findByTestId("give-feedback-modal");
    const checkbox = within(modal).getByTestId("feedback-anonymous-checkbox");
    expect(checkbox).not.toBeChecked();
    expect(within(modal).getByLabelText("Submit anonymously")).toBe(checkbox);
    expect(within(modal).getByTestId("feedback-anonymous-hint")).toHaveTextContent("groups of 3 or more recruits");

    await user.click(checkbox);
    expect(checkbox).toBeChecked();
    await user.selectOptions(within(modal).getByTestId("give-feedback-rating"), "4");
    await user.type(within(modal).getByTestId("give-feedback-body"), "More pairing time in week one would help.");
    await user.click(within(modal).getByTestId("give-feedback-submit"));

    expect(await screen.findByTestId("feedback-status-message")).toHaveTextContent("Feedback submitted.");
    expect(capturedPayload).toEqual({
      recipientId: 2,
      rating: 4,
      body: "More pairing time in week one would help.",
      anonymous: true,
    });

    // Verify Anonymous badge renders on recruit's own anonymous feedback card.
    server.resetHandlers();
    resetFeedbackMocks([
      {
        id: 250,
        authorId: 3,
        authorName: "Riley Recruit",
        recipientId: 2,
        recipientName: "Morgan Manager",
        direction: "RECRUIT_TO_MANAGER",
        rating: 4,
        body: "More pairing time in week one would help.",
        anonymous: true,
        createdAt: "2026-02-15T12:00:00Z",
      },
    ]);
    renderWithProviders(<FeedbackView />);

    const anonCard = await screen.findByTestId("feedback-item-250");
    expect(within(anonCard).getByTestId("feedback-anonymous-badge")).toHaveTextContent("Anonymous");
  });

  it("hides anonymous checkbox for MANAGER and shows suppressed summary when cohort < 3", async () => {
    const user = userEvent.setup();
    setLocation("/feedback");
    signInAs("MANAGER");
    renderWithProviders(<FeedbackView />);

    const summary = await screen.findByTestId("anonymous-feedback-summary");
    expect(await within(summary).findByTestId("anonymous-summary-suppressed")).toHaveTextContent(
      "groups of 3 or more recruits (currently 2)",
    );
    expect(within(summary).queryByTestId("anonymous-comment-item")).not.toBeInTheDocument();

    await user.click(screen.getByTestId("give-feedback-button"));
    const modal = await screen.findByTestId("give-feedback-modal");
    await within(modal).findByTestId("give-feedback-recipient");
    expect(within(modal).queryByTestId("feedback-anonymous-checkbox")).not.toBeInTheDocument();
  });

  it("renders eligible anonymous summary for MANAGER when cohort >= 3 without author names or timestamps", async () => {
    resetFeedbackMocks(
      [
        {
          id: 401,
          authorId: 3,
          authorName: "Riley Recruit",
          recipientId: 2,
          recipientName: "Morgan Manager",
          direction: "RECRUIT_TO_MANAGER",
          rating: 5,
          body: "Standups are crisp and well-structured.",
          anonymous: true,
          createdAt: "2026-02-11T10:00:00Z",
        },
        {
          id: 402,
          authorId: 104,
          authorName: "Jordan Recruit",
          recipientId: 2,
          recipientName: "Morgan Manager",
          direction: "RECRUIT_TO_MANAGER",
          rating: 4,
          body: "Architecture walkthroughs in week one would be great.",
          anonymous: true,
          createdAt: "2026-02-12T15:30:00Z",
        },
      ],
      { cohortSize: 3 },
    );

    setLocation("/feedback");
    signInAs("MANAGER");
    renderWithProviders(<FeedbackView />);

    const summary = await screen.findByTestId("anonymous-feedback-summary");
    expect(await within(summary).findByTestId("anonymous-summary-cohort-size")).toHaveTextContent("3");
    expect(within(summary).getByTestId("anonymous-summary-count")).toHaveTextContent("2");
    expect(within(summary).getByTestId("anonymous-summary-rating")).toHaveTextContent("4.5 / 5");

    const commentItems = within(summary).getAllByTestId("anonymous-comment-item");
    expect(commentItems).toHaveLength(2);
    expect(commentItems[0]).toHaveTextContent("Standups are crisp and well-structured.");
    expect(commentItems[1]).toHaveTextContent("Architecture walkthroughs in week one would be great.");
    expect(summary).not.toHaveTextContent("Riley Recruit");
    expect(summary).not.toHaveTextContent("Jordan Recruit");
    expect(summary).not.toHaveTextContent("2026-02-11");
  });

  it("highlights and scrolls to matching feedback card when ?highlight=<id> is present", async () => {
    const scrollSpy = vi.fn();
    const originalScrollIntoView = Element.prototype.scrollIntoView;
    Element.prototype.scrollIntoView = scrollSpy;

    try {
      setLocation("/feedback?highlight=102");
      signInAs("MANAGER");
      renderWithProviders(<FeedbackView />);

      const highlightedCard = await screen.findByTestId("feedback-item-102");
      expect(highlightedCard).toHaveAttribute("data-highlighted", "true");
      expect(screen.getByTestId("feedback-item-101")).not.toHaveAttribute("data-highlighted");
      await waitFor(() => {
        expect(scrollSpy).toHaveBeenCalledWith({ behavior: "smooth", block: "center" });
      });
    } finally {
      Element.prototype.scrollIntoView = originalScrollIntoView;
    }
  });
});
