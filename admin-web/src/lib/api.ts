import type {
  ApiErrorPayload,
  LoginResponse,
  Profile,
  TokenResponse,
} from './types'

const API_BASE_URL = (import.meta.env.VITE_API_BASE_URL || 'http://127.0.0.1:8000/api/v1').replace(
  /\/$/,
  '',
)
const REFRESH_TOKEN_KEY = 'officetrack_refresh_token'
const DEVICE_ID_KEY = 'officetrack_web_device_id'

let accessToken: string | null = null
let refreshInFlight: Promise<boolean> | null = null
const unauthorizedEvent = 'officetrack:unauthorized'

function notifyUnauthorized(): void {
  window.dispatchEvent(new Event(unauthorizedEvent))
}

export class ApiError extends Error {
  readonly status: number

  constructor(
    status: number,
    message: string,
  ) {
    super(message)
    this.name = 'ApiError'
    this.status = status
  }
}

export function getWebDeviceId(): string {
  const existing = window.localStorage.getItem(DEVICE_ID_KEY)
  if (existing) return existing
  const deviceId = window.crypto.randomUUID()
  window.localStorage.setItem(DEVICE_ID_KEY, deviceId)
  return deviceId
}

export function clearSessionTokens(): void {
  accessToken = null
  window.sessionStorage.removeItem(REFRESH_TOKEN_KEY)
}

export function setSessionTokens(access: string, refresh: string): void {
  accessToken = access
  window.sessionStorage.setItem(REFRESH_TOKEN_KEY, refresh)
}

async function errorFromResponse(response: Response): Promise<ApiError> {
  const text = await response.text()
  let message = response.statusText || 'Request failed'
  if (text) {
    try {
      const payload = JSON.parse(text) as ApiErrorPayload
      if (typeof payload.detail === 'string') {
        message = payload.detail
      } else if (Array.isArray(payload.detail)) {
        message = payload.detail.map((item) => item.msg || 'Invalid input').join('; ')
      } else {
        message = text
      }
    } catch (error) {
      if (!(error instanceof SyntaxError)) throw error
      message = text
    }
  }
  return new ApiError(response.status, message)
}

async function renewAccessToken(): Promise<boolean> {
  if (refreshInFlight) return refreshInFlight
  const refreshToken = window.sessionStorage.getItem(REFRESH_TOKEN_KEY)
  if (!refreshToken) return false

  refreshInFlight = (async () => {
    const response = await fetch(`${API_BASE_URL}/auth/refresh`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ refresh_token: refreshToken, device_id: getWebDeviceId() }),
    })
    if (response.status === 401) {
      clearSessionTokens()
      return false
    }
    if (!response.ok) throw await errorFromResponse(response)
    const tokens = (await response.json()) as TokenResponse
    setSessionTokens(tokens.access_token, tokens.refresh_token)
    return true
  })()

  try {
    return await refreshInFlight
  } finally {
    refreshInFlight = null
  }
}

export interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  body?: unknown
  authenticated?: boolean
  retryUnauthorized?: boolean
}

export async function apiRequest<T>(
  path: string,
  options: RequestOptions = {},
): Promise<T> {
  const authenticated = options.authenticated !== false
  const headers = new Headers()
  if (options.body !== undefined) headers.set('Content-Type', 'application/json')
  if (authenticated && accessToken) headers.set('Authorization', `Bearer ${accessToken}`)

  const response = await fetch(`${API_BASE_URL}${path}`, {
    method: options.method || 'GET',
    headers,
    body: options.body === undefined ? undefined : JSON.stringify(options.body),
  })

  if (response.status === 401 && authenticated) {
    if (options.retryUnauthorized !== false && (await renewAccessToken())) {
      return apiRequest<T>(path, { ...options, retryUnauthorized: false })
    }
    clearSessionTokens()
    notifyUnauthorized()
  }
  if (!response.ok) throw await errorFromResponse(response)
  if (response.status === 204) return undefined as T
  return (await response.json()) as T
}

export async function apiBlob(path: string): Promise<Blob> {
  const send = async (retry: boolean): Promise<Response> => {
    const headers = new Headers()
    if (accessToken) headers.set('Authorization', `Bearer ${accessToken}`)
    const response = await fetch(`${API_BASE_URL}${path}`, { headers })
    if (response.status === 401 && retry && (await renewAccessToken())) {
      return send(false)
    }
    return response
  }

  const response = await send(true)
  if (response.status === 401) {
    clearSessionTokens()
    notifyUnauthorized()
  }
  if (!response.ok) throw await errorFromResponse(response)
  return response.blob()
}

export async function login(
  username: string,
  password: string,
): Promise<Profile> {
  const tokens = await apiRequest<LoginResponse>('/auth/login', {
    method: 'POST',
    authenticated: false,
    body: { username, password, device_id: getWebDeviceId(), platform: 'Web' },
  })
  setSessionTokens(tokens.access_token, tokens.refresh_token)
  return apiRequest<Profile>('/auth/me')
}

export async function restoreProfile(): Promise<Profile | null> {
  if (!(await renewAccessToken())) return null
  return apiRequest<Profile>('/auth/me')
}

export async function logout(): Promise<void> {
  try {
    await apiRequest<void>('/auth/logout', { method: 'POST' })
  } finally {
    clearSessionTokens()
  }
}
