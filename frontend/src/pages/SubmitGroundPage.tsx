import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useMutation, useQuery } from '@tanstack/react-query'
import { groundsApi, sportsApi } from '@/api/endpoints'
import { ApiRequestError } from '@/api/client'
import { useGeolocation } from '@/hooks/useGeolocation'
import { MapView } from '@/components/MapView'
import type { NearbyGround } from '@/types/api'

export function SubmitGroundPage() {
  const navigate = useNavigate()
  const { coords } = useGeolocation()
  const fallbackCenter = coords ?? { lat: 37.5485, lng: -121.9886 }

  const [name, setName] = useState('')
  const [addressLine, setAddressLine] = useState('')
  const [city, setCity] = useState('')
  const [region, setRegion] = useState('')
  const [pin, setPin] = useState<{ lat: number; lng: number }>(fallbackCenter)
  const [selectedSports, setSelectedSports] = useState<Record<number, number>>({})
  const [amenities, setAmenities] = useState({
    hasLighting: false,
    hasParking: false,
    hasRestrooms: false,
    hasWater: false,
  })
  const [isFree, setIsFree] = useState(true)
  const [costNote, setCostNote] = useState('')
  const [description, setDescription] = useState('')
  const [confirmedPublic, setConfirmedPublic] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [duplicates, setDuplicates] = useState<NearbyGround[] | null>(null)

  const { data: sports } = useQuery({ queryKey: ['sports'], queryFn: sportsApi.list })

  const submit = useMutation({
    mutationFn: () =>
      groundsApi.submit({
        name: name.trim(),
        description: description.trim() || null,
        addressLine: addressLine.trim() || null,
        city: city.trim() || null,
        region: region.trim() || null,
        country: 'United States',
        latitude: pin.lat,
        longitude: pin.lng,
        ...amenities,
        isFree,
        costNote: isFree ? null : costNote.trim() || null,
        photoUrls: [],
        sports: Object.entries(selectedSports).map(([sportId, courtCount]) => ({
          sportId: Number(sportId),
          courtCount,
        })),
        confirmedPublicVenue: true,
      }),
    onSuccess: (res) => {
      setDuplicates(res.possibleDuplicates)
      if (res.possibleDuplicates.length === 0) {
        navigate('/grounds')
      }
    },
    onError: (e) =>
      setError(e instanceof ApiRequestError ? e.message : 'Could not submit that ground'),
  })

  const toggleSport = (id: number) => {
    setSelectedSports((prev) => {
      const next = { ...prev }
      if (id in next) delete next[id]
      else next[id] = 1
      return next
    })
  }

  const ready =
    name.trim().length >= 3 && Object.keys(selectedSports).length > 0 && confirmedPublic

  if (duplicates && duplicates.length > 0) {
    return (
      <div className="mx-auto max-w-xl">
        <div className="card border-amber-200 bg-amber-50">
          <h1 className="text-lg font-bold text-amber-900">Submitted — with a note</h1>
          <p className="mt-2 text-sm text-amber-900">
            Thanks. There {duplicates.length === 1 ? 'is' : 'are'} already{' '}
            {duplicates.length === 1 ? 'a ground' : 'grounds'} very close to your pin, so a
            moderator will check whether it&rsquo;s the same place:
          </p>
          <ul className="mt-3 space-y-1">
            {duplicates.map((d) => (
              <li key={d.id} className="text-sm text-amber-900">
                <strong>{d.name}</strong> — {Math.round(d.distanceMetres)} m away
              </li>
            ))}
          </ul>
          <button onClick={() => navigate('/grounds')} className="btn-primary mt-4">
            Back to grounds
          </button>
        </div>
      </div>
    )
  }

  return (
    <div className="mx-auto max-w-xl">
      <h1 className="text-2xl font-bold">Add a ground</h1>
      <p className="mt-1 text-sm text-slate-600">
        Scouted a good court or pitch? Add it so everyone can find it. A moderator checks each one
        before it goes live.
      </p>

      <form
        className="mt-6 space-y-4"
        onSubmit={(e) => {
          e.preventDefault()
          setError(null)
          if (ready) submit.mutate()
        }}
      >
        <div>
          <label htmlFor="name" className="label">
            Name of the ground
          </label>
          <input
            id="name"
            className="input"
            placeholder="Central Park Basketball Courts"
            value={name}
            onChange={(e) => setName(e.target.value)}
          />
        </div>

        <div>
          <span className="label">Which sports can you play here?</span>
          <div className="flex flex-wrap gap-2">
            {sports
              ?.filter((s) => s.status === 'APPROVED')
              .map((s) => (
                <button
                  key={s.id}
                  type="button"
                  onClick={() => toggleSport(s.id)}
                  className={`rounded-full px-3 py-1.5 text-sm font-medium ${
                    s.id in selectedSports
                      ? 'bg-brand-600 text-white'
                      : 'border border-slate-300 bg-white text-slate-700'
                  }`}
                >
                  {s.name}
                </button>
              ))}
          </div>
          <p className="mt-1 text-xs text-slate-500">
            One venue can host several — a campus with a hall, a court and a field is a single
            ground.
          </p>
        </div>

        {Object.keys(selectedSports).length > 0 && (
          <div className="rounded-lg bg-slate-50 p-3">
            <p className="text-xs font-medium text-slate-600">How many courts/pitches each?</p>
            <div className="mt-2 space-y-2">
              {Object.entries(selectedSports).map(([id, count]) => {
                const sport = sports?.find((s) => s.id === Number(id))
                return (
                  <div key={id} className="flex items-center gap-2">
                    <label htmlFor={`ct-${id}`} className="flex-1 text-sm">
                      {sport?.name}
                    </label>
                    <input
                      id={`ct-${id}`}
                      type="number"
                      min={1}
                      max={50}
                      value={count}
                      onChange={(e) =>
                        setSelectedSports((p) => ({ ...p, [Number(id)]: Number(e.target.value) }))
                      }
                      className="w-20 rounded-lg border border-slate-300 px-2 py-1 text-sm"
                    />
                  </div>
                )
              })}
            </div>
          </div>
        )}

        <div>
          <span className="label">Drop a pin on the exact spot</span>
          <MapView
            center={pin}
            zoom={15}
            height="280px"
            pin={pin}
            onPinChange={(lat, lng) => setPin({ lat, lng })}
          />
          <p className="mt-1 text-xs text-slate-500">
            Tap the map or drag the marker. Coordinates: {pin.lat.toFixed(5)},{' '}
            {pin.lng.toFixed(5)}
          </p>
        </div>

        <div>
          <label htmlFor="address" className="label">
            Address <span className="font-normal text-slate-400">(optional)</span>
          </label>
          <input
            id="address"
            className="input"
            value={addressLine}
            onChange={(e) => setAddressLine(e.target.value)}
          />
        </div>

        <div className="grid gap-4 sm:grid-cols-2">
          <div>
            <label htmlFor="city" className="label">
              City
            </label>
            <input
              id="city"
              className="input"
              value={city}
              onChange={(e) => setCity(e.target.value)}
            />
          </div>
          <div>
            <label htmlFor="region" className="label">
              State / region
            </label>
            <input
              id="region"
              className="input"
              value={region}
              onChange={(e) => setRegion(e.target.value)}
            />
          </div>
        </div>

        <fieldset>
          <legend className="label">What&rsquo;s there?</legend>
          <div className="grid grid-cols-2 gap-2">
            {(
              [
                ['hasLighting', 'Floodlights'],
                ['hasParking', 'Parking'],
                ['hasRestrooms', 'Restrooms'],
                ['hasWater', 'Drinking water'],
              ] as const
            ).map(([key, label]) => (
              <label key={key} className="flex cursor-pointer items-center gap-2 text-sm">
                <input
                  type="checkbox"
                  checked={amenities[key]}
                  onChange={(e) => setAmenities((a) => ({ ...a, [key]: e.target.checked }))}
                  className="h-4 w-4 rounded border-slate-400 text-brand-600"
                />
                {label}
              </label>
            ))}
          </div>
        </fieldset>

        <div>
          <label className="flex cursor-pointer items-center gap-2 text-sm">
            <input
              type="checkbox"
              checked={isFree}
              onChange={(e) => setIsFree(e.target.checked)}
              className="h-4 w-4 rounded border-slate-400 text-brand-600"
            />
            Free to use
          </label>
          {!isFree && (
            <input
              className="input mt-2"
              placeholder="$15/hour per court, book ahead"
              value={costNote}
              onChange={(e) => setCostNote(e.target.value)}
            />
          )}
        </div>

        <div>
          <label htmlFor="desc" className="label">
            Anything worth knowing? <span className="font-normal text-slate-400">(optional)</span>
          </label>
          <textarea
            id="desc"
            rows={3}
            className="input"
            placeholder="Surface is a bit worn at the north end. Gets busy after 6pm."
            value={description}
            onChange={(e) => setDescription(e.target.value)}
          />
        </div>

        {/* Safety rule, stated plainly rather than buried in fine print */}
        <div className="rounded-xl border border-amber-200 bg-amber-50 p-4">
          <label className="flex cursor-pointer items-start gap-3">
            <input
              type="checkbox"
              checked={confirmedPublic}
              onChange={(e) => setConfirmedPublic(e.target.checked)}
              className="mt-0.5 h-5 w-5 shrink-0 rounded border-slate-400 text-brand-600"
            />
            <span className="text-sm text-slate-800">
              This is a <strong>public venue</strong> — a park, school, community court or
              commercial facility. It is not a private residence or anywhere people can&rsquo;t
              lawfully turn up and play.
            </span>
          </label>
        </div>

        {error && (
          <div role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-700">
            {error}
          </div>
        )}

        <button type="submit" className="btn-primary w-full" disabled={!ready || submit.isPending}>
          {submit.isPending ? 'Submitting…' : 'Submit for review'}
        </button>
      </form>
    </div>
  )
}
