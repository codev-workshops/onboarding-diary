import type { ReactNode } from "react";

export function EmptyState({
  title,
  description,
  action,
  "data-testid": testId,
}: {
  title: string;
  description?: ReactNode;
  action?: ReactNode;
  "data-testid"?: string;
}) {
  return (
    <div
      className="rounded-card border-border bg-surface flex flex-col items-center gap-2 border border-dashed px-6 py-12 text-center"
      data-testid={testId}
    >
      <h2 className="text-lg font-semibold">{title}</h2>
      {description ? <p className="text-muted max-w-md text-sm">{description}</p> : null}
      {action ? <div className="mt-4">{action}</div> : null}
    </div>
  );
}
