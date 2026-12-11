import Link from "next/link";
import { EmptyState, PageHeader, buttonClasses } from "@/components/ui";

/** Shell for pages whose feature ships in a later release; keeps navigation working end to end. */
export function FeaturePlaceholder({
  title,
  description,
  testId,
}: {
  title: string;
  description: string;
  testId: string;
}) {
  return (
    <div data-testid={testId}>
      <PageHeader title={title} description={description} />
      <EmptyState
        title="Coming soon"
        description={`${title} will be available here shortly.`}
        data-testid={`${testId}-empty`}
        action={
          <Link href="/dashboard" className={buttonClasses("secondary")} data-testid={`${testId}-dashboard-link`}>
            Back to dashboard
          </Link>
        }
      />
    </div>
  );
}
