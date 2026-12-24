import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { MemoryRouter } from 'react-router-dom'
import { apiRequest } from '../lib/api'
import type { AttendanceEvent, Employee, TrackingSession } from '../lib/types'
import { AttendancePage, TrackingPage } from './OperationsPages'

vi.mock('../lib/api', () => ({
  apiRequest: vi.fn(),
}))

vi.mock('../auth/useAuth', () => ({
  useAuth: () => ({
    state: {
      status: 'signed-in',
      profile: { permissions: ['employees.read', 'tracking.read', 'attendance.read'] },
    },
  }),
}))

vi.mock('../components/RouteMap', () => ({
  RouteMap: () => null,
}))

const session: TrackingSession = {
  id: 'tracking-session-1',
  user_id: 'login-user-id',
  employee_id: 'employee-1',
  employee_name: 'Ada Employee',
  started_at: '2026-03-01T09:00:00Z',
  last_received_at: '2026-03-01T09:15:00Z',
  stale: false,
  status: 'active',
  validated_distance_km: 1.25,
}

const employee: Employee = {
  id: 'employee-1',
  employee_code: 'EMP-001',
  full_name: 'Ada Employee',
  email: 'ada@example.test',
  department_id: null,
  manager_id: null,
  active: true,
}

const attendanceEvent: AttendanceEvent = {
  id: 'attendance-event-1',
  employee_id: employee.id,
  employee_name: employee.full_name,
  event_type: 'SIGN_IN',
  device_timestamp: new Date().toISOString(),
  received_at: new Date().toISOString(),
  latitude: 12.9716,
  longitude: 77.5946,
  accuracy_m: 12,
  attachment_id: null,
}

function renderPage() {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  })
  return render(
    <MemoryRouter>
      <QueryClientProvider client={client}>
        <TrackingPage />
      </QueryClientProvider>
    </MemoryRouter>,
  )
}

function renderAttendancePage() {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  })
  return render(
    <MemoryRouter>
      <QueryClientProvider client={client}>
        <AttendancePage />
      </QueryClientProvider>
    </MemoryRouter>,
  )
}

describe('attendance employee navigation', () => {
  afterEach(() => {
    cleanup()
    vi.restoreAllMocks()
  })

  it('links attendance events to the filtered employee directory', async () => {
    vi.mocked(apiRequest).mockImplementation(async (path) => {
      if (path === '/admin/employees') return [employee] as never
      if (path.startsWith('/admin/attendance?')) return [attendanceEvent] as never
      throw new Error(`Unexpected API request: ${path}`)
    })

    renderAttendancePage()

    expect(await screen.findByRole('link', { name: employee.full_name })).toHaveAttribute(
      'href',
      `/employees?employee_id=${employee.id}`,
    )
  })
})

describe('tracking employee navigation', () => {
  afterEach(() => {
    cleanup()
    vi.restoreAllMocks()
  })

  it('links a tracking session to the filtered employee directory', async () => {
    vi.mocked(apiRequest).mockImplementation(async (path) => {
      if (path === '/admin/tracking?limit=200') return [session] as never
      if (path.includes('/route')) {
        return {
          session_id: session.id,
          last_received_at: session.last_received_at,
          status: 'active',
          locations: [],
        } as never
      }
      if (path.includes('/summary')) {
        return { raw_distance_km: 1.25, validated_distance_km: 1.25, closed: false } as never
      }
      throw new Error(`Unexpected API request: ${path}`)
    })

    renderPage()

    expect(await screen.findByRole('link', { name: 'Ada Employee' })).toHaveAttribute(
      'href',
      '/employees?employee_id=employee-1',
    )
  })

  it('filters tracking sessions by employee name', async () => {
    const bobSession: TrackingSession = {
      ...session,
      id: 'tracking-session-2',
      employee_id: 'employee-2',
      employee_name: 'Bob Employee',
    }
    vi.mocked(apiRequest).mockImplementation(async (path) => {
      if (path === '/admin/tracking?limit=200') return [session, bobSession] as never
      if (path.includes('/route')) {
        return {
          session_id: session.id,
          last_received_at: session.last_received_at,
          status: 'active',
          locations: [],
        } as never
      }
      if (path.includes('/summary')) {
        return { raw_distance_km: 1.25, validated_distance_km: 1.25, closed: false } as never
      }
      throw new Error(`Unexpected API request: ${path}`)
    })

    renderPage()

    expect(await screen.findByRole('link', { name: 'Ada Employee' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Bob Employee' })).toBeInTheDocument()

    fireEvent.change(screen.getByRole('combobox', { name: 'Tracking employee' }), {
      target: { value: 'Ada Employee' },
    })

    expect(screen.getByRole('link', { name: 'Ada Employee' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: 'Bob Employee' })).not.toBeInTheDocument()
  })

  it('requests tracking history for the selected date range', async () => {
    vi.mocked(apiRequest).mockImplementation(async (path) => {
      if (path.startsWith('/admin/tracking?')) return [session] as never
      if (path.includes('/route')) {
        return {
          session_id: session.id,
          last_received_at: session.last_received_at,
          status: 'active',
          locations: [],
        } as never
      }
      if (path.includes('/summary')) {
        return { raw_distance_km: 1.25, validated_distance_km: 1.25, closed: false } as never
      }
      throw new Error(`Unexpected API request: ${path}`)
    })

    renderPage()
    await screen.findByRole('link', { name: 'Ada Employee' })

    fireEvent.change(screen.getByLabelText('Tracking start date'), {
      target: { value: '2026-03-01' },
    })
    fireEvent.change(screen.getByLabelText('Tracking end date'), {
      target: { value: '2026-03-31' },
    })

    await vi.waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith(
        '/admin/tracking?limit=200&start_date=2026-03-01&end_date=2026-03-31',
      )
    })
  })
})
