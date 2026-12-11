import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { render, type RenderOptions } from "@testing-library/react";
import type { ReactElement, ReactNode } from "react";
import { AuthProvider } from "@/features/auth/AuthContext";
import { mockAccessToken } from "@/mocks/handlers/auth";
import { session } from "@/lib/auth/session";

export function renderWithProviders(ui: ReactElement, options?: RenderOptions) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const Wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={client}>
      <AuthProvider>{children}</AuthProvider>
    </QueryClientProvider>
  );
  return render(ui, { wrapper: Wrapper, ...options });
}

/** Seeded mock users (see mocks/handlers/auth.ts). */
export const MOCK_USERS = { ADMIN: 1, MANAGER: 2, RECRUIT: 3 } as const;

/** Stores tokens so AuthProvider loads the given seeded user on mount. */
export function signInAs(role: keyof typeof MOCK_USERS) {
  session.save({ accessToken: mockAccessToken(MOCK_USERS[role]), refreshToken: `test-refresh-${role}` });
}
