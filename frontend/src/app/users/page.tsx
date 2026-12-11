import type { Metadata } from "next";
import { RequireRole } from "@/components/auth";
import { FeaturePlaceholder } from "@/components/layout/FeaturePlaceholder";

export const metadata: Metadata = { title: "Users" };

export default function UsersPage() {
  return (
    <RequireRole roles={["MANAGER", "ADMIN"]}>
      <FeaturePlaceholder title="Users" description="Manage accounts and recruit assignments." testId="users-page" />
    </RequireRole>
  );
}
