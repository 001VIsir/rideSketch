import { ref } from 'vue'

export const nickname = ref(localStorage.getItem('rs_nickname') || '')
export const getToken = () => localStorage.getItem('rs_token')

export function setAuth(token: string, name: string) {
  localStorage.setItem('rs_token', token)
  localStorage.setItem('rs_nickname', name)
  nickname.value = name
}

export function clearAuth() {
  localStorage.removeItem('rs_token')
  localStorage.removeItem('rs_nickname')
  nickname.value = ''
}

export async function api(path: string, options: RequestInit = {}) {
  const headers = new Headers(options.headers)
  if (options.body) headers.set('Content-Type', 'application/json')
  const token = getToken()
  if (token) headers.set('Authorization', 'Bearer ' + token)
  const response = await fetch('/api/v2' + path, { ...options, headers })
  if (response.status === 401) {
    if (getToken() === token) clearAuth()
    throw new Error('请重新登录后再试')
  }
  if (response.status >= 500) throw new Error('路书服务暂时不可用，请检查 Java 后端')
  return response
}

export async function request<T>(path: string, options: RequestInit = {}): Promise<T> {
  const resp = await api(path, options)
  if (!resp.headers.get('content-type')?.includes('json')) throw new Error('请先启动 Java 路书服务')
  const json = await resp.json()
  if (!resp.ok || !json.success) throw new Error(json.message || '请求失败')
  return json.data
}

export const post = <T>(path: string, body: unknown) =>
  request<T>(path, { method: 'POST', body: JSON.stringify(body) })
