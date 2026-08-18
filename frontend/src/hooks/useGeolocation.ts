import { useCallback, useEffect, useState } from 'react'

export interface Coords {
  lat: number
  lng: number
  label?: string
}

type PermissionState = 'idle' | 'prompting' | 'granted' | 'denied' | 'unavailable'

const STORAGE_KEY = 'scrimmate.lastLocation'

/**
 * Location, with a manual fallback that is a first-class path rather than an
 * error state.
 *
 * Denying location permission must never block the app — plenty of people
 * decline on principle, and an app that shows a dead screen to those users has
 * simply lost them. A denied prompt falls through to city search, and the last
 * chosen location is remembered so returning users skip the whole dance.
 *
 * We deliberately do NOT send coordinates anywhere except as query parameters
 * on a feed request. No breadcrumb trail is ever persisted server-side.
 */
export function useGeolocation() {
  const [coords, setCoords] = useState<Coords | null>(null)
  const [permission, setPermission] = useState<PermissionState>('idle')

  // Restore the last location so a refresh doesn't re-prompt.
  useEffect(() => {
    const stored = localStorage.getItem(STORAGE_KEY)
    if (stored) {
      try {
        setCoords(JSON.parse(stored) as Coords)
        setPermission('granted')
      } catch {
        localStorage.removeItem(STORAGE_KEY)
      }
    }
  }, [])

  const persist = useCallback((next: Coords) => {
    setCoords(next)
    localStorage.setItem(STORAGE_KEY, JSON.stringify(next))
  }, [])

  const request = useCallback(() => {
    if (!('geolocation' in navigator)) {
      setPermission('unavailable')
      return
    }
    setPermission('prompting')
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        persist({
          lat: pos.coords.latitude,
          lng: pos.coords.longitude,
          label: 'Your location',
        })
        setPermission('granted')
      },
      () => {
        // Denied, timed out, or blocked — all lead to the manual path.
        setPermission('denied')
      },
      { enableHighAccuracy: false, timeout: 10_000, maximumAge: 300_000 },
    )
  }, [persist])

  const setManual = useCallback(
    (next: Coords) => {
      persist(next)
      setPermission('granted')
    },
    [persist],
  )

  const clear = useCallback(() => {
    localStorage.removeItem(STORAGE_KEY)
    setCoords(null)
    setPermission('idle')
  }, [])

  return { coords, permission, request, setManual, clear }
}

/** A few starting points so the manual path is one click, not a form. */
export const QUICK_LOCATIONS: Coords[] = [
  { lat: 37.5485, lng: -121.9886, label: 'Fremont, CA' },
  { lat: 37.3382, lng: -121.8863, label: 'San Jose, CA' },
  { lat: 37.7749, lng: -122.4194, label: 'San Francisco, CA' },
  { lat: 37.4419, lng: -122.143, label: 'Palo Alto, CA' },
]
