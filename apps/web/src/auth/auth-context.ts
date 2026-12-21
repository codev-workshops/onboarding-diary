import type { LoginRequest, PublicUser, SignupRequest } from '@onboarding-diary/shared';
import { createContext, useContext } from 'react';

export type AuthState =
  | { status: 'loading' }
  | { status: 'authenticated'; user: PublicUser }
  /** `loggedOut` distinguishes an explicit logout (no `?next=`) from an expired session. */
  | { status: 'anonymous'; loggedOut?: boolean };

export interface AuthContextValue {
  state: AuthState;
  login(body: LoginRequest): Promise<void>;
  signup(body: SignupRequest): Promise<void>;
  logout(): Promise<void>;
  setUser(user: PublicUser): void;
}

export const AuthContext = createContext<AuthContextValue | null>(null);

export function useAuth(): AuthContextValue {
  const value = useContext(AuthContext);
  if (!value) throw new Error('useAuth must be used inside <AuthProvider>');
  return value;
}

/** For components rendered only behind `RequireAuth`. */
export function useCurrentUser(): PublicUser {
  const { state } = useAuth();
  if (state.status !== 'authenticated') throw new Error('No authenticated user');
  return state.user;
}
