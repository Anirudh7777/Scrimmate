import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { eventsApi, sportsApi } from '@/api/endpoints'
import { useGeolocation } from '@/hooks/useGeolocation'
import { useAuth } from '@/hooks/useAuth'
import { LocationBar } from '@/components/LocationBar'
import { EventCard } from '@/components/EventCard'
import { MapView } from '@/components/MapView'

export function EventsPage() {
  const { user } = useAuth()
  const { coords, permission, request, setManual } = useGeolocation()
  const [radiusKm, setRadiusKm] = useState(25)
  const [sportId, setSportId] = useState<number | undefined>()
  const [formatId, setFormatId] = useState<number | undefined>()
  const [openOnly, setOpenOnly] = useState(false)
  const [view, setView] = useState<'list' | 'map'>('list')

  const { data: sports } = useQuery({ queryKey: ['sports'], queryFn: sportsApi.list })

  const { data: events, isLoading } = useQuery({
    queryKey: ['events', coords, radiusKm, sportId, formatId, openOnly],
    queryFn: () =>
      eventsApi.feed({
        lat: coords!.lat,
        lng: coords!.lng,
        radiusKm,
        sportId,
        formatId,
        openOnly,
      }),
    enabled: !!coords,
  })

  const selectedSport = sports?.find((s) => s.id === sportId)

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h1 className="text-2xl font-bold">Games near you</h1>
        {user && (
          <Link to="/events/new" className="btn-primary !py-2 text-sm">
            Host a game
          </Link>
        )}
      </div>

      <LocationBar
        coords={coords}
        permission={permission}
        onRequest={request}
        onManual={setManual}
        radiusKm={radiusKm}
        onRadiusChange={setRadiusKm}
      />

      {coords && (
        <>
          {/* Sport filter chips */}
          <div className="flex flex-wrap gap-2">
            <button
              onClick={() => {
                setSportId(undefined)
                setFormatId(undefined)
              }}
              className={`rounded-full px-3 py-1.5 text-sm font-medium transition-colors ${
                sportId === undefined
                  ? 'bg-brand-600 text-white'
                  : 'border border-slate-300 bg-white text-slate-700 hover:bg-slate-50'
              }`}
            >
              All sports
            </button>
            {sports
              ?.filter((s) => s.status === 'APPROVED')
              .map((sport) => (
                <button
                  key={sport.id}
                  onClick={() => {
                    setSportId(sport.id === sportId ? undefined : sport.id)
                    setFormatId(undefined)
                  }}
                  className={`rounded-full px-3 py-1.5 text-sm font-medium transition-colors ${
                    sportId === sport.id
                      ? 'bg-brand-600 text-white'
                      : 'border border-slate-300 bg-white text-slate-700 hover:bg-slate-50'
                  }`}
                >
                  {sport.name}
                </button>
              ))}
          </div>

          {/* Format sub-filter: the one people actually want */}
          {selectedSport && selectedSport.formats.length > 0 && (
            <div className="flex flex-wrap items-center gap-2">
              <span className="text-xs text-slate-500">Format:</span>
              <button
                onClick={() => setFormatId(undefined)}
                className={`rounded-full px-2.5 py-1 text-xs ${
                  formatId === undefined
                    ? 'bg-slate-800 text-white'
                    : 'border border-slate-300 bg-white text-slate-600'
                }`}
              >
                Any
              </button>
              {selectedSport.formats.map((f) => (
                <button
                  key={f.id}
                  onClick={() => setFormatId(f.id === formatId ? undefined : f.id)}
                  className={`rounded-full px-2.5 py-1 text-xs ${
                    formatId === f.id
                      ? 'bg-slate-800 text-white'
                      : 'border border-slate-300 bg-white text-slate-600'
                  }`}
                >
                  {f.name}
                </button>
              ))}
            </div>
          )}

          <div className="flex flex-wrap items-center justify-between gap-2">
            <label className="flex cursor-pointer items-center gap-2 text-sm text-slate-600">
              <input
                type="checkbox"
                checked={openOnly}
                onChange={(e) => setOpenOnly(e.target.checked)}
                className="h-4 w-4 rounded border-slate-400 text-brand-600"
              />
              Only games with open spots
            </label>

            <div className="flex rounded-lg border border-slate-300 p-0.5">
              {(['list', 'map'] as const).map((v) => (
                <button
                  key={v}
                  onClick={() => setView(v)}
                  className={`rounded px-3 py-1 text-sm capitalize ${
                    view === v ? 'bg-slate-800 text-white' : 'text-slate-600'
                  }`}
                >
                  {v}
                </button>
              ))}
            </div>
          </div>

          {isLoading ? (
            <div className="space-y-3">
              {Array.from({ length: 4 }).map((_, i) => (
                <div key={i} className="h-32 animate-pulse rounded-xl bg-slate-200" />
              ))}
            </div>
          ) : !events?.length ? (
            <div className="card text-center">
              <p className="text-4xl" aria-hidden>
                🏟️
              </p>
              <p className="mt-3 font-medium text-slate-800">No games here yet</p>
              <p className="mt-1 text-sm text-slate-600">
                Nothing within {radiusKm} km matching your filters. Try widening the radius, or be
                the first to host one.
              </p>
              {user && (
                <Link to="/events/new" className="btn-primary mt-4 inline-flex">
                  Host a game
                </Link>
              )}
            </div>
          ) : view === 'map' ? (
            <MapView
              center={coords}
              height="520px"
              markers={events.map((e) => ({
                id: e.id,
                lat: e.groundLatitude,
                lng: e.groundLongitude,
                title: e.title,
                subtitle: `${e.sportName} · ${e.joinedCount}/${e.capacity} players`,
              }))}
            />
          ) : (
            <div className="space-y-3">
              <p className="text-sm text-slate-500">
                {events.length} {events.length === 1 ? 'game' : 'games'} within {radiusKm} km
              </p>
              {events.map((event) => (
                <EventCard key={event.id} event={event} />
              ))}
            </div>
          )}
        </>
      )}
    </div>
  )
}
