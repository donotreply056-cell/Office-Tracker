import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import type { ReactNode } from 'react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { apiRequest } from '../lib/api'
import type { Device, Employee, EmployeeLoginAccount } from '../lib/types'
import { DevicesPage, EmployeesPage } from './OrganizationPages'

vi.mock('../lib/api', () => ({
  apiRequest: vi.fn(),
  apiBlob: vi.fn(),
  getWebDeviceId: vi.fn(() => 'web-device'),
}))
vi.mock('../auth/useAuth', () => ({
  useAuth: () => ({
    state: {
      status: 'signed-in',
      profile: {
        role: 'HR_ADMIN',
        permissions: [
          'employees.read',
          'employees.manage',
          'departments.read',
          'devices.read',
        ],
      },
    },
    signOut: vi.fn(),
  }),
}))

const initialEmployee: Employee = {
  id: 'employee-1',
  employee_code: 'EMP-1',
  full_name: 'Ada Employee',
  email: 'ada@example.test',
  department_id: null,
  manager_id: null,
  active: true,
}

let employeeRecord: Employee
let employeeLoginRecord: EmployeeLoginAccount

function renderWithRouter(children: ReactNode, initialEntry = '/') {
  const client = new QueryClient({
    defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
  })
  return render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <QueryClientProvider client={client}>{children}</QueryClientProvider>
    </MemoryRouter>,
  )
}

function renderPage(initialEntry = '/') {
  return renderWithRouter(<EmployeesPage />, initialEntry)
}

const employeeDevice: Device = {
  device_id: 'ada-phone',
  user_id: 'login-user-id',
  employee_id: 'employee-1',
  employee_name: 'Ada Employee',
  display_name: 'Ada phone',
  platform: 'Android',
  app_version: '1.0',
  status: 'ACTIVE',
  created_at: '2026-01-01T00:00:00Z',
}

describe('employee directory CRUD', () => {
  afterEach(() => {
    cleanup()
    vi.restoreAllMocks()
  })

  beforeEach(() => {
    employeeRecord = { ...initialEmployee }
    employeeLoginRecord = {
      configured: false,
      username: null,
      role: null,
      active: null,
      employee_active: true,
    }
    vi.mocked(apiRequest).mockReset()
    vi.mocked(apiRequest).mockImplementation(async (path, options) => {
      if (path.startsWith('/admin/employees?')) return [employeeRecord] as never
      if (path === '/admin/departments') return [] as never
      if (path === '/admin/devices') return [employeeDevice] as never
      if (path.endsWith('/login-account')) {
        if (options?.method === 'PUT') {
          employeeLoginRecord = {
            configured: true,
            username: (options.body as { username: string }).username,
            role: 'EMPLOYEE',
            active: (options.body as { active: boolean }).active,
            employee_active: true,
          }
        }
        return employeeLoginRecord as never
      }
      if (options?.method === 'DELETE') {
        employeeRecord = { ...employeeRecord, active: false }
        return undefined as never
      }
      if (options?.method === 'PUT') {
        employeeRecord = {
          ...employeeRecord,
          ...(options.body as Partial<Employee>),
        }
        return employeeRecord as never
      }
      employeeRecord = {
        ...employeeRecord,
        ...(options?.body as Partial<Employee>),
      }
      return employeeRecord as never
    })
  })

  it('creates an employee record', async () => {
    renderPage()
    fireEvent.click(screen.getByRole('button', { name: 'Add employee' }))
    fireEvent.change(screen.getByLabelText('Employee code'), {
      target: { value: 'EMP-2' },
    })
    fireEvent.change(screen.getByLabelText('Full name'), {
      target: { value: 'Bea Employee' },
    })
    fireEvent.change(screen.getByLabelText('Work email'), {
      target: { value: 'bea@example.test' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Save employee' }))

    await waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith(
        '/admin/employees',
        expect.objectContaining({ method: 'POST' }),
      )
    })
    expect(await screen.findByText('Bea Employee')).toBeInTheDocument()
  })

  it('edits and soft-deactivates an employee', async () => {
    vi.spyOn(window, 'confirm').mockReturnValue(true)
    renderPage()
    expect(await screen.findByText('Ada Employee')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Edit' }))
    fireEvent.change(screen.getByLabelText('Full name'), {
      target: { value: 'Ada Updated' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }))

    await waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith(
        '/admin/employees/employee-1',
        expect.objectContaining({
          method: 'PUT',
          body: expect.objectContaining({ full_name: 'Ada Updated', active: true }),
        }),
      )
    })
    fireEvent.click(await screen.findByRole('button', { name: 'Deactivate' }))
    await waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith('/admin/employees/employee-1', {
        method: 'DELETE',
      })
    })
  })

  it('reactivates an archived employee', async () => {
    employeeRecord = { ...initialEmployee, active: false }
    renderPage()
    expect(await screen.findByRole('button', { name: 'Reactivate' })).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Reactivate' }))

    await waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith(
        '/admin/employees/employee-1',
        expect.objectContaining({
          method: 'PUT',
          body: expect.objectContaining({ active: true }),
        }),
      )
    })
  })

  it('filters the employee directory when opened from a linked device', async () => {
    const secondEmployee: Employee = {
      ...initialEmployee,
      id: 'employee-2',
      employee_code: 'EMP-2',
      full_name: 'Bea Employee',
      email: 'bea@example.test',
    }
    vi.mocked(apiRequest).mockImplementation(async (path) => {
      if (path.startsWith('/admin/employees?')) {
        return [initialEmployee, secondEmployee] as never
      }
      if (path === '/admin/departments') return [] as never
      return undefined as never
    })

    renderPage('/employees?employee_id=employee-1')

    expect(await screen.findByText('Ada Employee')).toBeInTheDocument()
    expect(screen.queryByText('Bea Employee')).not.toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Clear employee filter' })).toHaveAttribute(
      'href',
      '/employees',
    )
  })

  it('links an employee device to the filtered employee directory', async () => {
    renderWithRouter(<DevicesPage />)

    expect(await screen.findByRole('link', { name: 'Ada Employee' })).toHaveAttribute(
      'href',
      '/employees?employee_id=employee-1',
    )
    expect(screen.getByText('login-user-id')).toBeInTheDocument()
  })

  it('provisions employee mobile credentials and keeps the entered password available', async () => {
    renderPage()
    expect(await screen.findByText('Ada Employee')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Mobile login' }))

    fireEvent.change(await screen.findByLabelText('Mobile username'), {
      target: { value: 'ada.mobile' },
    })
    fireEvent.change(screen.getByLabelText('Initial password'), {
      target: { value: 'secure-mobile-password-2026' },
    })
    fireEvent.click(screen.getByRole('button', { name: 'Create login' }))

    await waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith(
        '/admin/employees/employee-1/login-account',
        {
          method: 'PUT',
          body: {
            username: 'ada.mobile',
            active: true,
            password: 'secure-mobile-password-2026',
          },
        },
      )
    })
    expect(await screen.findByText('Mobile login settings saved.')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Show password' }))
    expect(screen.getByLabelText('New password (optional)')).toHaveValue(
      'secure-mobile-password-2026',
    )
  })
})
