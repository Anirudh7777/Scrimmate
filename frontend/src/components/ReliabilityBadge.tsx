interface Props {
  score: number
  band?: string
  size?: 'sm' | 'md'
  showLabel?: boolean
}

/**
 * Colour is deliberately not a red/green traffic light.
 *
 * A newcomer sitting at the starting score has done nothing wrong, and
 * painting them amber next to a regular's green frames "new" as "suspect".
 * The scale runs neutral-to-positive, and only a genuine pattern of missing
 * games earns a warning colour.
 */
function styleFor(score: number) {
  if (score >= 90) return 'bg-brand-100 text-brand-800 border-brand-200'
  if (score >= 80) return 'bg-slate-100 text-slate-700 border-slate-200'
  if (score >= 65) return 'bg-amber-50 text-amber-800 border-amber-200'
  return 'bg-red-50 text-red-700 border-red-200'
}

export function ReliabilityBadge({ score, band, size = 'sm', showLabel = false }: Props) {
  const padding = size === 'sm' ? 'px-1.5 py-0.5 text-xs' : 'px-2.5 py-1 text-sm'

  return (
    <span
      className={`inline-flex items-center gap-1 rounded-full border font-medium ${padding} ${styleFor(score)}`}
      title={
        band
          ? `Reliability ${score}/100 — ${band}`
          : `Reliability ${score}/100: how often this player turns up to games they join`
      }
    >
      <span aria-hidden>◆</span>
      {score}
      {showLabel && band && <span className="font-normal opacity-80">· {band}</span>}
    </span>
  )
}
