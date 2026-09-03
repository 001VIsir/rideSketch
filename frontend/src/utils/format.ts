import type { Book } from '../api/books'

export const km = (meters: number) => (meters / 1000).toFixed(1)
export const minutes = (seconds: number) => Math.max(1, Math.round(seconds / 60))
export const loop = (book: Book) => book.stops[0].lng === book.stops[book.stops.length - 1].lng
  && book.stops[0].lat === book.stops[book.stops.length - 1].lat
export const stopIndex = (book: Book, i: number) => i ? book.legs[i - 1].end : 0
export const distanceAt = (book: Book, i: number) => book.legs.slice(0, i).reduce((sum, l) => sum + l.distanceMeters, 0)
export const errorMessage = (e: unknown) => e instanceof Error ? e.message : '操作失败，请重试'
export function distances(path: number[][]) {
  let total = 0
  return path.map(([x, y], i) => {
    if (i) total += Math.hypot((x - path[i-1][0]) * Math.cos(y * Math.PI/180), y - path[i-1][1])
    return total
  })
}
