import type { Metadata } from "next";
import { Suspense } from "react";
import { RequireAuth } from "@/components/auth";
import { TasksView } from "@/features/tasks/TasksView";

export const metadata: Metadata = { title: "Tasks" };

export default function TasksPage() {
  return (
    <RequireAuth>
      <Suspense>
        <TasksView />
      </Suspense>
    </RequireAuth>
  );
}
