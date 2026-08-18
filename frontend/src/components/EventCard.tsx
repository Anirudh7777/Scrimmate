import { Link } from 'react-router-dom'
import { format, formatDistanceToNowStrict, isToday, isTomorrow } from 'date-fns'
import type { SportEvent } from '@/types/api'

const SPORT_EMOJI: Record<string, string> = {
  Badminton: '🏸',
  Cricket: '🏏',
  Football: '⚽',
  Basketball: '🏀',
  Tennis: '🎾',
  Pickleball: '🥒',
}

export function whenLabel(iso: string) {
  const date = new Date(iso)
  const time = format(date, 'h:mm a')
  if (isToday(date)) return `Today, ${time}`
  if (isTomorrow(date)) return `Tomorrow, ${time}`
  return format(date, 'EEE d MMM, h:mm a')
}

export function distanceLabel(metres: number | null) {
  if (metres === null || metres === undefined) return null
  if (metres < 1000) return `${Math.round(metres)} m away`
  return `${(metres / 1000).toFixed(1)} km away`
}

export function EventCard({ event }: { event: SportEvent }) {
  const emoji = event.sportName ? (SPORT_EMOJI[event.sportName] ?? '🏅') : '🏅'
  const isFull = event.spotsLeft === 0
  const cancelled = event.status === 'CANCELLED'
  const startsIn = formatDistanceToNowStrict(new Date(event.startsAt))

  return (
    <Link
      to={`/events/${event.id}`}
      className="card block transition-shadow hover:shadow-md focus:shadow-md"
    >
      <div className="flex items-start gap-3">
        <span aria-hidden className="text-2xl">
          {emoji}
        </span>

        <div className="min-w-0 flex-1">
          <div className="flex items-start justify-between gap-2">
            <h3 className="truncate font-semibold text-slate-900">{event.title}</h3>
            {cancelled ? (
              <span className="shrink-0 rounded-full bg-red-100 px-2 py-0.5 text-xs font-medium text-red-700">
                Cancelled
              </span>
            ) : isFull ? (
              <span className="shrink-0 rounded-full bg-amber-100 px-2 py-0.5 text-xs font-medium text-amber-800">
                Waitlist
              </span>
            ) : (
              <span className="shrink-0 rounded-full bg-brand-100 px-2 py-0.5 text-xs font-medium text-brand-800">
                {event.spotsLeft} {event.spotsLeft === 1 ? 'spot' : 'spots'}
              </span>
            )}
          </div>

          <p className="mt-0.5 text-sm text-slate-600">
            {event.sportName}
            {event.formatName && <span className="text-slate-400"> · {event.formatName}</span>}
          </p>

          <p className="mt-1.5 text-sm font-medium text-slate-700">{whenLabel(event.startsAt)}</p>

          <p className="mt-0.5 truncate text-sm text-slate-500">
            {event.groundName}
            {event.distanceMetres !== null && (
              <span className="text-slate-400"> · {distanceLabel(event.distanceMetres)}</span>
            )}
          </p>

          <div className="mt-2 flex flex-wrap items-center gap-2 text-xs">
            <span className="rounded bg-slate-100 px-1.5 py-0.5 text-slate-600">
              {event.joinedCount}/{event.capacity} players
            </span>
            {event.skillLevel !== 'ALL_WELCOME' && (
              <span className="rounded bg-slate-100 px-1.5 py-0.5 text-slate-600">
                {event.skillLevel.toLowerCase()}
              </span>
            )}
            {Number(event.costPerHead) > 0 ? (
              <span className="rounded bg-slate-100 px-1.5 py-0.5 text-slate-600">
                {event.currency} {Number(event.costPerHead).toFixed(2)}/head
              </span>
            ) : (
              <span className="rounded bg-slate-100 px-1.5 py-0.5 text-slate-600">Free</span>
            )}
            {event.myStatus && (
              <span
                className={`rounded px-1.5 py-0.5 font-medium ${
                  event.myStatus === 'HOST'
                    ? 'bg-brand-100 text-brand-800'
                    : event.myStatus === 'JOINED'
                      ? 'bg-brand-100 text-brand-800'
                      : 'bg-amber-100 text-amber-800'
                }`}
              >
                {event.myStatus === 'HOST'
                  ? "You're hosting"
                  : event.myStatus === 'JOINED'
                    ? "You're in"
                    : 'Waitlisted'}
              </span>
            )}
            {!cancelled && <span className="text-slate-400">starts in {startsIn}</span>}
          </div>
        </div>
      </div>
    </Link>
  )
}
