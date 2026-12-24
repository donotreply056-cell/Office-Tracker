import { useEffect } from 'react'
import { CircleMarker, MapContainer, Polyline, Popup, TileLayer, useMap } from 'react-leaflet'
import type { LatLngBoundsExpression, LatLngExpression } from 'leaflet'
import type { RoutePoint } from '../lib/types'

const tileUrl = import.meta.env.VITE_MAP_TILE_URL as string | undefined
const tileAttribution = import.meta.env.VITE_MAP_ATTRIBUTION as string | undefined

function FitRoute({ positions }: { positions: LatLngExpression[] }) {
  const map = useMap()
  useEffect(() => {
    if (positions.length === 1) {
      map.setView(positions[0], 14)
    } else if (positions.length > 1) {
      map.fitBounds(positions as LatLngBoundsExpression, { padding: [32, 32] })
    }
  }, [map, positions])
  return null
}

export function RouteMap({ points }: { points: RoutePoint[] }) {
  const positions = points.map(
    (point): LatLngExpression => [Number(point.latitude), Number(point.longitude)],
  )
  if (positions.length === 0) {
    return <div className="grid min-h-80 place-items-center rounded-2xl bg-slate-100 text-sm text-slate-500">No location points were received for this session.</div>
  }
  const center = positions[0]
  return (
    <div className="relative">
      <MapContainer center={center} zoom={12} scrollWheelZoom={false}>
        {tileUrl && <TileLayer attribution={tileAttribution || ''} url={tileUrl} />}
        <FitRoute positions={positions} />
        <Polyline positions={positions} pathOptions={{ color: '#13845f', weight: 4, opacity: 0.85 }} />
        {points.map((point, index) => (
          <CircleMarker
            key={point.id}
            center={positions[index]}
            radius={index === 0 || index === points.length - 1 ? 7 : 4}
            pathOptions={{
              color: point.excluded_reason ? '#be123c' : '#14532d',
              fillColor: point.excluded_reason ? '#fb7185' : '#34d399',
              fillOpacity: 0.9,
            }}
          >
            <Popup>
              <div className="text-xs">
                <div className="font-semibold">Point {point.sequence_number}</div>
                <div>{new Date(point.recorded_at).toLocaleString()}</div>
                <div>Accuracy: {point.accuracy_m} m</div>
                {point.excluded_reason && <div>Excluded: {point.excluded_reason.replaceAll('_', ' ')}</div>}
              </div>
            </Popup>
          </CircleMarker>
        ))}
      </MapContainer>
      {!tileUrl && (
        <div className="pointer-events-none absolute bottom-3 left-3 z-[1000] rounded-lg bg-white/95 px-3 py-2 text-xs text-slate-600 shadow">
          Configure an approved map tile provider to show map tiles.
        </div>
      )}
    </div>
  )
}
