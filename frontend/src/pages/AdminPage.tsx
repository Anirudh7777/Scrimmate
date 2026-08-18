import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { adminApi, sportsApi } from '@/api/endpoints'
import type { PendingSport } from '@/types/api'

/**
 * The moderation queue — the most interesting screen in the app, and the
 * reason there's a demo admin account. Each pending sport is shown with its
 * pg_trgm similarity score against the approved catalog, and the reviewer gets
 * three actions rather than two: approve, reject, or merge into an existing
 * sport. Merge is what keeps the catalog clean over time.
 */
export function AdminPage() {
  const queryClient = useQueryClient()
  const [rejectingId, setRejectingId] = useState<number | null>(null)
  const [rejectReason, setRejectReason] = useState('')
  const [banner, setBanner] = useState<string | null>(null)

  const { data: pending, isLoading } = useQuery({
    queryKey: ['admin', 'pendingSports'],
    queryFn: adminApi.pendingSports,
  })

  const { data: allSports } = useQuery({ queryKey: ['sports'], queryFn: sportsApi.list })
  const approvedSports = allSports?.filter((s) => s.status === 'APPROVED') ?? []

  const invalidate = () => {
    queryClient.invalidateQueries({ queryKey: ['admin', 'pendingSports'] })
    queryClient.invalidateQueries({ queryKey: ['sports'] })
  }

  const approve = useMutation({
    mutationFn: adminApi.approveSport,
    onSuccess: (sport) => {
      setBanner(`${sport.name} approved — it now appears in everyone's filters.`)
      invalidate()
    },
  })

  const reject = useMutation({
    mutationFn: ({ id, reason }: { id: number; reason: string }) =>
      adminApi.rejectSport(id, reason),
    onSuccess: (sport) => {
      setBanner(`${sport.name} rejected.`)
      setRejectingId(null)
      setRejectReason('')
      invalidate()
    },
  })

  const merge = useMutation({
    mutationFn: ({ id, targetId }: { id: number; targetId: number }) =>
      adminApi.mergeSport(id, targetId, 'Duplicate of an existing sport'),
    onSuccess: (res) => {
      setBanner(
        `Merged. Created alias "${res.aliasCreated}" and repointed ${res.eventsRepointed} event(s) — ` +
          `anyone typing that name now resolves silently.`,
      )
      invalidate()
    },
  })

  if (isLoading) return <p className="text-slate-500">Loading queue…</p>

  return (
    <div>
      <h1 className="text-2xl font-bold">Moderation queue</h1>
      <p className="mt-1 text-sm text-slate-600">Community-submitted sports awaiting review.</p>

      {banner && (
        <div role="status" className="mt-4 rounded-lg bg-brand-50 p-3 text-sm text-brand-900">
          {banner}
        </div>
      )}

      {!pending?.length ? (
        <div className="mt-6 card text-center text-slate-500">
          <p className="text-3xl" aria-hidden>
            ✅
          </p>
          <p className="mt-2 font-medium text-slate-700">Queue is clear</p>
          <p className="mt-1 text-sm">New sport submissions will appear here for review.</p>
        </div>
      ) : (
        <div className="mt-6 space-y-4">
          {pending.map((sport: PendingSport) => (
            <div key={sport.id} className="card">
              <div className="flex flex-wrap items-start justify-between gap-2">
                <div>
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
                </div>
              </div>

              {/* The fuzzy-match warning that makes this queue worth having */}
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
                          onClick={() => merge.mutate({ id: sport.id, targetId: dup.id })}
                          disabled={merge.isPending}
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
                  onClick={() => approve.mutate(sport.id)}
                  disabled={approve.isPending}
                  className="btn-primary !py-2 text-xs"
                >
                  Approve
                </button>
                <button
                  onClick={() => setRejectingId(rejectingId === sport.id ? null : sport.id)}
                  className="btn-secondary !py-2 text-xs"
                >
                  Reject
                </button>

                {approvedSports.length > 0 && (
                  <select
                    aria-label={`Merge ${sport.name} into another sport`}
                    className="rounded-lg border border-slate-300 px-2 py-2 text-xs"
                    defaultValue=""
                    onChange={(e) => {
                      const targetId = Number(e.target.value)
                      if (targetId) merge.mutate({ id: sport.id, targetId })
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
                )}
              </div>

              {rejectingId === sport.id && (
                <div className="mt-3 flex flex-col gap-2 sm:flex-row">
                  <label htmlFor={`reason-${sport.id}`} className="sr-only">
                    Rejection reason
                  </label>
                  <input
                    id={`reason-${sport.id}`}
                    className="input flex-1 text-sm"
                    placeholder="Reason shown to the submitter…"
                    value={rejectReason}
                    onChange={(e) => setRejectReason(e.target.value)}
                  />
                  <button
                    onClick={() => reject.mutate({ id: sport.id, reason: rejectReason })}
                    disabled={!rejectReason.trim() || reject.isPending}
                    className="btn-primary !py-2 text-xs"
                  >
                    Confirm reject
                  </button>
                </div>
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  )
}
