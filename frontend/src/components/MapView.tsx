import { useEffect } from 'react'
import { MapContainer, Marker, Popup, TileLayer, useMap, useMapEvents } from 'react-leaflet'
import L from 'leaflet'
import 'leaflet/dist/leaflet.css'

/**
 * Leaflet's default marker icons are referenced by a relative path that breaks
 * under any bundler. Pointing them at the CDN copies is the standard fix and
 * avoids fighting Vite's asset handling.
 */
const defaultIcon = L.icon({
  iconUrl: 'https://unpkg.com/leaflet@1.9.4/dist/images/marker-icon.png',
  iconRetinaUrl: 'https://unpkg.com/leaflet@1.9.4/dist/images/marker-icon-2x.png',
  shadowUrl: 'https://unpkg.com/leaflet@1.9.4/dist/images/marker-shadow.png',
  iconSize: [25, 41],
  iconAnchor: [12, 41],
  popupAnchor: [1, -34],
  shadowSize: [41, 41],
})
L.Marker.prototype.options.icon = defaultIcon

export interface MapMarker {
  id: number
  lat: number
  lng: number
  title: string
  subtitle?: string
  onClick?: () => void
}

interface Props {
  center: { lat: number; lng: number }
  markers?: MapMarker[]
  height?: string
  zoom?: number
  /** When set, clicking or dragging places a single pin and reports it back. */
  onPinChange?: (lat: number, lng: number) => void
  pin?: { lat: number; lng: number } | null
}

function Recenter({ lat, lng }: { lat: number; lng: number }) {
  const map = useMap()
  useEffect(() => {
    map.setView([lat, lng], map.getZoom())
  }, [lat, lng, map])
  return null
}

function ClickHandler({ onPick }: { onPick: (lat: number, lng: number) => void }) {
  useMapEvents({
    click(e) {
      onPick(e.latlng.lat, e.latlng.lng)
    },
  })
  return null
}

export function MapView({
  center,
  markers = [],
  height = '400px',
  zoom = 12,
  onPinChange,
  pin,
}: Props) {
  return (
    <div className="overflow-hidden rounded-xl border border-slate-200" style={{ height }}>
      <MapContainer
        center={[center.lat, center.lng]}
        zoom={zoom}
        scrollWheelZoom={false}
        style={{ height: '100%', width: '100%' }}
      >
        {/* OpenStreetMap: free, no API key, no billing to lapse mid-demo. */}
        <TileLayer
          attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors'
          url="https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png"
        />
        <Recenter lat={center.lat} lng={center.lng} />

        {onPinChange && <ClickHandler onPick={onPinChange} />}

        {pin && onPinChange && (
          <Marker
            position={[pin.lat, pin.lng]}
            draggable
            eventHandlers={{
              dragend: (e) => {
                const { lat, lng } = e.target.getLatLng()
                onPinChange(lat, lng)
              },
            }}
          >
            <Popup>Drag me onto the exact spot</Popup>
          </Marker>
        )}

        {markers.map((m) => (
          <Marker
            key={m.id}
            position={[m.lat, m.lng]}
            eventHandlers={m.onClick ? { click: m.onClick } : undefined}
          >
            <Popup>
              <strong>{m.title}</strong>
              {m.subtitle && <div className="text-xs text-slate-600">{m.subtitle}</div>}
            </Popup>
          </Marker>
        ))}
      </MapContainer>
    </div>
  )
}
