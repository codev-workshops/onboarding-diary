import type { Metadata } from "next";
import { Suspense } from "react";
import { RequireAuth } from "@/components/auth";
import { NotesView } from "@/features/notes/NotesView";

export const metadata: Metadata = { title: "Notes" };

export default function NotesPage() {
  return (
    <RequireAuth>
      <Suspense>
        <NotesView />
      </Suspense>
    </RequireAuth>
  );
}
