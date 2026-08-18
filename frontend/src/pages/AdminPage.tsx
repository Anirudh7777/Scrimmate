import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { adminApi, sportsApi } from '@/api/endpoints'
import { MapView } from '@/components/MapView'
import type { PendingGround, PendingSport } from '@/types/api'

type TabKey = 'sports' | 'grounds'

/**
 * The moderation queue — the most interesting screen in the app, and the
 * reason there's a demo admin account.
 *
 * Both queues surface a computed duplicate warning: sports via pg_trgm
 * similarity, grounds via a PostGIS proximity check. And both reviewers get a
 * third option beyond approve/reject — sports can be *merged* into an existing
 * entry, which is what actually keeps the catalog clean over time.
 */
export function AdminPage() {
  const [tab, setTab] = useState<TabKey>('sports')
  const queryClient = useQueryClient()
  const [banner, setBanner] = useState<string | null>(null)
  const [rejectingSport, setRejectingSport] = useState<number | null>(null)
  const [rejectingGround, setRejectingGround] = useState<number | null>(null)
  const [reason, setReason] = useState('')

  const { data: pendingSports } = useQuery({
    queryKey: ['admin', 'pendingSports'],
    queryFn: adminApi.pendingSports,
  })
  const { data: pendingGrounds } = useQuery({
    queryKey: ['admin', 'pendingGrounds'],
    queryFn: adminApi.pendingGrounds,
  })
  const { data: allSports } = useQuery({ queryKey: ['sports'], queryFn: sportsApi.list })
  const approvedSports = allSports?.filter((s) => s.status === 'APPROVED') ?? []

  const invalidate = () => {
    queryClient.invalidateQueries({ queryKey: ['admin'] })
    queryClient.invalidateQueries({ queryKey: ['sports'] })
    queryClient.invalidateQueries({ queryKey: ['grounds'] })
    setReason('')
    setRejectingSport(null)
    setRejectingGround(null)
  }

  const approveSport = useMutation({
    mutationFn: adminApi.approveSport,
    onSuccess: (s) => {
      setBanner(`${s.name} approved — it now appears in everyone's filters.`)
      invalidate()
    },
  })
  const rejectSport = useMutation({
    mutationFn: ({ id, r }: { id: number; r: string }) => adminApi.rejectSport(id, r),
    onSuccess: (s) => {
      setBanner(`${s.name} rejected.`)
      invalidate()
    },
  })
  const mergeSport = useMutation({
    mutationFn: ({ id, targetId }: { id: number; targetId: number }) =>
      adminApi.mergeSport(id, targetId, 'Duplicate of an existing sport'),
    onSuccess: (res) => {
      setBanner(
        `Merged. Alias "${res.aliasCreated}" created and ${res.eventsRepointed} event(s) repointed — ` +
          `anyone typing that name now resolves silently.`,
      )
      invalidate()
    },
  })

  const approveGround = useMutation({
    mutationFn: adminApi.approveGround,
    onSuccess: (g) => {
      setBanner(`${g.name} approved — it can now host games.`)
      invalidate()
    },
  })
  const rejectGround = useMutation({
    mutationFn: ({ id, r }: { id: number; r: string }) => adminApi.rejectGround(id, r),
    onSuccess: (g) => {
      setBanner(`${g.name} rejected. The submitter can see why.`)
      invalidate()
    },
  })

  const sportCount = pendingSports?.length ?? 0
  const groundCount = pendingGrounds?.length ?? 0

  return (
    <div>
      <h1 className="text-2xl font-bold">Moderation</h1>
      <p className="mt-1 text-sm text-slate-600">
        Community submissions awaiting review. Every action is written to an audit log.
      </p>

      {banner && (
        <div role="status" className="mt-4 rounded-lg bg-brand-50 p-3 text-sm text-brand-900">
          {banner}
        </div>
      )}

      <div className="mt-4 flex gap-2 border-b border-slate-200">
        {(
          [
            ['sports', `Sports (${sportCount})`],
            ['grounds', `Grounds (${groundCount})`],
          ] as const
        ).map(([key, label]) => (
          <button
            key={key}
            onClick={() => setTab(key as TabKey)}
            className={`-mb-px border-b-2 px-3 py-2 text-sm font-medium ${
              tab === key
                ? 'border-brand-600 text-brand-700'
                : 'border-transparent text-slate-500 hover:text-slate-700'
            }`}
          >
            {label}
          </button>
        ))}
      </div>

      {/* ---------------- SPORTS ---------------- */}
      {tab === 'sports' &&
        (sportCount === 0 ? (
          <EmptyQueue what="sport submissions" />
        ) : (
          <div className="mt-4 space-y-4">
            {pendingSports!.map((sport: PendingSport) => (
              <div key={sport.id} className="card">
                <h2 className="text-lg font-semibold">{sport.name}</h2>
                <p className="text-xs text-slate-500">
                  <code className="rounded bg-slate-100 px-1">{sport.slug}</code> ·{' '}
                  {sport.category.replace('_', ' ').toLowerCase()} · {sport.defaultMinPlayers}–
                  {sport.defaultMaxPlayers} players · {sport.typicalDurationMinutes} min
                </p>
                <p className="mt-1 text-xs text-slate-400">
                  Submitted by {sport.submittedByName ?? 'unknown'} on{' '}
                  {new Date(sport.createdAt).toLocaleDateString()}
                </p>

                {sport.possibleDuplicates.length > 0 && (
                  <div className="mt-3 rounded-lg border border-amber-200 bg-amber-50 p-3">
                    <p className="text-sm font-semibold text-amber-900">Possible duplicate</p>
                    <ul className="mt-2 space-y-2">
                      {sport.possibleDuplicates.map((dup) => (
                        <li key={dup.id} className="flex flex-wrap items-center gap-2 text-sm">
                          <span className="text-amber-900">
                            <strong>{Math.round(dup.similarity * 100)}%</strong> similar to{' '}
                            <strong>{dup.name}</strong>
                          </span>
                          <button
                            onClick={() => mergeSport.mutate({ id: sport.id, targetId: dup.id })}
                            disabled={mergeSport.isPending}
                            className="btn-secondary !px-2 !py-1 text-xs"
                          >
                            Merge into {dup.name}
                          </button>
                        </li>
                      ))}
                    </ul>
                  </div>
                )}

                <div className="mt-4 flex flex-wrap gap-2">
                  <button
                    onClick={() => approveSport.mutate(sport.id)}
                    className="btn-primary !py-2 text-xs"
                  >
                    Approve
                  </button>
                  <button
                    onClick={() =>
                      setRejectingSport(rejectingSport === sport.id ? null : sport.id)
                    }
                    className="btn-secondary !py-2 text-xs"
                  >
                    Reject
                  </button>
                  <select
                    aria-label={`Merge ${sport.name} into another sport`}
                    className="rounded-lg border border-slate-300 px-2 py-2 text-xs"
                    defaultValue=""
                    onChange={(e) => {
                      const targetId = Number(e.target.value)
                      if (targetId) mergeSport.mutate({ id: sport.id, targetId })
                      e.target.value = ''
                    }}
                  >
                    <option value="">Merge into…</option>
                    {approvedSports.map((s) => (
                      <option key={s.id} value={s.id}>
                        {s.name}
                      </option>
                    ))}
                  </select>
                </div>

                {rejectingSport === sport.id && (
                  <RejectRow
                    value={reason}
                    onChange={setReason}
                    onConfirm={() => rejectSport.mutate({ id: sport.id, r: reason })}
                  />
                )}
              </div>
            ))}
          </div>
        ))}

      {/* ---------------- GROUNDS ---------------- */}
      {tab === 'grounds' &&
        (groundCount === 0 ? (
          <EmptyQueue what="ground submissions" />
        ) : (
          <div className="mt-4 space-y-4">
            {pendingGrounds!.map((entry: PendingGround) => {
              const g = entry.ground
              return (
                <div key={g.id} className="card">
                  <h2 className="text-lg font-semibold">{g.name}</h2>
                  <p className="text-xs text-slate-500">
                    {[g.addressLine, g.city, g.region].filter(Boolean).join(', ') || 'No address'}
                  </p>
                  <p className="mt-1 text-xs text-slate-400">
                    Submitted by {entry.submittedByName ?? 'unknown'} ·{' '}
                    {g.latitude.toFixed(5)}, {g.longitude.toFixed(5)}
                  </p>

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

                  {g.description && (
                    <p className="mt-2 text-sm text-slate-600">{g.description}</p>
                  )}

                  {entry.possibleDuplicates.length > 0 && (
                    <div className="mt-3 rounded-lg border border-amber-200 bg-amber-50 p-3">
                      <p className="text-sm font-semibold text-amber-900">
                        Possible duplicate — something is already here
                      </p>
                      <ul className="mt-1 space-y-1">
                        {entry.possibleDuplicates.map((d) => (
                          <li key={d.id} className="text-sm text-amber-900">
                            <strong>{d.name}</strong> is {Math.round(d.distanceMetres)} m away
                          </li>
                        ))}
                      </ul>
                    </div>
                  )}

                  <div className="mt-3">
                    <MapView
                      center={{ lat: g.latitude, lng: g.longitude }}
                      zoom={16}
                      height="200px"
                      markers={[
                        { id: g.id, lat: g.latitude, lng: g.longitude, title: g.name },
                      ]}
                    />
                  </div>

                  <div className="mt-4 flex flex-wrap gap-2">
                    <button
                      onClick={() => approveGround.mutate(g.id)}
                      className="btn-primary !py-2 text-xs"
                    >
                      Approve
                    </button>
                    <button
                      onClick={() => setRejectingGround(rejectingGround === g.id ? null : g.id)}
                      className="btn-secondary !py-2 text-xs"
                    >
                      Reject
                    </button>
                  </div>

                  {rejectingGround === g.id && (
                    <RejectRow
                      value={reason}
                      onChange={setReason}
                      onConfirm={() => rejectGround.mutate({ id: g.id, r: reason })}
                      placeholder="e.g. private residence, or duplicate of an existing ground"
                    />
                  )}
                </div>
              )
            })}
          </div>
        ))}
    </div>
  )
}

function EmptyQueue({ what }: { what: string }) {
  return (
    <div className="mt-4 card text-center text-slate-500">
      <p className="text-3xl" aria-hidden>
        ✅
      </p>
      <p className="mt-2 font-medium text-slate-700">Queue is clear</p>
      <p className="mt-1 text-sm">New {what} will appear here for review.</p>
    </div>
  )
}

function RejectRow({
  value,
  onChange,
  onConfirm,
  placeholder = 'Reason shown to the submitter…',
}: {
  value: string
  onChange: (v: string) => void
  onConfirm: () => void
  placeholder?: string
}) {
  return (
    <div className="mt-3 flex flex-col gap-2 sm:flex-row">
      <input
        className="input flex-1 text-sm"
        placeholder={placeholder}
        value={value}
        onChange={(e) => onChange(e.target.value)}
      />
      <button
        onClick={onConfirm}
        disabled={!value.trim()}
        className="btn-primary !py-2 text-xs"
      >
        Confirm reject
      </button>
    </div>
  )
}
