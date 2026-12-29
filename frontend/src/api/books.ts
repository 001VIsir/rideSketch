import { request, post, api, nickname } from './http'

export type Mode = 'riding' | 'walking'
export type Provider = 'westlake' | 'tianditu'
export interface Place { name: string; lng: number; lat: number }
export interface Leg {
  start: number
  end: number
  distanceMeters: number
  durationSeconds: number
  directions: string[]
}
export interface Book {
  title: string
  provider: Provider
  mode: Mode
  stops: Place[]
  distanceMeters: number
  durationSeconds: number
  ascentMeters: number | null
  path: number[][]
  legs: Leg[]
  elevations: number[]
  art?: { name: string; source: string; targetKm: number; outline: number[][] } | null
}
export interface Entry { id: number; createdAt: string; book: Book }

export const places = () => request<Place[]>('/roadbooks/places')
export const plan = (provider: Provider, mode: Mode, stops?: string[], prompt?: string, title?: string) =>
  post<Book>('/roadbooks/plan', { provider, mode, stops, prompt, title })

export const artBook = (city: string, pattern: string, description: string, distanceKm: number, rotateDeg: number) =>
  post<Book>('/routes/pattern/ride', { city, pattern, description, distanceKm, rotateDeg })

const localKey = 'rs_guest_library'
const localList = (): Entry[] => JSON.parse(localStorage.getItem(localKey) || '[]')

export async function saveBook(book: Book) {
  if (nickname.value) return post<Entry>('/roadbooks', book)
  const entry = { book, id: Date.now(), createdAt: new Date().toISOString() }
  localStorage.setItem(localKey, JSON.stringify([entry, ...localList()]))
  return entry
}

export async function listBooks() {
  return nickname.value ? request<Entry[]>('/roadbooks') : localList()
}

export async function removeBook(id: number) {
  if (nickname.value) await request('/roadbooks/' + id, { method: 'DELETE' })
  else localStorage.setItem(localKey, JSON.stringify(localList().filter(e => e.id !== id)))
}

export async function exportBook(book: Book) {
  const body = await post<string>('/roadbooks/gpx', book)
  const url = URL.createObjectURL(new Blob([body], { type: 'application/gpx+xml' }))
  const link = document.createElement('a')
  link.download = book.title + '.gpx'
  link.href = url
  link.click()
  setTimeout(() => URL.revokeObjectURL(url), 5000)
}

export type ToolStep = { name: string; step: number; ok: boolean; result: string;
  sources: { title: string; text: string }[] }
type AgentEvent = {type: 'route'; content: Book} | {type: 'error' | 'token'; content: string}
  | {type: 'tool_start'; content: Pick<ToolStep, 'name'|'step'>}
  | {type: 'tool_end'; content: ToolStep} | {type: 'done' | 'meta'}

export async function chat(message: string, session_id: string, provider: Provider, signal: AbortSignal,
                           receive: (event: AgentEvent) => void) {
  const response = await api('/agent/chat', {
    method: 'POST', headers: { Accept: 'text/event-stream' },
    body: JSON.stringify({ message, session_id, provider }), signal,
  })
  if (!response.body || !response.ok || !response.headers.get('content-type')?.includes('event-stream'))
    throw new Error('对话服务未就绪，可切换至快捷规划')
  const reader = response.body.pipeThrough(new TextDecoderStream()).getReader()
  let buffer = ''
  try {
    while (true) {
      const {done, value} = await reader.read()
      buffer += value || ''
      const lines = buffer.split(/\r?\n/)
      buffer = done ? '' : lines.pop() || ''
      for (const line of lines) {
        if (!line.startsWith('data:')) continue
        const evt: AgentEvent = JSON.parse(line.slice(5))
        if (evt.type === 'error') throw new Error(evt.content)
        receive(evt)
        if (evt.type === 'done') return
      }
      if (done) throw new Error('对话连接中断')
    }
  } finally {
    await reader.cancel()
  }
}
