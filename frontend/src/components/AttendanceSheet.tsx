import { useEffect, useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { eventsApi } from '@/api/endpoints'
import { ApiRequestError } from '@/api/client'
import { ReliabilityBadge } from './ReliabilityBadge'
import type { AttendanceValue } from '@/types/api'

/**
 * The host's post-game attendance sheet.
 *
 * <p>Two deliberate choices in the interaction. Everyone defaults to
 * <b>Attended</b>, because that is what usually happens and a sheet that
 * starts blank invites a host to mark only the person who annoyed them.
 * And nothing is submitted until Save, so a mis-tap isn't instantly written
 * to someone's permanent record.
 */
export function AttendanceSheet({ eventId }: { eventId: number }) {
  const queryClient = useQueryClient()
  const [marks, setMarks] = useState<Record<number, AttendanceValue>>({})
  const [banner, setBanner] = useState<{ ok: boolean; text: string } | null>(null)

  const { data: rows, isLoading } = useQuery({
    queryKey: ['attendance', eventId],
    queryFn: () => eventsApi.attendanceSheet(eventId),
  })

  // Default everyone to ATTENDED once the sheet loads.
  useEffect(() => {
    if (!rows) return
    setMarks((prev) => {
      const next = { ...prev }
      rows.forEach((r) => {
        if (next[r.userId] === undefined) {
          next[r.userId] = r.attendance === 'PENDING' ? 'ATTENDED' : r.attendance
        }
      })
      return next
    })
  }, [rows])

  const save = useMutation({
    mutationFn: () =>
      eventsApi.markAttendance(
        eventId,
        (rows ?? [])
          .filter((r) => r.attendance === 'PENDING' && !r.isHost)
          .map((r) => ({ userId: r.userId, attendance: marks[r.userId] ?? 'ATTENDED' })),
      ),
    onSuccess: () => {
      setBanner({ ok: true, text: 'Saved. Player scores have been updated.' })
      queryClient.invalidateQueries({ queryKey: ['attendance', eventId] })
      queryClient.invalidateQueries({ queryKey: ['event', eventId] })
    },
    onError: (e) =>
      setBanner({
        ok: false,
        text: e instanceof ApiRequestError ? e.message : 'Could not save attendance',
      }),
  })

  if (isLoading) return <p className="text-sm text-slate-500">Loading roster…</p>
  if (!rows?.length) return null

  const unmarked = rows.filter((r) => r.attendance === 'PENDING' && !r.isHost)
  const alreadyMarked = rows.filter((r) => r.attendance !== 'PENDING')

  return (
    <div className="card">
      <h2 className="font-semibold">Who turned up?</h2>
      <p className="mt-1 text-sm text-slate-600">
        This is the only thing that changes a player&rsquo;s reliability score. Anyone you
        don&rsquo;t mark is excused — nobody is penalised by default.
      </p>

      {banner && (
        <div
          role="status"
          className={`mt-3 rounded-lg p-3 text-sm ${
            banner.ok ? 'bg-brand-50 text-brand-900' : 'bg-red-50 text-red-700'
          }`}
        >
          {banner.text}
        </div>
      )}

      {unmarked.length > 0 && (
        <>
          <ul className="mt-4 divide-y divide-slate-100">
            {unmarked.map((row) => (
              <li key={row.userId} className="flex flex-wrap items-center gap-2 py-2.5">
                <span className="flex h-8 w-8 items-center justify-center rounded-full bg-slate-200 text-sm font-medium text-slate-600">
                  {row.displayName.charAt(0).toUpperCase()}
                </span>
                <span className="flex-1 text-sm">{row.displayName}</span>
                <ReliabilityBadge score={row.reliabilityScore} />

                <div className="flex rounded-lg border border-slate-300 p-0.5">
                  {(
                    [
                      ['ATTENDED', 'Turned up'],
                      ['NO_SHOW', 'No-show'],
                      ['EXCUSED', 'Excused'],
                    ] as const
                  ).map(([value, label]) => (
                    <button
                      key={value}
                      type="button"
                      onClick={() => setMarks((m) => ({ ...m, [row.userId]: value }))}
                      className={`rounded px-2.5 py-1 text-xs font-medium transition-colors ${
                        marks[row.userId] === value
                          ? value === 'NO_SHOW'
                            ? 'bg-red-600 text-white'
                            : value === 'EXCUSED'
                              ? 'bg-slate-600 text-white'
                              : 'bg-brand-600 text-white'
                          : 'text-slate-600 hover:bg-slate-50'
                      }`}
                    >
                      {label}
                    </button>
                  ))}
                </div>
              </li>
            ))}
          </ul>

          <p className="mt-3 text-xs text-slate-500">
            &ldquo;Excused&rdquo; is for when someone had a genuine reason — it counts neither
            way.
          </p>

          <button
            onClick={() => save.mutate()}
            disabled={save.isPending}
            className="btn-primary mt-4"
          >
            {save.isPending ? 'Saving…' : `Save attendance for ${unmarked.length} player${unmarked.length === 1 ? '' : 's'}`}
          </button>
        </>
      )}

      {alreadyMarked.length > 0 && (
        <div className="mt-4 border-t border-slate-100 pt-3">
          <p className="text-xs font-medium uppercase tracking-wide text-slate-400">
            Already recorded
          </p>
          <ul className="mt-2 space-y-1">
            {alreadyMarked.map((row) => (
              <li key={row.userId} className="flex items-center gap-2 text-sm text-slate-600">
                <span>{row.displayName}</span>
                <span
                  className={`rounded px-1.5 py-0.5 text-xs ${
                    row.attendance === 'NO_SHOW'
                      ? 'bg-red-100 text-red-700'
                      : row.attendance === 'ATTENDED'
                        ? 'bg-brand-100 text-brand-800'
                        : 'bg-slate-100 text-slate-600'
                  }`}
                >
                  {row.attendance.replace('_', ' ').toLowerCase()}
                </span>
              </li>
            ))}
          </ul>
          <p className="mt-2 text-xs text-slate-400">
            Recorded outcomes can&rsquo;t be changed — they&rsquo;ve already counted towards
            someone&rsquo;s score.
          </p>
        </div>
      )}
    </div>
  )
}
