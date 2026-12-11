"use client";

import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { Suspense, use, type ReactNode } from "react";
import { AuthProvider } from "@/features/auth/AuthContext";

let browserQueryClient: QueryClient | undefined;

function makeQueryClient() {
  return new QueryClient({ defaultOptions: { queries: { staleTime: 30_000, retry: 1 } } });
}

function getQueryClient() {
  if (typeof window === "undefined") return makeQueryClient();
  browserQueryClient ??= makeQueryClient();
  return browserQueryClient;
}

// Started once per page load (Strict Mode re-runs effects, and MSW cannot start twice).
const mockingReady =
  process.env.NEXT_PUBLIC_API_MOCKING === "enabled" && typeof window !== "undefined"
    ? import("@/mocks/browser").then(({ worker }) => worker.start({ onUnhandledFrame: "bypass" }))
    : null;

// Server-renders children; on the client, hydration waits until the mock worker intercepts requests.
function MockingGate({ children }: { children: ReactNode }) {
  if (mockingReady) use(mockingReady);
  return children;
}

export function Providers({ children }: { children: ReactNode }) {
  return (
    <QueryClientProvider client={getQueryClient()}>
      <Suspense fallback={null}>
        <MockingGate>
          <AuthProvider>{children}</AuthProvider>
        </MockingGate>
      </Suspense>
    </QueryClientProvider>
  );
}
