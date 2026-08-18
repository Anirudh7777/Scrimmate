export type SkillLevel = 'BEGINNER' | 'INTERMEDIATE' | 'ADVANCED'
export type EventSkillLevel = SkillLevel | 'ALL_WELCOME'
export type SportStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'MERGED'
export type SportCategory = 'RACQUET' | 'TEAM_BALL' | 'BAT_AND_BALL' | 'OTHER'

export interface SportFormat {
  id: number
  name: string
  playersPerSide: number | null
  totalPlayers: number
  isDefault: boolean
}

export interface Sport {
  id: number
  name: string
  slug: string
  iconKey: string | null
  category: SportCategory
  defaultMinPlayers: number
  defaultMaxPlayers: number
  typicalDurationMinutes: number
  status: SportStatus
  isSeeded: boolean
  eventCount: number
  formats: SportFormat[]
}

export interface SimilarSport {
  id: number
  name: string
  slug: string
  similarity: number
}

export interface SubmitSportResult {
  outcome: 'RESOLVED_EXISTING' | 'CREATED_PENDING'
  sport: Sport
  message: string
  possibleDuplicates: SimilarSport[]
}

export interface PendingSport {
  id: number
  name: string
  slug: string
  category: SportCategory
  defaultMinPlayers: number
  defaultMaxPlayers: number
  typicalDurationMinutes: number
  submittedByUserId: number | null
  submittedByName: string | null
  createdAt: string
  possibleDuplicates: SimilarSport[]
}

export interface User {
  id: number
  email: string
  displayName: string
  avatarUrl: string | null
  role: 'USER' | 'ADMIN'
  homeCity: string | null
  waiverVersionAccepted: number | null
  waiverAcceptedAt: string | null
  waiverUpToDate: boolean
}

export interface TokenResponse {
  accessToken: string
  refreshToken: string
  tokenType: string
  expiresInSeconds: number
  user: User
}

export interface Waiver {
  version: number
  bodyMarkdown: string
  effectiveFrom: string
}

export interface ApiError {
  timestamp: string
  status: number
  code: string
  message: string
  path: string
  fieldErrors?: Record<string, string>
}
