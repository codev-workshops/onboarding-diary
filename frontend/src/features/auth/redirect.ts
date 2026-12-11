export const DEFAULT_AFTER_LOGIN = "/dashboard";

const BASE = "http://app.invalid";

/** Only same-app paths are allowed as `?next=` targets (prevents open redirects such as `/\\evil.com`). */
export function safeNext(next: string | null | undefined) {
  if (!next?.startsWith("/")) return DEFAULT_AFTER_LOGIN;
  const url = new URL(next, BASE);
  // Dot segments can normalise to a protocol-relative path (`/.//evil.com` -> `//evil.com`), so check the result.
  if (url.origin !== BASE || url.pathname.startsWith("//") || url.pathname.startsWith("/login")) {
    return DEFAULT_AFTER_LOGIN;
  }
  return `${url.pathname}${url.search}${url.hash}`;
}
