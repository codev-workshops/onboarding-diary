/** Access/refresh tokens in localStorage, plus a signal for "session expired" (refresh failed). */
const ACCESS_KEY = "diary.accessToken";
const REFRESH_KEY = "diary.refreshToken";

export type SessionTokens = { accessToken: string; refreshToken: string };

const expiredListeners = new Set<() => void>();

function storage(): Storage | null {
  return typeof window === "undefined" ? null : window.localStorage;
}

export const session = {
  getAccessToken: () => storage()?.getItem(ACCESS_KEY) ?? null,
  getRefreshToken: () => storage()?.getItem(REFRESH_KEY) ?? null,
  hasTokens: () => !!(session.getAccessToken() || session.getRefreshToken()),
  save({ accessToken, refreshToken }: SessionTokens) {
    storage()?.setItem(ACCESS_KEY, accessToken);
    storage()?.setItem(REFRESH_KEY, refreshToken);
  },
  clear() {
    storage()?.removeItem(ACCESS_KEY);
    storage()?.removeItem(REFRESH_KEY);
  },
  /** Clears the tokens and notifies listeners (the auth context signs the user out). */
  expire() {
    session.clear();
    expiredListeners.forEach((listener) => listener());
  },
  onExpired(listener: () => void) {
    expiredListeners.add(listener);
    return () => {
      expiredListeners.delete(listener);
    };
  },
  /** Notifies when another tab signs in, out or refreshes (save/clear write the refresh token last). */
  onChangedInOtherTab(listener: () => void) {
    const handler = (event: StorageEvent) => {
      if (event.key === REFRESH_KEY || event.key === null) listener();
    };
    window.addEventListener("storage", handler);
    return () => window.removeEventListener("storage", handler);
  },
};
