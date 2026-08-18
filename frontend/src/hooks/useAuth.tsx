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
import type { TokenResponse, User } from '@/types/api'

interface AuthContextValue {
  user: User | null
  loading: boolean
  isAdmin: boolean
  signIn: (email: string, password: string) => Promise<void>
  signUp: (input: {
    email: string
    password: string
    displayName: string
    homeCity?: string
    acceptedWaiverVersion: number
    confirmedAdult: boolean
  }) => Promise<void>
  signOut: () => Promise<void>
  refreshUser: () => Promise<void>
}

const AuthContext = createContext<AuthContextValue | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(null)
  const [loading, setLoading] = useState(true)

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
      signIn,
      signUp,
      signOut,
      refreshUser,
    }),
    [user, loading, signIn, signUp, signOut, refreshUser],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside <AuthProvider>')
  return ctx
}
