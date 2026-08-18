import type { ApiError, TokenResponse } from '@/types/api'

const BASE_URL = import.meta.env.VITE_API_BASE_URL ?? ''

const ACCESS_KEY = 'scrimmate.accessToken'
const REFRESH_KEY = 'scrimmate.refreshToken'

/**
 * Token storage.
 *
 * Kept behind this small module so swapping to httpOnly cookies later touches
 * one file. localStorage is a deliberate v1 tradeoff: it is XSS-readable, but
 * the alternative needs same-site cookies and a CSRF strategy, which is scope
 * this project does not need yet. Documented in the README tradeoffs section.
 */
export const tokenStore = {
  access: () => localStorage.getItem(ACCESS_KEY),
  refresh: () => localStorage.getItem(REFRESH_KEY),
  set(tokens: { accessToken: string; refreshToken: string }) {
    localStorage.setItem(ACCESS_KEY, tokens.accessToken)
    localStorage.setItem(REFRESH_KEY, tokens.refreshToken)
  },
  clear() {
    localStorage.removeItem(ACCESS_KEY)
    localStorage.removeItem(REFRESH_KEY)
  },
}

export class ApiRequestError extends Error {
  status: number
  code: string
  fieldErrors?: Record<string, string>

  constructor(payload: ApiError) {
    super(payload.message)
    this.name = 'ApiRequestError'
    this.status = payload.status
    this.code = payload.code
    this.fieldErrors = payload.fieldErrors
  }
}

interface RequestOptions extends Omit<RequestInit, 'body'> {
  body?: unknown
  skipAuth?: boolean
}

/**
 * Single-flight refresh: if several requests 401 at once we must not fire
 * several refresh calls, because refresh tokens rotate — the second call would
 * present an already-revoked token and log the user out. All callers await the
 * same in-flight promise instead.
 */
let refreshInFlight: Promise<boolean> | null = null

async function refreshAccessToken(): Promise<boolean> {
  const refreshToken = tokenStore.refresh()
  if (!refreshToken) return false

  if (!refreshInFlight) {
    refreshInFlight = (async () => {
      try {
        const res = await fetch(`${BASE_URL}/api/auth/refresh`, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ refreshToken }),
        })
        if (!res.ok) {
          tokenStore.clear()
          return false
        }
        const data = (await res.json()) as TokenResponse
        tokenStore.set(data)
        return true
      } catch {
        tokenStore.clear()
        return false
      } finally {
        refreshInFlight = null
      }
    })()
  }
  return refreshInFlight
}

export async function apiFetch<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const { body, skipAuth, headers, ...rest } = options

  const send = async (): Promise<Response> => {
    const finalHeaders: Record<string, string> = {
      Accept: 'application/json',
      ...(headers as Record<string, string>),
    }
    if (body !== undefined) finalHeaders['Content-Type'] = 'application/json'

    const token = tokenStore.access()
    if (token && !skipAuth) finalHeaders.Authorization = `Bearer ${token}`

    return fetch(`${BASE_URL}${path}`, {
      ...rest,
      headers: finalHeaders,
      body: body === undefined ? undefined : JSON.stringify(body),
    })
  }

  let response = await send()

  // One retry after a successful refresh, then give up.
  if (response.status === 401 && !skipAuth && tokenStore.refresh()) {
    const refreshed = await refreshAccessToken()
    if (refreshed) response = await send()
  }

  if (response.status === 204) return undefined as T

  const text = await response.text()
  const payload = text ? JSON.parse(text) : null

  if (!response.ok) {
    throw new ApiRequestError(
      payload ?? {
        timestamp: new Date().toISOString(),
        status: response.status,
        code: 'UNKNOWN',
        message: response.statusText || 'Request failed',
        path,
      },
    )
  }

  return payload as T
}

export const api = {
  get: <T>(path: string, opts?: RequestOptions) => apiFetch<T>(path, { ...opts, method: 'GET' }),
  post: <T>(path: string, body?: unknown, opts?: RequestOptions) =>
    apiFetch<T>(path, { ...opts, method: 'POST', body }),
  patch: <T>(path: string, body?: unknown, opts?: RequestOptions) =>
    apiFetch<T>(path, { ...opts, method: 'PATCH', body }),
  delete: <T>(path: string, opts?: RequestOptions) =>
    apiFetch<T>(path, { ...opts, method: 'DELETE' }),
}
