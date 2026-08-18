import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { sportsApi } from '@/api/endpoints'
import { ApiRequestError } from '@/api/client'
import { useAuth } from '@/hooks/useAuth'
import type { SubmitSportResult } from '@/types/api'

const SPORT_EMOJI: Record<string, string> = {
  badminton: '🏸',
  cricket: '🏏',
  football: '⚽',
  basketball: '🏀',
  tennis: '🎾',
  pickleball: '🥒',
}

export function SportsPage() {
  const { user } = useAuth()
  const queryClient = useQueryClient()
  const [newSport, setNewSport] = useState('')
  const [result, setResult] = useState<SubmitSportResult | null>(null)
  const [error, setError] = useState<string | null>(null)

  const { data: sports, isLoading } = useQuery({
    queryKey: ['sports'],
    queryFn: sportsApi.list,
  })

  const submitMutation = useMutation({
    mutationFn: (name: string) => sportsApi.submit({ name }),
    onSuccess: (data) => {
      setResult(data)
      setError(null)
      setNewSport('')
      queryClient.invalidateQueries({ queryKey: ['sports'] })
    },
    onError: (err) => {
      setError(err instanceof ApiRequestError ? err.message : 'Could not submit that sport')
      setResult(null)
    },
  })

  if (isLoading) {
    return (
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
        {Array.from({ length: 6 }).map((_, i) => (
          <div key={i} className="h-28 animate-pulse rounded-xl bg-slate-200" />
        ))}
      </div>
    )
  }

  return (
    <div>
      <h1 className="text-2xl font-bold">Sports</h1>
      <p className="mt-1 text-sm text-slate-600">
        Six to start with. Missing one? Add it — you can use it straight away.
      </p>

      <div className="mt-6 grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
        {sports?.map((sport) => {
          const defaultFormat = sport.formats.find((f) => f.isDefault)
          const isPending = sport.status === 'PENDING'

          return (
            <div key={sport.id} className="card">
              <div className="flex items-start justify-between gap-2">
                <div className="flex items-center gap-2">
                  <span aria-hidden className="text-2xl">
                    {SPORT_EMOJI[sport.slug] ?? '🏅'}
                  </span>
                  <h2 className="font-semibold">{sport.name}</h2>
                </div>
                {isPending && (
                  <span className="shrink-0 rounded-full bg-amber-100 px-2 py-0.5 text-xs font-medium text-amber-800">
                    Awaiting review
                  </span>
                )}
              </div>

              <p className="mt-2 text-xs text-slate-500">
                {sport.defaultMinPlayers}–{sport.defaultMaxPlayers} players ·{' '}
                {sport.typicalDurationMinutes} min
              </p>

              {sport.formats.length > 0 && (
                <div className="mt-3 flex flex-wrap gap-1.5">
                  {sport.formats.map((f) => (
                    <span
                      key={f.id}
                      className={`rounded-full px-2 py-0.5 text-xs ${
                        f.isDefault
                          ? 'bg-brand-100 font-medium text-brand-800'
                          : 'bg-slate-100 text-slate-600'
                      }`}
                    >
                      {f.name}
                      <span className="ml-1 text-slate-400">{f.totalPlayers}</span>
                    </span>
                  ))}
                </div>
              )}

              {isPending && (
                <p className="mt-3 text-xs text-amber-700">
                  Your events using {sport.name} are live and findable. It&rsquo;ll show in
                  everyone&rsquo;s filters once a moderator approves it.
                </p>
              )}

              {defaultFormat && !isPending && (
                <p className="mt-3 text-xs text-slate-400">
                  Defaults to {defaultFormat.name.toLowerCase()}
                </p>
              )}
            </div>
          )
        })}
      </div>

      {/* --- Add a sport ------------------------------------------------ */}
      {user ? (
        <div className="mt-8 card">
          <h2 className="font-semibold">Add a sport</h2>
          <p className="mt-1 text-sm text-slate-600">
            If we already have it under another name, we&rsquo;ll just point you there.
          </p>

          <form
            className="mt-3 flex flex-col gap-2 sm:flex-row"
            onSubmit={(e) => {
              e.preventDefault()
              if (newSport.trim().length >= 2) submitMutation.mutate(newSport.trim())
            }}
          >
            <label htmlFor="newSport" className="sr-only">
              Sport name
            </label>
            <input
              id="newSport"
              className="input flex-1"
              placeholder="Volleyball, table tennis, ultimate…"
              value={newSport}
              onChange={(e) => setNewSport(e.target.value)}
            />
            <button
              type="submit"
              className="btn-primary sm:w-auto"
              disabled={submitMutation.isPending || newSport.trim().length < 2}
            >
              {submitMutation.isPending ? 'Submitting…' : 'Add sport'}
            </button>
          </form>

          {result && (
            <div
              role="status"
              className={`mt-3 rounded-lg p-3 text-sm ${
                result.outcome === 'RESOLVED_EXISTING'
                  ? 'bg-brand-50 text-brand-900'
                  : 'bg-amber-50 text-amber-900'
              }`}
            >
              <p>{result.message}</p>
              {result.possibleDuplicates.length > 0 && (
                <p className="mt-1 text-xs opacity-80">
                  A moderator will check it against:{' '}
                  {result.possibleDuplicates.map((d) => d.name).join(', ')}
                </p>
              )}
            </div>
          )}

          {error && (
            <div role="alert" className="mt-3 rounded-lg bg-red-50 p-3 text-sm text-red-700">
              {error}
            </div>
          )}
        </div>
      ) : (
        <p className="mt-8 text-sm text-slate-500">Sign in to suggest a sport we&rsquo;re missing.</p>
      )}
    </div>
  )
}
