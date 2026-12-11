import type { Metadata } from "next";
import { Suspense } from "react";
import { RequireAuth } from "@/components/auth";
import { SearchPageView } from "@/features/search/SearchPageView";

export const metadata: Metadata = { title: "Search" };

export default function SearchPage() {
  return (
    <RequireAuth>
      <Suspense>
        <SearchPageView />
      </Suspense>
    </RequireAuth>
  );
}
