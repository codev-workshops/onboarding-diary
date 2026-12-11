import { vi } from "vitest";

/** Shared next/navigation mock state (wired up in setup.ts). */
export const routerMock = {
  push: vi.fn(),
  replace: vi.fn(),
  back: vi.fn(),
  forward: vi.fn(),
  refresh: vi.fn(),
  prefetch: vi.fn(),
};

export const navigationState = { pathname: "/", searchParams: new URLSearchParams() };

export function setLocation(path: string) {
  const url = new URL(path, "http://localhost:3000");
  navigationState.pathname = url.pathname;
  navigationState.searchParams = url.searchParams;
  window.history.replaceState({}, "", `${url.pathname}${url.search}`);
}

export function resetNavigation() {
  Object.values(routerMock).forEach((fn) => fn.mockReset());
  setLocation("/");
}
