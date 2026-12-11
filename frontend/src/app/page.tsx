import { PageHeader } from "@/components/ui";
import { ApiStatusCard } from "@/features/health/ApiStatusCard";

export default function HomePage() {
  return (
    <>
      <PageHeader
        title="Welcome to Onboarding Diary"
        description="A place for new recruits to document their onboarding journey."
      />
      <ApiStatusCard />
    </>
  );
}
