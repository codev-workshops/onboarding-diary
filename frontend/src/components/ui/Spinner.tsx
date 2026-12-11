export function Spinner({
  label = "Loading…",
  showLabel = false,
  "data-testid": testId,
}: {
  label?: string;
  showLabel?: boolean;
  "data-testid"?: string;
}) {
  return (
    <span role="status" className="text-muted inline-flex items-center gap-2 text-sm" data-testid={testId}>
      <span
        aria-hidden="true"
        className="border-primary size-5 animate-spin rounded-full border-2 border-t-transparent"
      />
      <span className={showLabel ? undefined : "sr-only"}>{label}</span>
    </span>
  );
}
