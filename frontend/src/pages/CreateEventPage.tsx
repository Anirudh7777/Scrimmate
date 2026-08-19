import { useEffect, useMemo, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useMutation, useQuery } from '@tanstack/react-query'
import { eventsApi, groundsApi, sportsApi } from '@/api/endpoints'
import { ApiRequestError } from '@/api/client'
import { useGeolocation } from '@/hooks/useGeolocation'

/** Local datetime-local value → ISO string the API expects. */
function toIso(local: string) {
  return local ? new Date(local).toISOString() : ''
}

function defaultStart() {
  const d = new Date()
  d.setDate(d.getDate() + 1)
  d.setHours(18, 0, 0, 0)
  // datetime-local wants local time without the timezone suffix.
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`
}

export function CreateEventPage() {
  const navigate = useNavigate()
  const { coords } = useGeolocation()

  const [title, setTitle] = useState('')
  const [sportId, setSportId] = useState<number | ''>('')
  const [formatId, setFormatId] = useState<number | ''>('')
  const [groundId, setGroundId] = useState<number | ''>('')
  const [startsAt, setStartsAt] = useState(defaultStart())
  const [durationMin, setDurationMin] = useState(90)
  const [capacity, setCapacity] = useState(10)
  const [minPlayers, setMinPlayers] = useState(4)
  const [skillLevel, setSkillLevel] = useState('ALL_WELCOME')
  const [costPerHead, setCostPerHead] = useState('0')
  const [notes, setNotes] = useState('')
  const [priorityMode, setPriorityMode] = useState<'RELIABILITY' | 'FIRST_COME'>('RELIABILITY')
  const [error, setError] = useState<string | null>(null)

  const { data: sports } = useQuery({ queryKey: ['sports'], queryFn: sportsApi.list })

  const { data: grounds } = useQuery({
    queryKey: ['grounds', coords, sportId],
    queryFn: () =>
      groundsApi.nearby(coords!.lat, coords!.lng, 50, sportId === '' ? undefined : sportId),
    enabled: !!coords,
  })

  const selectedSport = useMemo(
    () => sports?.find((s) => s.id === sportId),
    [sports, sportId],
  )

  /*
   * Picking a sport auto-fills its default format, and picking a format
   * auto-fills capacity. A host choosing Badminton shouldn't have to think
   * about whether to type 4 — but they can still override, because plenty of
   * real games are 3-a-side because that's who turned up.
   */
  useEffect(() => {
    if (!selectedSport) return
    const def = selectedSport.formats.find((f) => f.isDefault) ?? selectedSport.formats[0]
    if (def) {
      setFormatId(def.id)
      setCapacity(def.totalPlayers)
      setMinPlayers(Math.max(2, Math.ceil(def.totalPlayers / 2)))
    } else {
      setFormatId('')
      setCapacity(selectedSport.defaultMaxPlayers)
      setMinPlayers(Math.max(2, selectedSport.defaultMinPlayers))
    }
    setDurationMin(selectedSport.typicalDurationMinutes)
    setGroundId('')
  }, [selectedSport])

  useEffect(() => {
    if (formatId === '' || !selectedSport) return
    const f = selectedSport.formats.find((x) => x.id === formatId)
    if (f) {
      setCapacity(f.totalPlayers)
      setMinPlayers(Math.max(2, Math.ceil(f.totalPlayers / 2)))
    }
  }, [formatId, selectedSport])

  const create = useMutation({
    mutationFn: () => {
      const start = new Date(toIso(startsAt))
      const end = new Date(start.getTime() + durationMin * 60_000)
      return eventsApi.create({
        title: title.trim(),
        sportId,
        sportFormatId: formatId === '' ? null : formatId,
        groundId,
        startsAt: start.toISOString(),
        endsAt: end.toISOString(),
        capacity,
        minPlayers,
        skillLevel,
        costPerHead: Number(costPerHead) || 0,
        currency: 'USD',
        notes: notes.trim() || null,
        priorityMode,
      })
    },
    onSuccess: (event) => navigate(`/events/${event.id}`),
    onError: (e) =>
      setError(e instanceof ApiRequestError ? e.message : 'Could not create the game'),
  })

  const ready = title.trim().length >= 3 && sportId !== '' && groundId !== '' && startsAt

  return (
    <div className="mx-auto max-w-xl">
      <h1 className="text-2xl font-bold">Host a game</h1>
      <p className="mt-1 text-sm text-slate-600">
        Pick a sport and we&rsquo;ll fill in sensible defaults for the rest.
      </p>

      <form
        className="mt-6 space-y-4"
        onSubmit={(e) => {
          e.preventDefault()
          setError(null)
          if (ready) create.mutate()
        }}
      >
        <div>
          <label htmlFor="title" className="label">
            What are you calling it?
          </label>
          <input
            id="title"
            className="input"
            placeholder="Sunday 5-a-side at Fremont Turf"
            value={title}
            onChange={(e) => setTitle(e.target.value)}
          />
        </div>

        <div>
          <label htmlFor="sport" className="label">
            Sport
          </label>
          <select
            id="sport"
            className="input"
            value={sportId}
            onChange={(e) => setSportId(e.target.value === '' ? '' : Number(e.target.value))}
          >
            <option value="">Choose a sport…</option>
            {sports?.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name}
                {s.status === 'PENDING' ? ' (awaiting approval)' : ''}
              </option>
            ))}
          </select>
        </div>

        {selectedSport && selectedSport.formats.length > 0 && (
          <div>
            <label htmlFor="format" className="label">
              Format
            </label>
            <select
              id="format"
              className="input"
              value={formatId}
              onChange={(e) => setFormatId(e.target.value === '' ? '' : Number(e.target.value))}
            >
              {selectedSport.formats.map((f) => (
                <option key={f.id} value={f.id}>
                  {f.name} ({f.totalPlayers} players)
                </option>
              ))}
            </select>
          </div>
        )}

        <div>
          <label htmlFor="ground" className="label">
            Where
          </label>
          {!coords ? (
            <p className="rounded-lg bg-amber-50 p-3 text-sm text-amber-900">
              Set your location on the{' '}
              <Link to="/events" className="font-semibold underline">
                games page
              </Link>{' '}
              first so we can show grounds near you.
            </p>
          ) : (
            <>
              <select
                id="ground"
                className="input"
                value={groundId}
                onChange={(e) => setGroundId(e.target.value === '' ? '' : Number(e.target.value))}
                disabled={sportId === ''}
              >
                <option value="">
                  {sportId === '' ? 'Pick a sport first…' : 'Choose a ground…'}
                </option>
                {grounds?.map((g) => (
                  <option key={g.id} value={g.id}>
                    {g.name}
                    {g.city ? `, ${g.city}` : ''}
                    {g.distanceMetres !== null
                      ? ` — ${(g.distanceMetres / 1000).toFixed(1)} km`
                      : ''}
                  </option>
                ))}
              </select>
              <p className="mt-1 text-xs text-slate-500">
                Only approved grounds that support this sport are listed.{' '}
                <Link to="/grounds/new" className="font-medium text-brand-700 underline">
                  Add a missing one
                </Link>
                .
              </p>
            </>
          )}
        </div>

        <div className="grid gap-4 sm:grid-cols-2">
          <div>
            <label htmlFor="startsAt" className="label">
              Start
            </label>
            <input
              id="startsAt"
              type="datetime-local"
              className="input"
              value={startsAt}
              onChange={(e) => setStartsAt(e.target.value)}
            />
          </div>
          <div>
            <label htmlFor="duration" className="label">
              Duration
            </label>
            <select
              id="duration"
              className="input"
              value={durationMin}
              onChange={(e) => setDurationMin(Number(e.target.value))}
            >
              {[30, 45, 60, 90, 120, 150, 180, 240].map((m) => (
                <option key={m} value={m}>
                  {m >= 60 ? `${m / 60} hr${m >= 120 ? 's' : ''}` : `${m} min`}
                </option>
              ))}
            </select>
          </div>
        </div>

        <div className="grid gap-4 sm:grid-cols-2">
          <div>
            <label htmlFor="capacity" className="label">
              Total players
            </label>
            <input
              id="capacity"
              type="number"
              min={2}
              max={100}
              className="input"
              value={capacity}
              onChange={(e) => setCapacity(Number(e.target.value))}
            />
            <p className="mt-1 text-xs text-slate-500">Including you.</p>
          </div>
          <div>
            <label htmlFor="minPlayers" className="label">
              Minimum to go ahead
            </label>
            <input
              id="minPlayers"
              type="number"
              min={2}
              max={capacity}
              className="input"
              value={minPlayers}
              onChange={(e) => setMinPlayers(Number(e.target.value))}
            />
            <p className="mt-1 text-xs text-slate-500">
              Auto-cancels if fewer sign up by kick-off.
            </p>
          </div>
        </div>

        <div className="grid gap-4 sm:grid-cols-2">
          <div>
            <label htmlFor="skill" className="label">
              Skill level
            </label>
            <select
              id="skill"
              className="input"
              value={skillLevel}
              onChange={(e) => setSkillLevel(e.target.value)}
            >
              <option value="ALL_WELCOME">All welcome</option>
              <option value="BEGINNER">Beginner</option>
              <option value="INTERMEDIATE">Intermediate</option>
              <option value="ADVANCED">Advanced</option>
            </select>
          </div>
          <div>
            <label htmlFor="cost" className="label">
              Cost per head (USD)
            </label>
            <input
              id="cost"
              type="number"
              min={0}
              step="0.5"
              className="input"
              value={costPerHead}
              onChange={(e) => setCostPerHead(e.target.value)}
            />
          </div>
        </div>

        <fieldset>
          <legend className="label">If the game fills up, who gets the next spot?</legend>
          <div className="space-y-2">
            {(
              [
                [
                  'RELIABILITY',
                  'Players who turn up',
                  'Ranks the waitlist by reliability. People who wait longer still climb, so nobody is stuck behind the regulars.',
                ],
                [
                  'FIRST_COME',
                  'First come, first served',
                  'Purely arrival order. Better for beginner sessions, where ranking newcomers below regulars defeats the point.',
                ],
              ] as const
            ).map(([value, label, detail]) => (
              <label
                key={value}
                className={`flex cursor-pointer gap-3 rounded-xl border p-3 ${
                  priorityMode === value
                    ? 'border-brand-400 bg-brand-50'
                    : 'border-slate-200 bg-white'
                }`}
              >
                <input
                  type="radio"
                  name="priorityMode"
                  value={value}
                  checked={priorityMode === value}
                  onChange={() => setPriorityMode(value)}
                  className="mt-0.5 h-4 w-4 text-brand-600"
                />
                <span>
                  <span className="block text-sm font-medium text-slate-800">{label}</span>
                  <span className="block text-xs text-slate-500">{detail}</span>
                </span>
              </label>
            ))}
          </div>
        </fieldset>

        <div>
          <label htmlFor="notes" className="label">
            Anything else? <span className="font-normal text-slate-400">(optional)</span>
          </label>
          <textarea
            id="notes"
            rows={3}
            className="input"
            placeholder="Bring a dark and a light shirt. I'll have two spare rackets."
            value={notes}
            onChange={(e) => setNotes(e.target.value)}
          />
        </div>

        {error && (
          <div role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-700">
            {error}
          </div>
        )}

        <button type="submit" className="btn-primary w-full" disabled={!ready || create.isPending}>
          {create.isPending ? 'Creating…' : 'Create game'}
        </button>
      </form>
    </div>
  )
}
