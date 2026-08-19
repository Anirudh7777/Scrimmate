import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { format } from 'date-fns'
import { eventsApi } from '@/api/endpoints'
import { ApiRequestError } from '@/api/client'
import { useAuth } from '@/hooks/useAuth'
import { MapView } from '@/components/MapView'
import { distanceLabel } from '@/components/EventCard'
import { AttendanceSheet } from '@/components/AttendanceSheet'
import { ReliabilityBadge } from '@/components/ReliabilityBadge'

export function EventDetailPage() {
  const { id } = useParams<{ id: string }>()
  const eventId = Number(id)
  const { user } = useAuth()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [banner, setBanner] = useState<{ kind: 'ok' | 'warn' | 'err'; text: string } | null>(null)
  const [showCancel, setShowCancel] = useState(false)
  const [cancelReason, setCancelReason] = useState('')

  const { data: event, isLoading } = useQuery({
    queryKey: ['event', eventId],
    queryFn: () => eventsApi.byId(eventId),
    enabled: Number.isFinite(eventId),
  })

  const invalidate = () => {
    queryClient.invalidateQueries({ queryKey: ['event', eventId] })
    queryClient.invalidateQueries({ queryKey: ['events'] })
  }

  const join = useMutation({
    mutationFn: () => eventsApi.join(eventId),
    onSuccess: (res) => {
      setBanner({ kind: res.status === 'JOINED' ? 'ok' : 'warn', text: res.message })
      invalidate()
    },
    onError: (e) =>
      setBanner({
        kind: 'err',
        text: e instanceof ApiRequestError ? e.message : 'Could not join',
      }),
  })

  const leave = useMutation({
    mutationFn: () => eventsApi.leave(eventId),
    onSuccess: () => {
      setBanner({ kind: 'ok', text: "You've left this game." })
      invalidate()
    },
    onError: (e) =>
      setBanner({
        kind: 'err',
        text: e instanceof ApiRequestError ? e.message : 'Could not leave',
      }),
  })

  const cancel = useMutation({
    mutationFn: () => eventsApi.cancel(eventId, cancelReason || undefined),
    onSuccess: () => {
      setBanner({ kind: 'ok', text: 'Game cancelled. Everyone who joined can see the reason.' })
      setShowCancel(false)
      invalidate()
    },
  })

  const removePlayer = useMutation({
    mutationFn: (userId: number) => eventsApi.removeParticipant(eventId, userId),
    onSuccess: () => {
      setBanner({ kind: 'ok', text: 'Player removed. The next waitlisted person moved up.' })
      invalidate()
    },
  })

  if (isLoading) return <p className="text-slate-500">Loading…</p>
  if (!event) return <p className="text-slate-500">Game not found.</p>

  const cancelled = event.status === 'CANCELLED'
  const finished = event.status === 'COMPLETED'
  const canJoin = user && !event.isHost && !event.myStatus && !cancelled && !finished
  const canLeave = user && !event.isHost && event.myStatus && event.myStatus !== 'HOST' && !cancelled

  return (
    <div className="space-y-4">
      <Link to="/events" className="text-sm font-medium text-brand-700 underline">
        ← Back to games
      </Link>

      {cancelled && (
        <div className="rounded-lg bg-red-50 p-4">
          <p className="font-semibold text-red-800">This game was cancelled</p>
          {event.cancelledReason && (
            <p className="mt-1 text-sm text-red-700">{event.cancelledReason}</p>
          )}
        </div>
      )}

      {banner && (
        <div
          role="status"
          className={`rounded-lg p-3 text-sm ${
            banner.kind === 'ok'
              ? 'bg-brand-50 text-brand-900'
              : banner.kind === 'warn'
                ? 'bg-amber-50 text-amber-900'
                : 'bg-red-50 text-red-700'
          }`}
        >
          {banner.text}
        </div>
      )}

      <div className="card">
        <h1 className="text-2xl font-bold">{event.title}</h1>
        <p className="mt-1 text-slate-600">
          {event.sportName}
          {event.formatName && ` · ${event.formatName}`}
          {event.skillLevel !== 'ALL_WELCOME' && ` · ${event.skillLevel.toLowerCase()}`}
        </p>

        <dl className="mt-4 grid gap-3 sm:grid-cols-2">
          <div>
            <dt className="text-xs uppercase tracking-wide text-slate-400">When</dt>
            <dd className="mt-0.5 font-medium">
              {format(new Date(event.startsAt), 'EEEE d MMMM, h:mm a')}
              <span className="font-normal text-slate-500">
                {' '}
                – {format(new Date(event.endsAt), 'h:mm a')}
              </span>
            </dd>
          </div>
          <div>
            <dt className="text-xs uppercase tracking-wide text-slate-400">Where</dt>
            <dd className="mt-0.5 font-medium">
              {event.groundName}
              {event.groundCity && (
                <span className="font-normal text-slate-500">, {event.groundCity}</span>
              )}
              {event.distanceMetres !== null && (
                <span className="block text-xs font-normal text-slate-400">
                  {distanceLabel(event.distanceMetres)}
                </span>
              )}
            </dd>
          </div>
          <div>
            <dt className="text-xs uppercase tracking-wide text-slate-400">Players</dt>
            <dd className="mt-0.5 font-medium">
              {event.joinedCount} of {event.capacity}
              {event.waitlistCount > 0 && (
                <span className="font-normal text-slate-500">
                  {' '}
                  · {event.waitlistCount} waiting
                </span>
              )}
              <span className="block text-xs font-normal text-slate-400">
                needs at least {event.minPlayers} to go ahead
              </span>
            </dd>
          </div>
          <div>
            <dt className="text-xs uppercase tracking-wide text-slate-400">Waitlist</dt>
            <dd className="mt-0.5 font-medium">
              {event.priorityMode === 'RELIABILITY' ? 'By reliability' : 'First come, first served'}
              <span className="block text-xs font-normal text-slate-400">
                {event.priorityMode === 'RELIABILITY'
                  ? 'Players who turn up get priority'
                  : 'Ordered purely by when you joined'}
              </span>
            </dd>
          </div>
          <div>
            <dt className="text-xs uppercase tracking-wide text-slate-400">Cost</dt>
            <dd className="mt-0.5 font-medium">
              {Number(event.costPerHead) > 0
                ? `${event.currency} ${Number(event.costPerHead).toFixed(2)} per head`
                : 'Free'}
            </dd>
          </div>
        </dl>

        {event.notes && (
          <div className="mt-4 rounded-lg bg-slate-50 p-3">
            <p className="text-xs uppercase tracking-wide text-slate-400">From the host</p>
            <p className="mt-1 whitespace-pre-wrap text-sm text-slate-700">{event.notes}</p>
          </div>
        )}

        <p className="mt-4 text-sm text-slate-500">
          Hosted by <span className="font-medium text-slate-700">{event.hostName}</span>
        </p>

        {/* --- Actions --- */}
        <div className="mt-5 flex flex-wrap gap-2">
          {canJoin && (
            <button
              onClick={() => join.mutate()}
              disabled={join.isPending}
              className="btn-primary"
            >
              {join.isPending
                ? 'Joining…'
                : event.spotsLeft > 0
                  ? `Join — ${event.spotsLeft} ${event.spotsLeft === 1 ? 'spot' : 'spots'} left`
                  : 'Join the waitlist'}
            </button>
          )}
          {canLeave && (
            <button
              onClick={() => leave.mutate()}
              disabled={leave.isPending}
              className="btn-secondary"
            >
              {event.myStatus === 'WAITLISTED' ? 'Leave waitlist' : 'Leave game'}
            </button>
          )}
          {event.isHost && !cancelled && !finished && (
            <>
              <button onClick={() => navigate(`/events/${eventId}/edit`)} className="btn-secondary">
                Edit
              </button>
              <button
                onClick={() => setShowCancel((v) => !v)}
                className="btn-secondary !text-red-700"
              >
                Cancel game
              </button>
            </>
          )}
          {!user && (
            <Link to="/login" className="btn-primary">
              Sign in to join
            </Link>
          )}
        </div>

        {showCancel && (
          <div className="mt-3 flex flex-col gap-2 sm:flex-row">
            <label htmlFor="cancelReason" className="sr-only">
              Reason
            </label>
            <input
              id="cancelReason"
              className="input flex-1"
              placeholder="Why? (shown to everyone who joined)"
              value={cancelReason}
              onChange={(e) => setCancelReason(e.target.value)}
            />
            <button
              onClick={() => cancel.mutate()}
              disabled={cancel.isPending}
              className="btn-primary !bg-red-600 hover:!bg-red-700"
            >
              Confirm cancel
            </button>
          </div>
        )}

        {event.myStatus === 'WAITLISTED' && (
          <div className="mt-3 rounded-lg bg-amber-50 p-3 text-sm text-amber-900">
            <p>
              You&rsquo;re on the waitlist. If someone drops out you&rsquo;ll be moved into the
              game automatically — no need to check back.
            </p>
            {event.priorityMode === 'RELIABILITY' ? (
              <p className="mt-2 text-xs">
                This host orders the waitlist by <strong>reliability</strong>, not arrival time.
                Turning up to games you join moves you up — and the longer you wait here, the
                more priority you build regardless.{' '}
                <Link to="/reliability" className="font-semibold underline">
                  See your record
                </Link>
              </p>
            ) : (
              <p className="mt-2 text-xs">
                This host uses <strong>first come, first served</strong> — your place depends
                only on when you joined.
              </p>
            )}
          </div>
        )}
      </div>

      {/* Attendance only makes sense once the game has actually started. */}
      {event.isHost && !cancelled && new Date(event.startsAt) < new Date() && (
        <AttendanceSheet eventId={eventId} />
      )}

      {/* --- Players --- */}
      <div className="card">
        <h2 className="font-semibold">
          Players ({event.joinedCount}/{event.capacity})
        </h2>
        <ul className="mt-3 divide-y divide-slate-100">
          {event.participants.map((p) => (
            <li key={p.userId} className="flex items-center justify-between gap-2 py-2">
              <div className="flex items-center gap-2">
                <span className="flex h-8 w-8 items-center justify-center rounded-full bg-slate-200 text-sm font-medium text-slate-600">
                  {p.displayName.charAt(0).toUpperCase()}
                </span>
                <span className="text-sm">{p.displayName}</span>
                <ReliabilityBadge score={p.reliabilityScore} />
                {p.isHost && (
                  <span className="rounded-full bg-brand-100 px-2 py-0.5 text-xs font-medium text-brand-800">
                    Host
                  </span>
                )}
              </div>
              {event.isHost && !p.isHost && !cancelled && (
                <button
                  onClick={() => removePlayer.mutate(p.userId)}
                  className="text-xs font-medium text-red-600 underline"
                >
                  Remove
                </button>
              )}
            </li>
          ))}
        </ul>
        {event.waitlistCount > 0 && (
          <p className="mt-3 text-sm text-slate-500">
            {event.waitlistCount} {event.waitlistCount === 1 ? 'person' : 'people'} on the waitlist.
          </p>
        )}
      </div>

      <MapView
        center={{ lat: event.groundLatitude, lng: event.groundLongitude }}
        zoom={15}
        height="300px"
        markers={[
          {
            id: event.groundId,
            lat: event.groundLatitude,
            lng: event.groundLongitude,
            title: event.groundName ?? 'Venue',
            subtitle: event.groundCity ?? undefined,
          },
        ]}
      />

      <p className="rounded-lg bg-slate-100 p-3 text-xs text-slate-600">
        ScrimMate doesn&rsquo;t inspect venues or vet players. Check the ground and your own
        fitness before playing — you take part at your own risk.
      </p>
    </div>
  )
}
