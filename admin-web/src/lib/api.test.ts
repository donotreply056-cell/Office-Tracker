import { afterEach, describe, expect, it, vi } from 'vitest'
import { clearSessionTokens, login } from './api'

function jsonResponse(body: unknown): Response {
  return new Response(JSON.stringify(body), {
    headers: { 'Content-Type': 'application/json' },
  })
}

describe('admin web login', () => {
  afterEach(() => {
    clearSessionTokens()
    window.localStorage.clear()
    vi.unstubAllGlobals()
  })

  it('uses web login without calling mobile device registration', async () => {
    window.localStorage.setItem('officetrack_web_device_id', 'browser-device')
    const profile = {
      id: 'admin-id',
      name: 'Admin',
      email: 'admin@example.test',
      role: 'SUPER_ADMIN' as const,
      access_role_name: null,
      permissions: ['audit.read'],
    }
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(
        jsonResponse({
          access_token: 'access-token',
          refresh_token: 'refresh-token',
          access_expires_in: 900,
          refresh_expires_in: 3600,
          profile,
        }),
      )
      .mockResolvedValueOnce(jsonResponse(profile))
    vi.stubGlobal('fetch', fetchMock)

    await expect(login('admin', 'secret')).resolves.toEqual(profile)

    expect(fetchMock).toHaveBeenCalledTimes(2)
    expect(fetchMock.mock.calls[0][0]).toContain('/auth/login')
    expect(JSON.parse(String(fetchMock.mock.calls[0][1]?.body))).toEqual({
      username: 'admin',
      password: 'secret',
      device_id: 'browser-device',
      platform: 'Web',
    })
    expect(fetchMock.mock.calls[1][0]).toContain('/auth/me')
    expect(fetchMock.mock.calls.some(([url]) => String(url).includes('/devices/register'))).toBe(
      false,
    )
  })
})
