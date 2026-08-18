import { useState } from 'react'
import { Link } from 'react-router-dom'
import { useQuery } from '@tanstack/react-query'
import { groundsApi, sportsApi } from '@/api/endpoints'
import { useGeolocation } from '@/hooks/useGeolocation'
import { useAuth } from '@/hooks/useAuth'
import { LocationBar } from '@/components/LocationBar'
import { MapView } from '@/components/MapView'

export function GroundsPage() {
  const { user } = useAuth()
  const { coords, permission, request, setManual } = useGeolocation()
  const [radiusKm, setRadiusKm] = useState(25)
  const [sportId, setSportId] = useState<number | undefined>()
  const [view, setView] = useState<'list' | 'map'>('list')

  const { data: sports } = useQuery({ queryKey: ['sports'], queryFn: sportsApi.list })

  const { data: grounds, isLoading } = useQuery({
    queryKey: ['grounds', coords, radiusKm, sportId],
    queryFn: () => groundsApi.nearby(coords!.lat, coords!.lng, radiusKm, sportId),
    enabled: !!coords,
  })

  const { data: mine } = useQuery({
    queryKey: ['grounds', 'mine'],
    queryFn: groundsApi.mine,
    enabled: !!user,
  })

  const pendingMine = mine?.filter((g) => g.status !== 'APPROVED') ?? []

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h1 className="text-2xl font-bold">Grounds</h1>
        {user && (
          <Link to="/grounds/new" className="btn-primary !py-2 text-sm">
            Add a ground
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

      {pendingMine.length > 0 && (
        <div className="card border-amber-200 bg-amber-50">
          <h2 className="text-sm font-semibold text-amber-900">Your submissions</h2>
          <ul className="mt-2 space-y-1.5">
            {pendingMine.map((g) => (
              <li key={g.id} className="text-sm text-amber-900">
                <span className="font-medium">{g.name}</span> —{' '}
                {g.status === 'PENDING' ? (
                  'awaiting review'
                ) : (
                  <span className="text-red-700">rejected: {g.rejectionReason}</span>
                )}
              </li>
            ))}
          </ul>
        </div>
      )}

      {coords && (
        <>
          <div className="flex flex-wrap items-center justify-between gap-2">
            <div className="flex flex-wrap gap-2">
              <button
                onClick={() => setSportId(undefined)}
                className={`rounded-full px-3 py-1.5 text-sm font-medium ${
                  sportId === undefined
                    ? 'bg-brand-600 text-white'
                    : 'border border-slate-300 bg-white text-slate-700'
                }`}
              >
                All
              </button>
              {sports
                ?.filter((s) => s.status === 'APPROVED')
                .map((s) => (
                  <button
                    key={s.id}
                    onClick={() => setSportId(s.id === sportId ? undefined : s.id)}
                    className={`rounded-full px-3 py-1.5 text-sm font-medium ${
                      sportId === s.id
                        ? 'bg-brand-600 text-white'
                        : 'border border-slate-300 bg-white text-slate-700'
                    }`}
                  >
                    {s.name}
                  </button>
                ))}
            </div>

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
            <div className="grid gap-3 sm:grid-cols-2">
              {Array.from({ length: 4 }).map((_, i) => (
                <div key={i} className="h-32 animate-pulse rounded-xl bg-slate-200" />
              ))}
            </div>
          ) : !grounds?.length ? (
            <div className="card text-center">
              <p className="text-4xl" aria-hidden>
                📍
              </p>
              <p className="mt-3 font-medium text-slate-800">No grounds here yet</p>
              <p className="mt-1 text-sm text-slate-600">
                Know a court or pitch nearby? Add it and everyone else can use it too.
              </p>
              {user && (
                <Link to="/grounds/new" className="btn-primary mt-4 inline-flex">
                  Add a ground
                </Link>
              )}
            </div>
          ) : view === 'map' ? (
            <MapView
              center={coords}
              height="520px"
              markers={grounds.map((g) => ({
                id: g.id,
                lat: g.latitude,
                lng: g.longitude,
                title: g.name,
                subtitle: g.sports.map((s) => s.sportName).filter(Boolean).join(', '),
              }))}
            />
          ) : (
            <div className="grid gap-3 sm:grid-cols-2">
              {grounds.map((g) => (
                <div key={g.id} className="card">
                  <div className="flex items-start justify-between gap-2">
                    <h2 className="font-semibold">{g.name}</h2>
                    {g.distanceMetres !== null && (
                      <span className="shrink-0 text-xs text-slate-400">
                        {(g.distanceMetres / 1000).toFixed(1)} km
                      </span>
                    )}
                  </div>
                  {g.city && <p className="text-sm text-slate-500">{g.city}</p>}

                  <div className="mt-2 flex flex-wrap gap-1.5">
                    {g.sports.map((s) => (
                      <span
                        key={s.sportId}
                        className="rounded-full bg-brand-50 px-2 py-0.5 text-xs text-brand-800"
                      >
                        {s.sportName}
                        {s.courtCount && s.courtCount > 1 && ` ×${s.courtCount}`}
                      </span>
                    ))}
                  </div>

                  <div className="mt-2 flex flex-wrap gap-2 text-xs text-slate-500">
                    {g.isFree ? <span>Free</span> : <span>{g.costNote ?? 'Paid'}</span>}
                    {g.hasLighting && <span>· Lights</span>}
                    {g.hasParking && <span>· Parking</span>}
                    {g.hasRestrooms && <span>· Restrooms</span>}
                  </div>
                </div>
              ))}
            </div>
          )}
        </>
      )}
    </div>
  )
}
