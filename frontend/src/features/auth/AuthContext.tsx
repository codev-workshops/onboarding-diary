"use client";

import { useQueryClient } from "@tanstack/react-query";
import { createContext, use, useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from "react";
import { apiClient } from "@/lib/api/client";
import { unwrap } from "@/lib/api/errors";
import type { components } from "@/lib/api/schema";
import { session } from "@/lib/auth/session";

export type UserProfile = components["schemas"]["UserProfile"];
export type Role = components["schemas"]["Role"];
export type LoginRequest = components["schemas"]["LoginRequest"];
export type SignupRequest = components["schemas"]["SignupRequest"];
export type AuthStatus = "loading" | "authenticated" | "unauthenticated";

export type AuthContextValue = {
  status: AuthStatus;
  user: UserProfile | null;
  /** True after an explicit sign-out (as opposed to an expired session). */
  signedOut: boolean;
  login: (body: LoginRequest) => Promise<UserProfile>;
  signup: (body: SignupRequest) => Promise<UserProfile>;
  logout: () => Promise<void>;
  /** Replaces the cached profile after the user edits it. */
  setUser: (user: UserProfile) => void;
  hasRole: (...roles: Role[]) => boolean;
};

const AuthContext = createContext<AuthContextValue | null>(null);

type State = { status: AuthStatus; user: UserProfile | null; signedOut: boolean };
const SIGNED_OUT: State = { status: "unauthenticated", user: null, signedOut: false };

async function loadCurrentUser(): Promise<UserProfile | null> {
  if (!session.hasTokens()) return null;
  try {
    const { data } = await apiClient.GET("/api/v1/auth/me");
    return data ?? null;
  } catch {
    return null;
  }
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const [state, setState] = useState<State>({ status: "loading", user: null, signedOut: false });
  const userId = useRef<number | null>(null);

  useEffect(() => {
    userId.current = state.user?.id ?? null;
  }, [state.user]);

  useEffect(() => {
    let cancelled = false;
    const unsubscribe = session.onExpired(() => {
      queryClient.clear();
      setState(SIGNED_OUT);
    });
    const sync = () =>
      loadCurrentUser().then((user) => {
        if (cancelled) return;
        // Tokens are shared across tabs, so follow an account switch made elsewhere instead of showing a stale profile.
        if ((user?.id ?? null) !== userId.current) queryClient.clear();
        setState(user ? { status: "authenticated", user, signedOut: false } : SIGNED_OUT);
      });
    const unsubscribeTabs = session.onChangedInOtherTab(sync);
    sync();
    return () => {
      cancelled = true;
      unsubscribe();
      unsubscribeTabs();
    };
  }, [queryClient]);

  const login = useCallback(async (body: LoginRequest) => {
    const auth = await unwrap(apiClient.POST("/api/v1/auth/login", { body }));
    session.save(auth);
    setState({ status: "authenticated", user: auth.user, signedOut: false });
    return auth.user;
  }, []);

  const signup = useCallback(async (body: SignupRequest) => {
    const auth = await unwrap(apiClient.POST("/api/v1/auth/signup", { body }));
    session.save(auth);
    setState({ status: "authenticated", user: auth.user, signedOut: false });
    return auth.user;
  }, []);

  const logout = useCallback(async () => {
    const refreshToken = session.getRefreshToken();
    try {
      await apiClient.POST("/api/v1/auth/logout", { body: refreshToken ? { refreshToken } : {} });
      // An expired access token makes the client refresh (rotate) mid-logout; revoke the replacement too.
      const rotated = session.getRefreshToken();
      if (rotated && rotated !== refreshToken) {
        await apiClient.POST("/api/v1/auth/logout", { body: { refreshToken: rotated } });
      }
    } catch {
      // Signing out locally must work even when the backend is unreachable.
    } finally {
      session.clear();
      queryClient.clear();
      setState({ ...SIGNED_OUT, signedOut: true });
    }
  }, [queryClient]);

  const setUser = useCallback((user: UserProfile) => setState({ status: "authenticated", user, signedOut: false }), []);

  const value = useMemo<AuthContextValue>(
    () => ({
      ...state,
      login,
      signup,
      logout,
      setUser,
      hasRole: (...roles) => !!state.user && roles.includes(state.user.role),
    }),
    [state, login, signup, logout, setUser],
  );

  return <AuthContext value={value}>{children}</AuthContext>;
}

export function useAuth(): AuthContextValue {
  const value = use(AuthContext);
  if (!value) throw new Error("useAuth must be used inside <AuthProvider>");
  return value;
}
