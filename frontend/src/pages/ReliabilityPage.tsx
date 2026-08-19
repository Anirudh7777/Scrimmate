import { useQuery } from '@tanstack/react-query'
import { reliabilityApi } from '@/api/endpoints'
import { ReliabilityBadge } from '@/components/ReliabilityBadge'

/**
 * Your record, and the rules that produced it.
 *
 * <p>The rules are fetched from the API rather than written here, so the copy
 * can't drift out of sync with the implementation. A score that decides who
 * gets a game and can't be inspected is one people will reasonably assume is
 * rigged against them.
 */
export function ReliabilityPage() {
  const { data: me, isLoading } = useQuery({
    queryKey: ['reliability', 'me'],
    queryFn: reliabilityApi.me,
  })
  const { data: rules } = useQuery({
    queryKey: ['reliability', 'rules'],
    queryFn: reliabilityApi.rules,
  })

  if (isLoading) return <p className="text-slate-500">Loading…</p>
  if (!me) return null

  const total = me.totalCounted

  return (
    <div className="mx-auto max-w-2xl space-y-4">
      <h1 className="text-2xl font-bold">Your reliability</h1>

      <div className="card">
        <div className="flex items-center gap-4">
          <div className="text-center">
            <div className="text-4xl font-bold text-slate-900">{me.score}</div>
            <div className="text-xs text-slate-400">out of 100</div>
          </div>
          <div className="flex-1">
            <ReliabilityBadge score={me.score} band={me.band} size="md" showLabel />
            <p className="mt-2 text-sm text-slate-600">{me.explanation}</p>
          </div>
        </div>

        {total > 0 && (
          <dl className="mt-5 grid grid-cols-2 gap-3 border-t border-slate-100 pt-4 sm:grid-cols-4">
            {(
              [
                ['Turned up', me.gamesAttended, 'text-brand-700'],
                ['No-shows', me.noShows, 'text-red-600'],
                ['Late cancels', me.lateCancels, 'text-amber-600'],
                ['Early cancels', me.earlyCancels, 'text-slate-400'],
              ] as const
            ).map(([label, value, colour]) => (
              <div key={label}>
                <dt className="text-xs text-slate-500">{label}</dt>
                <dd className={`text-xl font-semibold ${colour}`}>{value}</dd>
              </div>
            ))}
          </dl>
        )}

        {me.earlyCancels > 0 && (
          <p className="mt-3 rounded-lg bg-slate-50 p-3 text-xs text-slate-600">
            Your {me.earlyCancels} early cancellation{me.earlyCancels === 1 ? '' : 's'}{' '}
            {me.earlyCancels === 1 ? 'has' : 'have'} had no effect on this score — that&rsquo;s
            deliberate. Pulling out with notice frees the slot for someone on the waitlist.
          </p>
        )}
      </div>

      {rules && (
        <div className="card">
          <h2 className="font-semibold">How it works</h2>
          <p className="mt-1 text-sm text-slate-600">{rules.startingScoreNote}</p>

          <ul className="mt-4 divide-y divide-slate-100">
            {rules.rules.map((rule) => (
              <li key={rule.action} className="py-3">
                <div className="flex flex-wrap items-baseline justify-between gap-2">
                  <span className="text-sm font-medium text-slate-800">{rule.action}</span>
                  <span
                    className={`rounded px-2 py-0.5 text-xs font-medium ${
                      rule.effect.includes('up')
                        ? 'bg-brand-100 text-brand-800'
                        : rule.effect.includes('No effect')
                          ? 'bg-slate-100 text-slate-600'
                          : 'bg-amber-100 text-amber-800'
                    }`}
                  >
                    {rule.effect}
                  </span>
                </div>
                <p className="mt-1 text-xs text-slate-500">{rule.detail}</p>
              </li>
            ))}
          </ul>

          <div className="mt-4 rounded-lg bg-brand-50 p-3 text-sm text-brand-900">
            <p className="font-medium">Why this matters for waitlists</p>
            <p className="mt-1">{rules.waitlistNote}</p>
          </div>
        </div>
      )}
    </div>
  )
}
