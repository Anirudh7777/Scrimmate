export type SkillLevel = 'BEGINNER' | 'INTERMEDIATE' | 'ADVANCED'
export type EventSkillLevel = SkillLevel | 'ALL_WELCOME'
export type SportStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'MERGED'
export type SportCategory = 'RACQUET' | 'TEAM_BALL' | 'BAT_AND_BALL' | 'OTHER'
export type EventStatus = 'OPEN' | 'FULL' | 'CANCELLED' | 'COMPLETED'
export type GroundStatus = 'PENDING' | 'APPROVED' | 'REJECTED'
export type ParticipantStatus = 'JOINED' | 'WAITLISTED' | 'LEFT' | 'REMOVED'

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

export interface GroundSportEntry {
  sportId: number
  sportName: string | null
  courtCount: number | null
  surfaceType: string | null
  indoor: boolean | null
  notes: string | null
}

export interface Ground {
  id: number
  name: string
  description: string | null
  addressLine: string | null
  city: string | null
  region: string | null
  country: string | null
  latitude: number
  longitude: number
  distanceMetres: number | null
  hasLighting: boolean
  hasParking: boolean
  hasRestrooms: boolean
  hasWater: boolean
  isFree: boolean
  costNote: string | null
  openingHours: string | null
  photoUrls: string[]
  status: GroundStatus
  submittedByUserId: number | null
  rejectionReason: string | null
  sports: GroundSportEntry[]
}

export interface NearbyGround {
  id: number
  name: string
  distanceMetres: number
}

export interface SubmitGroundResult {
  ground: Ground
  message: string
  possibleDuplicates: NearbyGround[]
}

export interface PendingGround {
  ground: Ground
  submittedByName: string | null
  submittedAt: string
  possibleDuplicates: NearbyGround[]
}

export interface Participant {
  userId: number
  displayName: string
  avatarUrl: string | null
  status: ParticipantStatus
  position: number | null
  joinedAt: string
  isHost: boolean
  reliabilityScore: number
}

export interface SportEvent {
  id: number
  title: string
  sportId: number
  sportName: string | null
  sportFormatId: number | null
  formatName: string | null
  groundId: number
  groundName: string | null
  groundCity: string | null
  groundLatitude: number
  groundLongitude: number
  distanceMetres: number | null
  hostUserId: number
  hostName: string
  startsAt: string
  endsAt: string
  capacity: number
  minPlayers: number
  joinedCount: number
  waitlistCount: number
  spotsLeft: number
  skillLevel: EventSkillLevel
  costPerHead: string
  currency: string
  notes: string | null
  status: EventStatus
  cancelledReason: string | null
  myStatus: 'HOST' | ParticipantStatus | null
  isHost: boolean
  participants: Participant[]
  priorityMode: PriorityMode
  attendanceMarked: boolean
}

export interface JoinResult {
  status: 'JOINED' | 'WAITLISTED'
  waitlistPosition: number | null
  message: string
  event: SportEvent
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
  emailVerified: boolean
  authProvider: 'PASSWORD' | 'GOOGLE'
  reliabilityScore: number
  reliabilityBand: string
  gamesAttended: number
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

// --- Verification, OAuth, reliability -------------------------------------

export interface AuthConfig {
  googleEnabled: boolean
  googleClientId: string | null
  /** True when no SMTP is configured and links are logged instead of emailed. */
  devMailMode: boolean
  currentWaiverVersion: number
}

export interface VerificationStatus {
  verified: boolean
  message: string
  devVerificationLink: string | null
}

export type ReliabilityBand = 'Excellent' | 'Good' | 'Mixed' | 'Poor' | 'Unreliable'

export interface Reliability {
  score: number
  band: ReliabilityBand
  gamesAttended: number
  noShows: number
  lateCancels: number
  earlyCancels: number
  totalCounted: number
  explanation: string
  updatedAt: string | null
}

export interface RuleLine {
  action: string
  effect: string
  detail: string
}

export interface ScoringRules {
  startingScore: number
  startingScoreNote: string
  lateCancelHours: number
  rules: RuleLine[]
  waitlistNote: string
}

export type AttendanceValue =
  | 'PENDING' | 'ATTENDED' | 'NO_SHOW' | 'LATE_CANCEL' | 'EARLY_CANCEL' | 'EXCUSED'

export interface AttendanceRow {
  userId: number
  displayName: string
  avatarUrl: string | null
  attendance: AttendanceValue
  reliabilityScore: number
  isHost: boolean
}

export type PriorityMode = 'RELIABILITY' | 'FIRST_COME'
