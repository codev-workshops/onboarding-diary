import "@testing-library/jest-dom/vitest";
import { cleanup } from "@testing-library/react";
import { afterAll, afterEach, beforeAll, vi } from "vitest";
import { resetAuthMocks } from "@/mocks/handlers/auth";
import { server } from "@/mocks/server";
import { resetNavigation } from "./navigation";

vi.mock("next/navigation", async () => {
  const { routerMock, navigationState } = await import("./navigation");
  return {
    useRouter: () => routerMock,
    usePathname: () => navigationState.pathname,
    useSearchParams: () => navigationState.searchParams,
  };
});

beforeAll(() => server.listen({ onUnhandledFrame: "error" }));
afterEach(() => {
  cleanup();
  server.resetHandlers();
  resetAuthMocks();
  resetNavigation();
  window.localStorage.clear();
});
afterAll(() => server.close());
