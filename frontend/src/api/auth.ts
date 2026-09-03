import { request, setAuth } from './http'

export interface UserInfo {
  id: number
  username: string
  email?: string
  nickname?: string
  avatar?: string
}

export async function login(usernameOrEmail: string, password: string) {
  const data = await request<{ token: string; nickname: string; username: string }>('/auth/login', {
    method: 'POST',
    body: JSON.stringify({ usernameOrEmail, password }),
  })
  setAuth(data.token, data.nickname || data.username)
  return data
}

export async function register(username: string, email: string, password: string, nickname?: string) {
  return request('/auth/register', {
    method: 'POST',
    body: JSON.stringify({ username, email, password, nickname }),
  })
}

export async function me(): Promise<UserInfo> {
  return request<UserInfo>('/auth/me')
}
