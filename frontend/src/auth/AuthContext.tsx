import React, { createContext, useCallback, useContext, useEffect, useState } from 'react';
import { apiClient, getStoredToken, registerUnauthorizedHandler, setStoredToken } from '../api/client';
import type { UserProfile } from '../api/types';

interface AuthContextValue {
  user: UserProfile | null;
  token: string | null;
  isLoading: boolean;
  setSession: (token: string, user: UserProfile) => void;
  clearSession: () => void;
  refreshProfile: () => Promise<void>;
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

export function AuthProvider({
  children,
  initialUser = null,
  initialToken,
}: {
  children: React.ReactNode;
  initialUser?: UserProfile | null;
  initialToken?: string | null;
}) {
  const [token, setToken] = useState<string | null>(() =>
    initialToken !== undefined ? initialToken : getStoredToken(),
  );
  const [user, setUser] = useState<UserProfile | null>(initialUser);
  const [isLoading, setIsLoading] = useState<boolean>(() => Boolean(token && !initialUser));

  const clearSession = useCallback(() => {
    setStoredToken(null);
    setToken(null);
    setUser(null);
  }, []);

  const setSession = useCallback((nextToken: string, nextUser: UserProfile) => {
    setStoredToken(nextToken);
    setToken(nextToken);
    setUser(nextUser);
  }, []);

  const refreshProfile = useCallback(async () => {
    const activeToken = getStoredToken();
    if (!activeToken) {
      setUser(null);
      setIsLoading(false);
      return;
    }
    try {
      const res = await apiClient.get<UserProfile>('/api/account/me');
      setUser(res.data);
    } catch {
      clearSession();
    } finally {
      setIsLoading(false);
    }
  }, [clearSession]);

  useEffect(() => {
    registerUnauthorizedHandler(clearSession);
  }, [clearSession]);

  useEffect(() => {
    const onStorage = (event: StorageEvent) => {
      if (event.key !== 'onboarding_diary_jwt') {
        return;
      }
      if (!event.newValue) {
        setToken(null);
        setUser(null);
        return;
      }
      setToken(event.newValue);
      setIsLoading(true);
      void refreshProfile();
    };
    window.addEventListener('storage', onStorage);
    return () => window.removeEventListener('storage', onStorage);
  }, [refreshProfile]);

  useEffect(() => {
    if (token && !user) {
      void refreshProfile();
    } else {
      setIsLoading(false);
    }
  }, [token, user, refreshProfile]);

  return (
    <AuthContext.Provider value={{ user, token, isLoading, setSession, clearSession, refreshProfile }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth(): AuthContextValue {
  const ctx = useContext(AuthContext);
  if (!ctx) {
    throw new Error('useAuth must be used within AuthProvider');
  }
  return ctx;
}
