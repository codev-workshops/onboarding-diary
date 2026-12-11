"use client";

import { useQuery } from "@tanstack/react-query";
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
  Spinner,
  Tabs,
  type BadgeTone,
  type TabItem,
} from "@/components/ui";
import { useAuth } from "@/features/auth/useAuth";
import { errorMessage } from "@/lib/api/errors";
import { AnonymousSummaryCard } from "./AnonymousSummaryCard";
import { listFeedback, type FeedbackDirection, type FeedbackItem } from "./api";
import { DeleteFeedbackModal } from "./DeleteFeedbackModal";
import { GiveFeedbackModal } from "./GiveFeedbackModal";

type DirectionFilter = "ALL" | FeedbackDirection;

const PAGE_SIZE = 10;

const DIRECTION_TABS: { id: DirectionFilter; label: string }[] = [
  { id: "ALL", label: "All feedback" },
  { id: "MANAGER_TO_RECRUIT", label: "Manager to recruit" },
  { id: "RECRUIT_TO_MANAGER", label: "Recruit to manager" },
];

const DIRECTION_BADGE: Record<FeedbackDirection, { label: string; tone: BadgeTone }> = {
  MANAGER_TO_RECRUIT: { label: "Manager → Recruit", tone: "info" },
  RECRUIT_TO_MANAGER: { label: "Recruit → Manager", tone: "success" },
};

function parseDirection(value: string | null): DirectionFilter {
  if (value === "MANAGER_TO_RECRUIT" || value === "RECRUIT_TO_MANAGER") return value;
  return "ALL";
}

function parsePage(value: string | null): number {
  const parsed = Number(value);
  return Number.isInteger(parsed) && parsed >= 0 ? parsed : 0;
}

function parseHighlightId(value: string | null): number | null {
  if (!value || !/^\d+$/.test(value)) return null;
  const parsed = Number(value);
  return Number.isInteger(parsed) && parsed > 0 ? parsed : null;
}

function formatTimestamp(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return iso;
  return new Intl.DateTimeFormat("en-US", { dateStyle: "medium", timeStyle: "short" }).format(date);
}

function RatingBadge({ id, rating }: { id: number; rating: number }) {
  const filled = "★".repeat(rating);
  const empty = "☆".repeat(5 - rating);
  return (
    <Badge tone="warning" aria-label={`Rated ${rating} out of 5`} data-testid={`feedback-rating-${id}`}>
      <span aria-hidden="true" className="mr-1 tracking-tight">
        {filled}
        {empty}
      </span>
      <span>{rating}/5</span>
    </Badge>
  );
}

