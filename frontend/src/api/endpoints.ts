import { api } from './client'
import type {
  AttendanceRow,
  AuthConfig,
  Ground,
  JoinResult,
  PendingGround,
  PendingSport,
  Sport,
  SportEvent,
  SportFormat,
  SubmitGroundResult,
  Reliability,
  ScoringRules,
  SubmitSportResult,
  TokenResponse,
  User,
  VerificationStatus,
  Waiver,
} from '@/types/api'

const qs = (params: Record<string, string | number | boolean | undefined | null>) => {
  const search = new URLSearchParams()
  Object.entries(params).forEach(([k, v]) => {
    if (v !== undefined && v !== null && v !== '') search.set(k, String(v))
  })
  const s = search.toString()
  return s ? `?${s}` : ''
}

export const authApi = {
  register: (body: {
    email: string
    password: string
    displayName: string
    homeCity?: string
    acceptedWaiverVersion: number
    confirmedAdult: boolean
  }) => api.post<TokenResponse>('/api/auth/register', body, { skipAuth: true }),

  login: (body: { email: string; password: string }) =>
    api.post<TokenResponse>('/api/auth/login', body, { skipAuth: true }),

  me: () => api.get<User>('/api/auth/me'),
  logout: () => api.post<void>('/api/auth/logout'),

  /** Which sign-in methods this server actually offers. */
  config: () => api.get<AuthConfig>('/api/auth/config', { skipAuth: true }),

  google: (body: { idToken: string; acceptedWaiverVersion?: number }) =>
    api.post<TokenResponse>('/api/auth/google', body, { skipAuth: true }),

  verifyEmail: (token: string) =>
    api.get<VerificationStatus>(`/api/auth/verify?token=${encodeURIComponent(token)}`, {
      skipAuth: true,
    }),

  resendVerification: () =>
    api.post<VerificationStatus>('/api/auth/resend-verification'),
}

export const reliabilityApi = {
  me: () => api.get<Reliability>('/api/reliability/me'),
  recalculate: () => api.post<Reliability>('/api/reliability/me/recalculate'),
  rules: () => api.get<ScoringRules>('/api/reliability/rules'),
}

export const waiverApi = {
  current: () => api.get<Waiver>('/api/waiver/current', { skipAuth: true }),
  accept: (version: number) => api.post<void>('/api/waiver/accept', { version }),
}

export const sportsApi = {
  list: () => api.get<Sport[]>('/api/sports'),
  popular: (lat: number, lng: number, radiusKm = 25) =>
    api.get<Sport[]>(`/api/sports/popular${qs({ lat, lng, radiusKm })}`),
  formats: (sportId: number) => api.get<SportFormat[]>(`/api/sports/${sportId}/formats`),
  submit: (body: {
    name: string
    category?: string
    defaultMinPlayers?: number
    defaultMaxPlayers?: number
    typicalDurationMinutes?: number
  }) => api.post<SubmitSportResult>('/api/sports', body),
}

export const groundsApi = {
  nearby: (lat: number, lng: number, radiusKm = 25, sportId?: number) =>
    api.get<Ground[]>(`/api/grounds${qs({ lat, lng, radiusKm, sportId })}`),
  byId: (id: number, lat?: number, lng?: number) =>
    api.get<Ground>(`/api/grounds/${id}${qs({ lat, lng })}`),
  mine: () => api.get<Ground[]>('/api/grounds/mine'),
  submit: (body: Record<string, unknown>) =>
    api.post<SubmitGroundResult>('/api/grounds', body),
}

export const eventsApi = {
  feed: (params: {
    lat: number
    lng: number
    radiusKm?: number
    sportId?: number
    formatId?: number
    skill?: string
    openOnly?: boolean
    from?: string
    to?: string
  }) => api.get<SportEvent[]>(`/api/events${qs(params)}`),

  byId: (id: number, lat?: number, lng?: number) =>
    api.get<SportEvent>(`/api/events/${id}${qs({ lat, lng })}`),

  hosting: () => api.get<SportEvent[]>('/api/events/mine'),
  joined: () => api.get<SportEvent[]>('/api/events/joined'),

  create: (body: Record<string, unknown>) => api.post<SportEvent>('/api/events', body),
  update: (id: number, body: Record<string, unknown>) =>
    api.patch<SportEvent>(`/api/events/${id}`, body),
  cancel: (id: number, reason?: string) =>
    api.post<SportEvent>(`/api/events/${id}/cancel`, { reason }),

  join: (id: number) => api.post<JoinResult>(`/api/events/${id}/join`),
  leave: (id: number) => api.delete<SportEvent>(`/api/events/${id}/leave`),
  removeParticipant: (id: number, userId: number, reason?: string) =>
    api.post<SportEvent>(`/api/events/${id}/remove-participant`, { userId, reason }),

  attendanceSheet: (id: number) => api.get<AttendanceRow[]>(`/api/events/${id}/attendance`),

  markAttendance: (id: number, entries: { userId: number; attendance: string }[]) =>
    api.post<SportEvent>(`/api/events/${id}/attendance`, { entries }),
}

export const adminApi = {
  pendingSports: () => api.get<PendingSport[]>('/api/admin/sports/pending'),
  approveSport: (id: number) => api.post<Sport>(`/api/admin/sports/${id}/approve`),
  rejectSport: (id: number, reason: string) =>
    api.post<Sport>(`/api/admin/sports/${id}/reject`, { reason }),
  mergeSport: (id: number, targetSportId: number, reason?: string) =>
    api.post<{
      mergedSportId: number
      targetSportId: number
      aliasCreated: string
      eventsRepointed: number
    }>(`/api/admin/sports/${id}/merge`, { targetSportId, reason }),

  pendingGrounds: () => api.get<PendingGround[]>('/api/admin/grounds/pending'),
  approveGround: (id: number) => api.post<Ground>(`/api/admin/grounds/${id}/approve`),
  rejectGround: (id: number, reason: string) =>
    api.post<Ground>(`/api/admin/grounds/${id}/reject`, { reason }),
}
