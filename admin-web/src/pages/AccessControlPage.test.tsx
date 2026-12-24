import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { apiRequest } from '../lib/api'
import { AccessControlPage } from './AccessControlPage'

vi.mock('../lib/api', () => ({
  apiRequest: vi.fn(),
  apiBlob: vi.fn(),
  getWebDeviceId: vi.fn(() => 'web-device'),
}))

const role = {
  id: 'role-1',
  name: 'Attendance Reviewer',
  description: 'Review attendance only.',
  permissions: ['attendance.read'],
  assigned_users: 0,
}
const account = {
  id: 'user-1',
  username: 'hr.user',
  name: 'HR User',
  role: 'HR_ADMIN' as const,
  active: true,
  access_role_id: null,
  access_role_name: null,
}

function renderPage() {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  })
  return render(
    <QueryClientProvider client={client}>
      <AccessControlPage />
    </QueryClientProvider>,
  )
}

describe('access control settings', () => {
  afterEach(() => {
    cleanup()
    vi.restoreAllMocks()
  })

  beforeEach(() => {
    vi.mocked(apiRequest).mockReset()
    vi.mocked(apiRequest).mockImplementation(async (path) => {
      if (path.endsWith('/permissions')) {
        return [{
          key: 'attendance.read',
          label: 'View attendance',
          description: 'View attendance events.',
          group: 'Attendance',
        }] as never
      }
      if (path.endsWith('/roles')) return [role] as never
      if (path.endsWith('/users')) return [account] as never
      return role as never
    })
  })

  it('creates a custom role from selected permissions', async () => {
    renderPage()
    fireEvent.change(await screen.findByLabelText('Role name'), {
      target: { value: 'Attendance Reviewer' },
    })
    fireEvent.click(screen.getByRole('checkbox', { name: /View attendance/ }))
    fireEvent.click(screen.getByRole('button', { name: 'Create role' }))

    await waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith(
        '/admin/access-control/roles',
        expect.objectContaining({
          method: 'POST',
          body: expect.objectContaining({
            name: 'Attendance Reviewer',
            permissions: ['attendance.read'],
          }),
        }),
      )
    })
  })

  it('assigns a custom role to an eligible administrator account', async () => {
    renderPage()
    fireEvent.change(await screen.findByLabelText('Access role for hr.user'), {
      target: { value: role.id },
    })

    await waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith(
        '/admin/access-control/users/user-1/role',
        expect.objectContaining({
          method: 'PUT',
          body: { access_role_id: role.id },
        }),
      )
    })
  })
})
