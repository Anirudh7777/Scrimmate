import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { eventsApi } from '@/api/endpoints'
import { EventCard } from '@/components/EventCard'
import { useAuth } from '@/hooks/useAuth'

export function MyGamesPage() {
  const { user } = useAuth()

  const { data: hosting, isLoading: loadingHosting } = useQuery({
    queryKey: ['events', 'hosting'],
    queryFn: eventsApi.hosting,
    enabled: !!user,
  })

  const { data: joined, isLoading: loadingJoined } = useQuery({
    queryKey: ['events', 'joined'],
    queryFn: eventsApi.joined,
    enabled: !!user,
  })

  // The host is also a participant, so filter them out of "joined" to avoid
  // showing the same game twice.
  const joinedOnly = joined?.filter((e) => !e.isHost) ?? []
  const upcoming = hosting?.filter((e) => new Date(e.startsAt) > new Date()) ?? []
  const past = hosting?.filter((e) => new Date(e.startsAt) <= new Date()) ?? []

  if (loadingHosting || loadingJoined) return <p className="text-slate-500">Loading…</p>

  const nothing = upcoming.length === 0 && joinedOnly.length === 0 && past.length === 0

  return (
    <div className="space-y-6">
      <h1 className="text-2xl font-bold">My games</h1>

      {nothing && (
        <div className="card text-center">
          <p className="text-4xl" aria-hidden>
            📅
          </p>
          <p className="mt-3 font-medium text-slate-800">Nothing booked yet</p>
          <p className="mt-1 text-sm text-slate-600">
            Find a game near you, or host one of your own.
          </p>
          <div className="mt-4 flex justify-center gap-2">
            <Link to="/events" className="btn-primary">
              Browse games
            </Link>
            <Link to="/events/new" className="btn-secondary">
              Host a game
            </Link>
          </div>
        </div>
      )}

      {joinedOnly.length > 0 && (
        <section>
          <h2 className="mb-3 font-semibold text-slate-700">You&rsquo;re playing</h2>
          <div className="space-y-3">
            {joinedOnly.map((e) => (
              <EventCard key={e.id} event={e} />
            ))}
          </div>
        </section>
      )}

      {upcoming.length > 0 && (
        <section>
          <h2 className="mb-3 font-semibold text-slate-700">You&rsquo;re hosting</h2>
          <div className="space-y-3">
            {upcoming.map((e) => (
              <EventCard key={e.id} event={e} />
            ))}
          </div>
        </section>
      )}

      {past.length > 0 && (
        <section>
          <h2 className="mb-3 font-semibold text-slate-700">Past games</h2>
          <div className="space-y-3 opacity-70">
            {past.map((e) => (
              <EventCard key={e.id} event={e} />
            ))}
          </div>
        </section>
      )}
    </div>
  )
}