export function FeedbackView() {
  const { user } = useAuth();
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();

  const searchKey = searchParams.toString();
  const [filterState, setFilterState] = useState(() => ({
    searchKey,
    direction: parseDirection(searchParams.get("direction")),
    page: parsePage(searchParams.get("page")),
  }));

  if (filterState.searchKey !== searchKey) {
    setFilterState({
      searchKey,
      direction: parseDirection(searchParams.get("direction")),
      page: parsePage(searchParams.get("page")),
    });
  }

  const { direction, page } = filterState;
  const highlightId = parseHighlightId(searchParams.get("highlight"));
  const [giveModalOpen, setGiveModalOpen] = useState(false);
  const [deleteTarget, setDeleteTarget] = useState<FeedbackItem | null>(null);
  const [statusMessage, setStatusMessage] = useState<string | null>(null);
  const closeGiveModal = useCallback(() => setGiveModalOpen(false), []);
  const closeDeleteModal = useCallback(() => setDeleteTarget(null), []);

  const feedbackQuery = useQuery({
    queryKey: ["feedback", { direction, page, size: PAGE_SIZE }],
    queryFn: () =>
      listFeedback({
        direction: direction === "ALL" ? undefined : direction,
        page,
        size: PAGE_SIZE,
        sort: "createdAt,desc",
      }),
    enabled: Boolean(user),
  });

  useEffect(() => {
    if (highlightId === null || !feedbackQuery.data) return;
    const exists = feedbackQuery.data.items.some((item) => item.id === highlightId);
    if (!exists) return;
    const element = document.querySelector(`[data-testid="feedback-item-${highlightId}"]`);
    if (element && typeof element.scrollIntoView === "function") {
      element.scrollIntoView({ behavior: "smooth", block: "center" });
    }
  }, [feedbackQuery.data, highlightId]);

  if (!user) return null;

  const canGiveFeedback = user.role === "MANAGER" || user.role === "RECRUIT";
  const canDeleteFeedback = user.role === "ADMIN";
  const canViewAnonymousSummary = user.role === "MANAGER" || user.role === "ADMIN";

  function updateUrl(nextDirection: DirectionFilter, nextPage: number) {
    const params = new URLSearchParams(searchParams.toString());
    if (nextDirection === "ALL") params.delete("direction");
    else params.set("direction", nextDirection);
    if (nextPage <= 0) params.delete("page");
    else params.set("page", String(nextPage));
    const query = params.toString();
    router.replace(query ? `${pathname}?${query}` : pathname, { scroll: false });
  }

  function handleDirectionChange(next: string) {
    const nextDirection = parseDirection(next);
    setFilterState({ searchKey, direction: nextDirection, page: 0 });
    updateUrl(nextDirection, 0);
  }

  function handlePageChange(nextPage: number) {
    setFilterState({ searchKey, direction, page: nextPage });
    updateUrl(direction, nextPage);
  }

  function handleCreated() {
    setStatusMessage("Feedback submitted.");
    if (page !== 0) {
      setFilterState({ searchKey, direction, page: 0 });
      updateUrl(direction, 0);
    }
  }

  function handleDeleted() {
    setStatusMessage("Feedback deleted.");
    const currentCount = feedbackQuery.data?.items.length ?? 0;
    if (currentCount <= 1 && page > 0) {
      const nextPage = page - 1;
      setFilterState({ searchKey, direction, page: nextPage });
      updateUrl(direction, nextPage);
    }
  }

  const listContent = (() => {
    if (feedbackQuery.isLoading) {
      return (
        <div className="flex justify-center py-12">
          <Spinner label="Loading feedback…" showLabel data-testid="feedback-loading" />
        </div>
      );
    }

    if (feedbackQuery.isError) {
      return (
        <Alert tone="danger" title="Could not load feedback" data-testid="feedback-error">
          <div className="flex flex-col gap-3">
            <span>{errorMessage(feedbackQuery.error)}</span>
            <Button
              variant="secondary"
              className="self-start"
              onClick={() => feedbackQuery.refetch()}
              data-testid="feedback-retry"
            >
              Retry
            </Button>
          </div>
        </Alert>
      );
    }

    const data = feedbackQuery.data;
    if (!data || data.items.length === 0) {
      return (
        <EmptyState
          title="No feedback found"
          description={
            direction === "ALL"
              ? canGiveFeedback
                ? "Feedback shared between recruits and managers will appear here."
                : "No feedback entries have been submitted yet."
              : "No feedback matches this direction filter."
          }
          action={
            direction !== "ALL" ? (
              <Button
                variant="secondary"
                onClick={() => handleDirectionChange("ALL")}
                data-testid="feedback-clear-filter"
              >
                Show all feedback
              </Button>
            ) : canGiveFeedback ? (
              <Button onClick={() => setGiveModalOpen(true)} data-testid="feedback-empty-give-button">
                Give feedback
              </Button>
            ) : undefined
          }
          data-testid="feedback-empty"
        />
      );
    }

    return (
      <>
        <ul className="flex flex-col gap-4" data-testid="feedback-list">
          {data.items.map((item) => {
            const badge = DIRECTION_BADGE[item.direction];
            const isHighlighted = highlightId === item.id;
            return (
              <li key={item.id}>
                <Card
                  className={isHighlighted ? "border-primary ring-primary ring-2" : ""}
                  data-highlighted={isHighlighted ? "true" : undefined}
                  data-testid={`feedback-item-${item.id}`}
                >
                  <div className="flex flex-col gap-3">
                    <div className="flex flex-wrap items-start justify-between gap-2">
                      <div className="flex flex-wrap items-center gap-2">
                        <Badge tone={badge.tone} data-testid={`feedback-direction-${item.id}`}>
                          {badge.label}
                        </Badge>
                        {item.anonymous ? (
                          <Badge tone="neutral" data-testid="feedback-anonymous-badge">
                            Anonymous
                          </Badge>
                        ) : null}
                        {item.rating !== null ? <RatingBadge id={item.id} rating={item.rating} /> : null}
                      </div>
                      <div className="flex items-center gap-3">
                        <time
                          dateTime={item.createdAt}
                          className="text-muted text-xs"
                          data-testid={`feedback-timestamp-${item.id}`}
                        >
                          {formatTimestamp(item.createdAt)}
                        </time>
                        {canDeleteFeedback ? (
                          <Button
                            variant="danger"
                            className="px-3 py-1 text-xs"
                            onClick={() => setDeleteTarget(item)}
                            data-testid={`feedback-delete-${item.id}`}
                          >
                            Delete
                          </Button>
                        ) : null}
                      </div>
                    </div>

                    <p className="text-muted text-sm" data-testid={`feedback-participants-${item.id}`}>
                      From{" "}
                      <span className="text-foreground font-medium" data-testid={`feedback-author-${item.id}`}>
                        {item.authorName}
                      </span>{" "}
                      to{" "}
                      <span className="text-foreground font-medium" data-testid={`feedback-recipient-${item.id}`}>
                        {item.recipientName}
                      </span>
                    </p>

                    <p className="text-sm whitespace-pre-wrap" data-testid={`feedback-body-${item.id}`}>
                      {item.body}
                    </p>
                  </div>
                </Card>
              </li>
            );
          })}
        </ul>

        <Pagination
          page={data.page}
          size={data.size}
          totalElements={data.totalElements}
          onPageChange={handlePageChange}
          data-testid="feedback-pagination"
        />
      </>
    );
  })();

  const tabs: TabItem[] = DIRECTION_TABS.map((tab) => ({
    id: tab.id,
    label: tab.label,
    content: listContent,
  }));

  return (
    <div data-testid="feedback-page">
      <PageHeader
        title="Feedback"
        description={
          canDeleteFeedback
            ? "Review and moderate feedback exchanged between managers and recruits."
            : "Exchange constructive feedback between recruits and managers."
        }
        actions={
          canGiveFeedback ? (
            <Button onClick={() => setGiveModalOpen(true)} data-testid="give-feedback-button">
              Give feedback
            </Button>
          ) : undefined
        }
      />

      {statusMessage ? (
        <Alert tone="success" className="mb-4" data-testid="feedback-status-message">
          {statusMessage}
        </Alert>
      ) : null}

      {canViewAnonymousSummary ? <AnonymousSummaryCard /> : null}

      <Tabs
        label="Filter feedback by direction"
        tabs={tabs}
        value={direction}
        onChange={handleDirectionChange}
        data-testid="feedback-direction-tabs"
      />

      {canGiveFeedback ? (
        <GiveFeedbackModal open={giveModalOpen} user={user} onClose={closeGiveModal} onCreated={handleCreated} />
      ) : null}

      {canDeleteFeedback ? (
        <DeleteFeedbackModal item={deleteTarget} onClose={closeDeleteModal} onDeleted={handleDeleted} />
      ) : null}
    </div>
  );
}
