"use client";

import { EmptyState, PageHeader } from "@/components/ui";
import { useAuth } from "@/features/auth/AuthContext";
import { ApiStatusCard } from "@/features/health/ApiStatusCard";

const ROLE_DESCRIPTIONS = {
  RECRUIT: "Track your onboarding tasks, issues, feedback and notes.",
  MANAGER: "Follow how your recruits are progressing.",
  ADMIN: "Oversee onboarding across the organisation.",
} as const;

export function DashboardView() {
  const { user } = useAuth();
  if (!user) return null;
  return (
    <>
      <PageHeader title={`Welcome, ${user.fullName}`} description={ROLE_DESCRIPTIONS[user.role]} />
      <div className="flex flex-col gap-6">
        <ApiStatusCard />
        <EmptyState
          title="Your dashboard is on its way"
          description="Task, issue and feedback summaries will appear here as those features are released."
          data-testid="dashboard-empty"
        />
      </div>
    </>
  );
}
