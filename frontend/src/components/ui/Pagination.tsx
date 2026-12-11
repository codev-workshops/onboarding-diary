import { Button } from "./Button";

export type PaginationProps = {
  /** 0-based page index, as returned by the API. */
  page: number;
  size: number;
  totalElements: number;
  onPageChange: (page: number) => void;
  "data-testid"?: string;
};

export function Pagination({
  page,
  size,
  totalElements,
  onPageChange,
  "data-testid": testId = "pagination",
}: PaginationProps) {
  const totalPages = Math.max(1, Math.ceil(totalElements / Math.max(size, 1)));
  return (
    <nav aria-label="Pagination" className="mt-4 flex items-center justify-between gap-4 text-sm" data-testid={testId}>
      <Button
        variant="secondary"
        onClick={() => onPageChange(page - 1)}
        disabled={page <= 0}
        data-testid={`${testId}-prev`}
      >
        Previous
      </Button>
      <span className="text-muted" data-testid={`${testId}-status`}>
        Page {Math.min(page + 1, totalPages)} of {totalPages}
      </span>
      <Button
        variant="secondary"
        onClick={() => onPageChange(page + 1)}
        disabled={page + 1 >= totalPages}
        data-testid={`${testId}-next`}
      >
        Next
      </Button>
    </nav>
  );
}
