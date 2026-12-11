export const DEFAULT_AFTER_LOGIN = "/dashboard";

const BASE = "http://app.invalid";

/** Only same-app paths are allowed as `?next=` targets (prevents open redirects such as `/\\evil.com`). */
export function safeNext(next: string | null | undefined) {
  if (!next?.startsWith("/")) return DEFAULT_AFTER_LOGIN;
  const url = new URL(next, BASE);
  if (url.origin !== BASE || url.pathname.startsWith("/login")) return DEFAULT_AFTER_LOGIN;
  return `${url.pathname}${url.search}${url.hash}`;
}
