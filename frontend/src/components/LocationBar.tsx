import { useState } from 'react'
import { QUICK_LOCATIONS, type Coords } from '@/hooks/useGeolocation'

interface Props {
  coords: Coords | null
  permission: string
  onRequest: () => void
  onManual: (c: Coords) => void
  radiusKm: number
  onRadiusChange: (km: number) => void
}

export function LocationBar({
  coords,
  permission,
  onRequest,
  onManual,
  radiusKm,
  onRadiusChange,
}: Props) {
  const [showPicker, setShowPicker] = useState(false)

  if (!coords) {
    return (
      <div className="card">
        <h2 className="font-semibold">Where are you playing?</h2>
        <p className="mt-1 text-sm text-slate-600">
          We&rsquo;ll show games near you. Your location is used for this search only — we never
          store a history of where you&rsquo;ve been.
        </p>

        <div className="mt-3 flex flex-col gap-2 sm:flex-row">
          <button
            onClick={onRequest}
            disabled={permission === 'prompting'}
            className="btn-primary"
          >
            {permission === 'prompting' ? 'Locating…' : 'Use my location'}
          </button>
          <button onClick={() => setShowPicker((v) => !v)} className="btn-secondary">
            Pick a city instead
          </button>
        </div>

        {permission === 'denied' && (
          <p className="mt-2 text-sm text-amber-700">
            No problem — pick a city below and everything works the same.
          </p>
        )}
        {permission === 'unavailable' && (
          <p className="mt-2 text-sm text-amber-700">
            Your browser doesn&rsquo;t support location. Pick a city below.
          </p>
        )}

        {(showPicker || permission === 'denied' || permission === 'unavailable') && (
          <div className="mt-3 flex flex-wrap gap-2">
            {QUICK_LOCATIONS.map((loc) => (
              <button
                key={loc.label}
                onClick={() => onManual(loc)}
                className="rounded-full border border-slate-300 px-3 py-1.5 text-sm hover:bg-slate-50"
              >
                {loc.label}
              </button>
            ))}
          </div>
        )}
      </div>
    )
  }

  return (
    <div className="flex flex-wrap items-center gap-3 rounded-xl border border-slate-200 bg-white px-4 py-3">
      <div className="flex items-center gap-2 text-sm">
        <span aria-hidden>📍</span>
        <span className="font-medium">{coords.label ?? 'Your location'}</span>
      </div>

      <div className="ml-auto flex items-center gap-2">
        <label htmlFor="radius" className="text-xs text-slate-500">
          Within
        </label>
        <select
          id="radius"
          value={radiusKm}
          onChange={(e) => onRadiusChange(Number(e.target.value))}
          className="rounded-lg border border-slate-300 px-2 py-1 text-sm"
        >
          {[5, 10, 25, 50, 100].map((km) => (
            <option key={km} value={km}>
              {km} km
            </option>
          ))}
        </select>
        <button
          onClick={() => setShowPicker((v) => !v)}
          className="text-sm font-medium text-brand-700 underline"
        >
          Change
        </button>
      </div>

      {showPicker && (
        <div className="flex w-full flex-wrap gap-2 border-t border-slate-100 pt-3">
          <button onClick={onRequest} className="btn-secondary !py-1.5 text-xs">
            Use my location
          </button>
          {QUICK_LOCATIONS.map((loc) => (
            <button
              key={loc.label}
              onClick={() => {
                onManual(loc)
                setShowPicker(false)
              }}
              className="rounded-full border border-slate-300 px-3 py-1.5 text-xs hover:bg-slate-50"
            >
              {loc.label}
            </button>
          ))}
        </div>
      )}
    </div>
  )
}
