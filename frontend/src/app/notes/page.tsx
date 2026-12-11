import type { Metadata } from "next";
import { RequireAuth } from "@/components/auth";
import { FeaturePlaceholder } from "@/components/layout/FeaturePlaceholder";

export const metadata: Metadata = { title: "Notes" };

export default function NotesPage() {
  return (
    <RequireAuth>
      <FeaturePlaceholder title="Notes" description="Your daily diary notes." testId="notes-page" />
    </RequireAuth>
  );
}
