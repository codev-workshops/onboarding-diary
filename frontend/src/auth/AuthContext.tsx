import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { api, apiSend, setUnauthorizedHandler, TOKEN_KEY } from '../api/client'
import type { AuthResponse, Role, User } from '../api/types'

const USER_KEY = 'od.user'

export interface RegisterInput {
  email: string
  password: string
  fullName: string
  department: string
  startDate: string
}

interface AuthState {
  user: User | null
  sessionExpired: boolean
  login: (email: string, password: string) => Promise<void>
  register: (input: RegisterInput) => Promise<void>
  logout: () => void
  setUser: (user: User) => void
  hasRole: (...roles: Role[]) => boolean
}

const AuthContext = createContext<AuthState | null>(null)

function readStoredUser(): User | null {
  try {
    return localStorage.getItem(TOKEN_KEY) ? (JSON.parse(localStorage.getItem(USER_KEY) ?? 'null') as User | null) : null
  } catch {
    return null
  }
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUserState] = useState<User | null>(readStoredUser)
  const [sessionExpired, setSessionExpired] = useState(false)

  const setUser = useCallback((u: User) => {
    localStorage.setItem(USER_KEY, JSON.stringify(u))
    setUserState(u)
  }, [])

  const clear = useCallback(() => {
    localStorage.removeItem(TOKEN_KEY)
    localStorage.removeItem(USER_KEY)
    setUserState(null)
  }, [])

  const accept = useCallback(
    (res: AuthResponse) => {
      localStorage.setItem(TOKEN_KEY, res.token)
      setSessionExpired(false)
      setUser(res.user)
    },
    [setUser],
  )

  useEffect(() => {
    setUnauthorizedHandler(() => {
      clear()
      setSessionExpired(true)
    })
    return () => setUnauthorizedHandler(null)
  }, [clear])

  // Refresh the cached profile once per load (picks up manager/role changes).
  useEffect(() => {
    if (localStorage.getItem(TOKEN_KEY)) api<User>('/profile').then(setUser).catch(() => {})
  }, [setUser])

  const value = useMemo<AuthState>(
    () => ({
      user,
      sessionExpired,
      login: async (email, password) => accept(await apiSend<AuthResponse>('POST', '/auth/login', { email, password })),
      register: async (input) => accept(await apiSend<AuthResponse>('POST', '/auth/register', input)),
      logout: () => {
        clear()
        setSessionExpired(false)
      },
      setUser,
      hasRole: (...roles) => !!user && roles.includes(user.role),
    }),
    [user, sessionExpired, accept, clear, setUser],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

// eslint-disable-next-line react/only-export-components -- hook colocated with its provider
export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider')
  return ctx
}
