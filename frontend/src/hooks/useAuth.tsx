import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react'
import { authApi } from '@/api/endpoints'
import { tokenStore } from '@/api/client'
import type { AuthConfig, TokenResponse, User } from '@/types/api'

interface AuthContextValue {
  user: User | null
  loading: boolean
  isAdmin: boolean
  /**
   * What this server offers — whether Google sign-in is configured, and
   * whether mail is being logged rather than sent. Fetched once and shared, so
   * the login page and the verification banner agree.
   */
  authConfig: AuthConfig | null
  signIn: (email: string, password: string) => Promise<void>
  signUp: (input: {
    email: string
    password: string
    displayName: string
    homeCity?: string
    acceptedWaiverVersion: number
    confirmedAdult: boolean
  }) => Promise<void>
  signInWithGoogle: (idToken: string, acceptedWaiverVersion?: number) => Promise<void>
  signOut: () => Promise<void>
  refreshUser: () => Promise<void>
}

const AuthContext = createContext<AuthContextValue | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(null)
  const [loading, setLoading] = useState(true)
  const [authConfig, setAuthConfig] = useState<AuthConfig | null>(null)

  const applyTokens = useCallback((res: TokenResponse) => {
    tokenStore.set(res)
    setUser(res.user)
  }, [])

  const refreshUser = useCallback(async () => {
    if (!tokenStore.access()) {
      setUser(null)
      return
    }
    try {
      setUser(await authApi.me())
    } catch {
      // Token expired or revoked and refresh failed — treat as signed out.
      tokenStore.clear()
      setUser(null)
    }
  }, [])

  // Restore the session on first load so a refresh doesn't sign you out.
  useEffect(() => {
    refreshUser().finally(() => setLoading(false))
  }, [refreshUser])

  // Server capabilities. A failure here is non-fatal — the app falls back to
  // email/password only rather than refusing to render.
  useEffect(() => {
    authApi.config().then(setAuthConfig).catch(() => setAuthConfig(null))
  }, [])

  const signIn = useCallback(
    async (email: string, password: string) => {
      applyTokens(await authApi.login({ email, password }))
    },
    [applyTokens],
  )

  const signUp = useCallback<AuthContextValue['signUp']>(
    async (input) => {
      applyTokens(await authApi.register(input))
    },
    [applyTokens],
  )

  const signInWithGoogle = useCallback(
    async (idToken: string, acceptedWaiverVersion?: number) => {
      applyTokens(await authApi.google({ idToken, acceptedWaiverVersion }))
    },
    [applyTokens],
  )

  const signOut = useCallback(async () => {
    try {
      await authApi.logout()
    } catch {
      // Revoking server-side is best-effort; clearing locally is what matters.
    }
    tokenStore.clear()
    setUser(null)
  }, [])

  const value = useMemo<AuthContextValue>(
    () => ({
      user,
      loading,
      isAdmin: user?.role === 'ADMIN',
      authConfig,
      signIn,
      signUp,
      signInWithGoogle,
      signOut,
      refreshUser,
    }),
    [user, loading, authConfig, signIn, signUp, signInWithGoogle, signOut, refreshUser],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside <AuthProvider>')
  return ctx
}
