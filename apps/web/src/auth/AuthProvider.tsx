import type { LoginRequest, PublicUser, SignupRequest } from '@onboarding-diary/shared';
import { useQueryClient } from '@tanstack/react-query';
import { type ReactNode, useCallback, useEffect, useMemo, useState } from 'react';
import * as api from '../lib/api';
import { type AuthContextValue, type AuthState, AuthContext } from './auth-context';

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const [state, setState] = useState<AuthState>({ status: 'loading' });

  useEffect(() => {
    let active = true;
    api
      .restoreSession()
      .catch(() => null)
      .then((user) => {
        if (active) setState(user ? { status: 'authenticated', user } : { status: 'anonymous' });
      });
    return () => {
      active = false;
    };
  }, []);

  useEffect(
    () =>
      api.onSessionExpired(() => {
        queryClient.clear();
        setState({ status: 'anonymous' });
      }),
    [queryClient],
  );

  const login = useCallback(async (body: LoginRequest) => {
    setState({ status: 'authenticated', user: await api.login(body) });
  }, []);

  const signup = useCallback(async (body: SignupRequest) => {
    setState({ status: 'authenticated', user: await api.signup(body) });
  }, []);

  const logout = useCallback(async () => {
    try {
      await api.logout();
    } finally {
      queryClient.clear();
      setState({ status: 'anonymous', loggedOut: true });
    }
  }, [queryClient]);

  const setUser = useCallback((user: PublicUser) => {
    setState({ status: 'authenticated', user });
  }, []);

  const value = useMemo<AuthContextValue>(
    () => ({ state, login, signup, logout, setUser }),
    [state, login, signup, logout, setUser],
  );
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
