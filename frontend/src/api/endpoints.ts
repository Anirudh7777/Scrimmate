import { api } from './client'
import type {
  PendingSport,
  Sport,
  SportFormat,
  SubmitSportResult,
  TokenResponse,
  User,
  Waiver,
} from '@/types/api'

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
}

export const waiverApi = {
  current: () => api.get<Waiver>('/api/waiver/current', { skipAuth: true }),
  accept: (version: number) => api.post<void>('/api/waiver/accept', { version }),
}

export const sportsApi = {
  list: () => api.get<Sport[]>('/api/sports'),

  popular: (lat: number, lng: number, radiusKm = 25) =>
    api.get<Sport[]>(`/api/sports/popular?lat=${lat}&lng=${lng}&radiusKm=${radiusKm}`),

  formats: (sportId: number) => api.get<SportFormat[]>(`/api/sports/${sportId}/formats`),

  submit: (body: {
    name: string
    category?: string
    defaultMinPlayers?: number
    defaultMaxPlayers?: number
    typicalDurationMinutes?: number
  }) => api.post<SubmitSportResult>('/api/sports', body),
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
}
