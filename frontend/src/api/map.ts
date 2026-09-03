import { request } from './http'

export interface MapConfig { webToken: string; geocoding: boolean; regionalRouting: boolean }
export const mapConfig = () => request<MapConfig>('/map/client')

export async function geocode(address: string, city = '') {
  const q = new URLSearchParams({ address })
  if (city) q.set('city', city)
  return request<Array<{ location: string; formattedAddress: string }>>(`/map/geocode?${q}`)
}

export async function planRiding(origin: string, destination: string) {
  const q = new URLSearchParams({ origin, destination })
  return request<{ distanceMeters: number; durationSeconds: number; path: number[][] }>(`/routes/riding?${q}`)
}

export interface PatternTemplate {
  key: string
  name: string
  description: string
  defaultDistanceKm: number
}

export interface PatternStats {
  perimeterKm: number
  targetDistanceKm: number
  bboxWidthKm: number
  bboxHeightKm: number
  areaKm2: number
  pointCount: number
  closed: boolean
}

export interface PatternResult {
  pattern: string
  patternName: string
  distanceKm: number
  center: number[]
  rotateDeg: number
  path: number[][]
  stats: PatternStats
  note: string
}

export async function listPatterns() {
  return request<PatternTemplate[]>('/routes/patterns')
}

export async function genPattern(pattern: string, distanceKm: number, center?: string, rotateDeg?: number) {
  return request<PatternResult>('/routes/pattern', {
    method: 'POST',
    body: JSON.stringify({ pattern, distanceKm, center, rotateDeg }),
  })
}
