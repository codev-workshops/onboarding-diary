export const DEFAULT_AFTER_LOGIN = "/dashboard";

/** Only same-app paths are allowed as `?next=` targets (prevents open redirects). */
export function safeNext(next: string | null | undefined) {
  if (!next || !next.startsWith("/") || next.startsWith("//") || next.startsWith("/login")) return DEFAULT_AFTER_LOGIN;
  return next;
}
