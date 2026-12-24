import { useMemo, useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  Check,
  Eye,
  EyeOff,
  KeyRound,
  Pencil,
  Plus,
  Search,
  ShieldAlert,
  UserPlus,
  UserRoundCheck,
  UserRoundX,
} from 'lucide-react'
import { Link, useSearchParams } from 'react-router-dom'
import { useAuth } from '../auth/useAuth'
import { apiRequest, getWebDeviceId } from '../lib/api'
import { formatDate, inputClassName } from '../lib/format'
import type {
  Department,
  Device,
  DeviceRegistration,
  Employee,
  EmployeeLoginAccount,
} from '../lib/types'
import {
  Button,
  EmptyState,
  ErrorState,
  Field,
  LoadingState,
  PageHeading,
  Panel,
  PanelTitle,
  StatusBadge,
  TableFrame,
} from '../components/ui'

interface EmployeeDraft {
  employee_code: string
  full_name: string
  email: string
  department_id: string
  manager_id: string
}

const emptyEmployee: EmployeeDraft = {
  employee_code: '',
  full_name: '',
  email: '',
  department_id: '',
  manager_id: '',
}

function toEmployeeDraft(employee: Employee): EmployeeDraft {
  return {
    employee_code: employee.employee_code,
    full_name: employee.full_name,
    email: employee.email,
    department_id: employee.department_id || '',
    manager_id: employee.manager_id || '',
  }
}

function EmployeeLoginForm({
  employee,
  account,
  onClose,
}: {
  employee: Employee
  account: EmployeeLoginAccount
  onClose: () => void
}) {
  const queryClient = useQueryClient()
  const queryKey = ['employee-login-account', employee.id]
  const [username, setUsername] = useState(
    account.username || employee.employee_code.toLowerCase(),
  )
  const [password, setPassword] = useState('')
  const [showPassword, setShowPassword] = useState(false)
  const [active, setActive] = useState(account.active ?? employee.active)
  const saveLoginAccount = useMutation({
    mutationFn: () =>
      apiRequest<EmployeeLoginAccount>(
        `/admin/employees/${encodeURIComponent(employee.id)}/login-account`,
        {
          method: 'PUT',
          body: {
            username: username.trim(),
            active,
            ...(password ? { password } : {}),
          },
        },
      ),
    onSuccess: (account) => {
      queryClient.setQueryData(queryKey, account)
    },
  })

  if (account.configured && account.role !== 'EMPLOYEE') {
    return (
      <div className="p-5">
        <ErrorState
          message={`This employee is already linked to a ${account.role} account. Its credentials cannot be changed here.`}
        />
      </div>
    )
  }

  return (
    <form
      className="grid gap-4 p-5"
      onSubmit={(event: FormEvent<HTMLFormElement>) => {
        event.preventDefault()
        saveLoginAccount.mutate()
      }}
    >
      <Field label="Mobile username">
        <input
          autoComplete="username"
          className={inputClassName()}
          minLength={3}
          maxLength={120}
          required
          value={username}
          onChange={(event) => setUsername(event.target.value)}
        />
      </Field>
      <Field label={account.configured ? 'New password (optional)' : 'Initial password'}>
        <div className="relative">
          <input
            autoComplete="new-password"
            className={`${inputClassName()} pr-16`}
            maxLength={128}
            minLength={12}
            required={!account.configured}
            type={showPassword ? 'text' : 'password'}
            value={password}
            onChange={(event) => setPassword(event.target.value)}
          />
          <button
            aria-label={showPassword ? 'Hide password' : 'Show password'}
            className="absolute inset-y-0 right-3 text-xs font-semibold text-slate-500"
            onClick={() => setShowPassword(!showPassword)}
            type="button"
          >
            {showPassword ? <EyeOff size={16} /> : <Eye size={16} />}
          </button>
        </div>
      </Field>
      <p className="-mt-2 text-xs leading-5 text-slate-500">
        Passwords must be at least 12 characters. The server never returns stored passwords.
        Reveal and share the entered password securely before closing this dialog; reset it if you
        need to provide it again. Leave it blank to keep the current password.
      </p>
      <label className="flex items-center gap-2 text-sm font-medium text-slate-700">
        <input
          checked={active}
          disabled={!employee.active}
          onChange={(event) => setActive(event.target.checked)}
          type="checkbox"
        />
        Allow mobile sign-in
      </label>
      {!employee.active && (
        <p className="text-xs text-amber-700">
          This employee is inactive. Sign-in remains blocked until the employee is reactivated.
        </p>
      )}
      <p className="text-xs leading-5 text-slate-500">
        Each Android installation must still be registered and approved from the Devices page
        before the employee can sync data.
      </p>
      {account.configured && (
        <p className="text-xs text-slate-500">
          Current account: {account.username} · {account.active ? 'enabled' : 'disabled'}
        </p>
      )}
      {saveLoginAccount.isError && <ErrorState message={saveLoginAccount.error.message} />}
      {saveLoginAccount.isSuccess && (
        <p className="text-sm font-medium text-emerald-700">Mobile login settings saved.</p>
      )}
      <div className="flex justify-end gap-2">
        <Button variant="secondary" onClick={onClose}>
          Cancel
        </Button>
        <Button type="submit" disabled={saveLoginAccount.isPending}>
          <KeyRound size={14} />
          {saveLoginAccount.isPending ? 'Saving…' : account.configured ? 'Save login' : 'Create login'}
        </Button>
      </div>
    </form>
  )
}

function EmployeeLoginDialog({
  employee,
  onClose,
}: {
  employee: Employee
  onClose: () => void
}) {
  const loginAccount = useQuery({
    queryKey: ['employee-login-account', employee.id],
    queryFn: () =>
      apiRequest<EmployeeLoginAccount>(
        `/admin/employees/${encodeURIComponent(employee.id)}/login-account`,
      ),
  })

  return (
    <div
      className="fixed inset-0 z-50 grid place-items-center bg-slate-950/50 p-4"
      onClick={(event) => {
        if (event.target === event.currentTarget) onClose()
      }}
    >
      <section
        aria-label={`Mobile login for ${employee.full_name}`}
        aria-modal="true"
        className="w-full max-w-xl rounded-2xl border border-slate-200 bg-white shadow-xl"
        role="dialog"
      >
        <PanelTitle
          title={`Mobile login · ${employee.full_name}`}
          description="Set the credentials this employee will use in the Android app."
          action={
            <Button variant="secondary" onClick={onClose}>
              Close
            </Button>
          }
        />
        {loginAccount.isLoading ? (
          <LoadingState />
        ) : loginAccount.isError ? (
          <div className="p-5">
            <ErrorState message={loginAccount.error.message} />
          </div>
        ) : loginAccount.data ? (
          <EmployeeLoginForm
            account={loginAccount.data}
            employee={employee}
            onClose={onClose}
          />
        ) : null}
      </section>
    </div>
  )
}

export function EmployeesPage() {
  const { state } = useAuth()
  const queryClient = useQueryClient()
  const [searchParams] = useSearchParams()
  const [search, setSearch] = useState('')
  const [showForm, setShowForm] = useState(false)
  const [editingEmployee, setEditingEmployee] = useState<Employee | null>(null)
  const [loginEmployee, setLoginEmployee] = useState<Employee | null>(null)
  const [draft, setDraft] = useState<EmployeeDraft>(emptyEmployee)
  const profile = state.status === 'signed-in' ? state.profile : null
  const canManageEmployees = profile?.permissions.includes('employees.manage') ?? false
  const canReadDepartments = profile?.permissions.includes('departments.read') ?? false
  const selectedEmployeeId = searchParams.get('employee_id')
  const includeInactive = profile?.role !== 'MANAGER'
  const employees = useQuery({
    queryKey: ['employees', { includeInactive }],
    queryFn: () =>
      apiRequest<Employee[]>(
        includeInactive ? '/admin/employees?include_inactive=true' : '/admin/employees',
      ),
  })
  const departments = useQuery({
    queryKey: ['departments'],
    queryFn: () => apiRequest<Department[]>('/admin/departments'),
    enabled: canReadDepartments,
  })
  const saveEmployee = useMutation({
    mutationFn: (input: { id: string | null; draft: EmployeeDraft; active: boolean }) =>
      apiRequest<Employee>(
        input.id ? `/admin/employees/${encodeURIComponent(input.id)}` : '/admin/employees',
        {
          method: input.id ? 'PUT' : 'POST',
          body: {
            employee_code: input.draft.employee_code.trim(),
            full_name: input.draft.full_name.trim(),
            email: input.draft.email.trim(),
            department_id: input.draft.department_id || null,
            manager_id: input.draft.manager_id || null,
            active: input.active,
          },
        },
      ),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['employees'] })
      setDraft(emptyEmployee)
      setEditingEmployee(null)
      setShowForm(false)
    },
  })
  const deactivateEmployee = useMutation({
    mutationFn: (employeeId: string) =>
      apiRequest<void>(`/admin/employees/${encodeURIComponent(employeeId)}`, {
        method: 'DELETE',
      }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['employees'] }),
  })
  const filtered = useMemo(
    () =>
      (employees.data || []).filter((employee) =>
        (selectedEmployeeId === null || employee.id === selectedEmployeeId) &&
        `${employee.employee_code} ${employee.full_name} ${employee.email}`
          .toLowerCase()
          .includes(search.toLowerCase()),
      ),
    [employees.data, search, selectedEmployeeId],
  )
  const managerOptions = (employees.data || []).filter(
    (employee) =>
      (employee.active || employee.id === draft.manager_id) &&
      employee.id !== editingEmployee?.id,
  )

  function openCreateForm() {
    setEditingEmployee(null)
    setDraft(emptyEmployee)
    setShowForm(true)
  }

  function openEditForm(employee: Employee) {
    setEditingEmployee(employee)
    setDraft(toEmployeeDraft(employee))
    setShowForm(true)
  }

  function closeForm() {
    setEditingEmployee(null)
    setDraft(emptyEmployee)
    setShowForm(false)
    saveEmployee.reset()
  }

  function submitEmployee(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    saveEmployee.mutate({
      id: editingEmployee?.id || null,
      draft,
      active: editingEmployee?.active ?? true,
    })
  }

  function confirmDeactivate(employee: Employee) {
    if (
      window.confirm(
        `Deactivate ${employee.full_name}? Historical records will be preserved and their access revoked.`,
      )
    ) {
      deactivateEmployee.mutate(employee.id)
    }
  }

  function reactivate(employee: Employee) {
    saveEmployee.mutate({
      id: employee.id,
      draft: toEmployeeDraft(employee),
      active: true,
    })
  }

  return (
    <div>
      <PageHeading
        eyebrow="Organization"
        title="Employees"
        description="Maintain employee records, assignments, status, and mobile sign-in credentials."
        actions={
          canManageEmployees && (
            <Button onClick={openCreateForm}>
              <UserPlus size={15} /> Add employee
            </Button>
          )
        }
      />
      {(deactivateEmployee.isError || (saveEmployee.isError && !showForm)) && (
        <div className="mb-5">
          <ErrorState
            message={
              (deactivateEmployee.error || saveEmployee.error)?.message ||
              'Employee update failed'
            }
          />
        </div>
      )}
      {showForm && (
        <Panel className="mb-5">
          <PanelTitle
            title={editingEmployee ? 'Edit employee' : 'New employee'}
            description="Mobile login credentials can be managed from the employee directory. Deactivated employees cannot sign in."
          />
          <form className="grid gap-4 p-5 sm:grid-cols-2 lg:grid-cols-3" onSubmit={submitEmployee}>
            <Field label="Employee code">
              <input
                className={inputClassName()}
                required
                value={draft.employee_code}
                onChange={(event) => setDraft({ ...draft, employee_code: event.target.value })}
              />
            </Field>
            <Field label="Full name">
              <input
                className={inputClassName()}
                required
                value={draft.full_name}
                onChange={(event) => setDraft({ ...draft, full_name: event.target.value })}
              />
            </Field>
            <Field label="Work email">
              <input
                className={inputClassName()}
                required
                type="email"
                value={draft.email}
                onChange={(event) => setDraft({ ...draft, email: event.target.value })}
              />
            </Field>
            {canReadDepartments && (
              <Field label="Department">
                <select
                  className={inputClassName()}
                  value={draft.department_id}
                  onChange={(event) => setDraft({ ...draft, department_id: event.target.value })}
                >
                  <option value="">Unassigned</option>
                  {(departments.data || []).map((department) => (
                    <option key={department.id} value={department.id}>
                      {department.name}
                    </option>
                  ))}
                </select>
              </Field>
            )}
            <Field label="Manager">
              <select
                className={inputClassName()}
                value={draft.manager_id}
                onChange={(event) => setDraft({ ...draft, manager_id: event.target.value })}
              >
                <option value="">Unassigned</option>
                {managerOptions.map((employee) => (
                  <option key={employee.id} value={employee.id}>
                    {employee.full_name} · {employee.employee_code}
                  </option>
                ))}
              </select>
            </Field>
            <div className="flex items-end gap-2">
              <Button type="submit" disabled={saveEmployee.isPending}>
                <Plus size={15} />
                {saveEmployee.isPending
                  ? 'Saving…'
                  : editingEmployee
                    ? 'Save changes'
                    : 'Save employee'}
              </Button>
              <Button variant="secondary" onClick={closeForm}>
                Cancel
              </Button>
            </div>
            {saveEmployee.isError && (
              <div className="sm:col-span-2 lg:col-span-3">
                <ErrorState message={saveEmployee.error.message} />
              </div>
            )}
          </form>
        </Panel>
      )}
      <Panel>
        <PanelTitle
          title="Directory"
          description={`${employees.data?.filter((employee) => employee.active).length ?? 0} active · ${employees.data?.filter((employee) => !employee.active).length ?? 0} inactive`}
          action={
            <div className="flex items-center gap-3">
              {selectedEmployeeId && (
                <Link
                  className="whitespace-nowrap text-xs font-medium text-emerald-700 hover:text-emerald-800"
                  to="/employees"
                >
                  Clear employee filter
                </Link>
              )}
              <div className="relative w-56">
                <Search size={14} className="absolute left-3 top-2.5 text-slate-400" />
                <input
                  className={`${inputClassName()} pl-8`}
                  placeholder="Search employees"
                  value={search}
                  onChange={(event) => setSearch(event.target.value)}
                />
              </div>
            </div>
          }
        />
        {employees.isLoading ? (
          <LoadingState />
        ) : employees.isError ? (
          <div className="p-5">
            <ErrorState message={employees.error.message} />
          </div>
        ) : filtered.length === 0 ? (
          <EmptyState
            title="No employees found"
            detail="Try changing your search or add an employee."
          />
        ) : (
          <TableFrame>
            <table className="w-full min-w-[900px] text-left text-xs">
              <thead className="bg-slate-50 text-[10px] uppercase tracking-wide text-slate-500">
                <tr>
                  <th className="px-5 py-3">Employee</th>
                  <th className="px-5 py-3">Code</th>
                  <th className="px-5 py-3">Email</th>
                  <th className="px-5 py-3">Department</th>
                  <th className="px-5 py-3">Manager</th>
                  <th className="px-5 py-3">Status</th>
                  {canManageEmployees && <th className="px-5 py-3 text-right">Actions</th>}
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {filtered.map((employee) => (
                  <tr key={employee.id} className="hover:bg-slate-50/70">
                    <td className="px-5 py-3.5 font-medium text-slate-800">
                      {employee.full_name}
                    </td>
                    <td className="px-5 py-3.5 text-slate-500">{employee.employee_code}</td>
                    <td className="px-5 py-3.5 text-slate-500">{employee.email}</td>
                    <td className="px-5 py-3.5 text-slate-500">
                      {departments.data?.find(
                        (department) => department.id === employee.department_id,
                      )?.name || '—'}
                    </td>
                    <td className="px-5 py-3.5 text-slate-500">
                      {employees.data?.find((candidate) => candidate.id === employee.manager_id)
                        ?.full_name || '—'}
                    </td>
                    <td className="px-5 py-3.5">
                      <StatusBadge value={employee.active ? 'ACTIVE' : 'INACTIVE'} />
                    </td>
                    {canManageEmployees && (
                      <td className="px-5 py-3.5 text-right">
                        <div className="inline-flex gap-2">
                          <Button
                            variant="secondary"
                            onClick={() => openEditForm(employee)}
                          >
                            <Pencil size={14} /> Edit
                          </Button>
                          <Button
                            variant="secondary"
                            onClick={() => setLoginEmployee(employee)}
                          >
                            <KeyRound size={14} /> Mobile login
                          </Button>
                          {employee.active ? (
                            <Button
                              variant="danger"
                              disabled={deactivateEmployee.isPending}
                              onClick={() => confirmDeactivate(employee)}
                            >
                              <UserRoundX size={14} /> Deactivate
                            </Button>
                          ) : (
                            <Button
                              disabled={saveEmployee.isPending}
                              onClick={() => reactivate(employee)}
                            >
                              <UserRoundCheck size={14} /> Reactivate
                            </Button>
                          )}
                        </div>
                      </td>
                    )}
                  </tr>
                ))}
              </tbody>
            </table>
          </TableFrame>
        )}
      </Panel>
      {loginEmployee && canManageEmployees && (
        <EmployeeLoginDialog
          employee={loginEmployee}
          onClose={() => setLoginEmployee(null)}
        />
      )}
    </div>
  )
}

export function DevicesPage() {
  const queryClient = useQueryClient()
  const { state, signOut } = useAuth()
  const permissions =
    state.status === 'signed-in' ? state.profile.permissions : []
  const canReadEmployees = permissions.includes('employees.read')
  const devices = useQuery({
    queryKey: ['devices'],
    queryFn: () => apiRequest<Device[]>('/admin/devices'),
  })
  const approve = useMutation({
    mutationFn: (deviceId: string) =>
      apiRequest<DeviceRegistration>(`/admin/devices/${encodeURIComponent(deviceId)}/approve`, { method: 'POST' }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['devices'] }),
  })
  const revoke = useMutation({
    mutationFn: (deviceId: string) =>
      apiRequest<void>('/devices/revoke', { method: 'POST', body: { device_id: deviceId } }),
    onSuccess: async (_result, deviceId) => {
      await queryClient.invalidateQueries({ queryKey: ['devices'] })
      if (deviceId === getWebDeviceId()) await signOut()
    },
  })
  const isSuperAdmin = state.status === 'signed-in' && state.profile.role === 'SUPER_ADMIN'
  const canApprove = permissions.includes('devices.manage')

  function confirmRevoke(deviceId: string) {
    if (window.confirm('Revoke this device? Its existing sessions will stop working.')) {
      revoke.mutate(deviceId)
    }
  }

  return (
    <div>
      <PageHeading
        eyebrow="Security"
        title="Device approvals"
        description="Approve mobile app devices and revoke mobile or browser sessions. Admin browser sessions are active at sign-in."
      />
      {(approve.isError || revoke.isError) && (
        <div className="mb-5">
          <ErrorState message={(approve.error || revoke.error)?.message || 'Device action failed'} />
        </div>
      )}
      <Panel>
        <PanelTitle title="Registered devices" description="Device identifiers are generated by each installation." />
        {devices.isLoading ? <LoadingState /> : devices.isError ? <div className="p-5"><ErrorState message={devices.error.message} /></div> : (devices.data || []).length === 0 ? <EmptyState title="No devices registered" /> : (
          <TableFrame>
            <table className="w-full min-w-[820px] text-left text-xs">
              <thead className="bg-slate-50 text-[10px] uppercase tracking-wide text-slate-500">
                <tr><th className="px-5 py-3">Device</th><th className="px-5 py-3">Employee / User ID</th><th className="px-5 py-3">Platform</th><th className="px-5 py-3">Version</th><th className="px-5 py-3">Registered</th><th className="px-5 py-3">Status</th><th className="px-5 py-3 text-right">Actions</th></tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {(devices.data || []).map((device) => (
                  <tr key={device.device_id} className="hover:bg-slate-50/70">
                    <td className="max-w-[200px] truncate px-5 py-3.5 font-mono text-[11px] text-slate-700" title={device.device_id}>{device.display_name || device.device_id}</td>
                    <td className="px-5 py-3.5">
                      {device.employee_id && canReadEmployees ? (
                        <Link
                          className="font-medium text-emerald-700 hover:text-emerald-800"
                          to={`/employees?employee_id=${encodeURIComponent(device.employee_id)}`}
                        >
                          {device.employee_name || 'Unknown employee'}
                        </Link>
                      ) : (
                        <div className="font-medium text-slate-700">
                          {device.employee_name || (device.employee_id ? 'Unknown employee' : 'Admin account')}
                        </div>
                      )}
                      <div className="mt-1 max-w-[190px] truncate font-mono text-[10px] text-slate-400" title={device.user_id}>
                        {device.user_id}
                      </div>
                    </td>
                    <td className="px-5 py-3.5 text-slate-600">{device.platform}</td>
                    <td className="px-5 py-3.5 text-slate-600">{device.app_version || '—'}</td>
                    <td className="px-5 py-3.5 text-slate-500">{formatDate(device.created_at)}</td>
                    <td className="px-5 py-3.5"><StatusBadge value={device.status} /></td>
                    <td className="px-5 py-3.5 text-right">
                      <div className="inline-flex gap-2">
                        {canApprove && device.status === 'PENDING' && <Button disabled={approve.isPending} onClick={() => approve.mutate(device.device_id)}><Check size={14} /> Approve</Button>}
                        {isSuperAdmin && device.status !== 'REVOKED' && <Button variant="danger" disabled={revoke.isPending} onClick={() => confirmRevoke(device.device_id)}><ShieldAlert size={14} /> Revoke</Button>}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </TableFrame>
        )}
      </Panel>
    </div>
  )
}

export function DepartmentsPage() {
  const { state } = useAuth()
  const queryClient = useQueryClient()
  const [name, setName] = useState('')
  const permissions = state.status === 'signed-in' ? state.profile.permissions : []
  const canManage = permissions.includes('departments.manage')
  const canRead = permissions.includes('departments.read')
  const departments = useQuery({
    queryKey: ['departments'],
    queryFn: () => apiRequest<Department[]>('/admin/departments'),
    enabled: canRead,
  })
  const createDepartment = useMutation({
    mutationFn: () => apiRequest<Department>('/admin/departments', { method: 'POST', body: { name: name.trim() } }),
    onSuccess: async () => {
      setName('')
      await queryClient.invalidateQueries({ queryKey: ['departments'] })
    },
  })

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    createDepartment.mutate()
  }

  return (
    <div>
      <PageHeading eyebrow="Organization" title="Departments" description="Manage the department labels used in employee records." />
      <div className="grid gap-5 lg:grid-cols-[0.7fr_1.3fr]">
        {canManage && (
          <Panel>
            <PanelTitle title="Add department" />
            <form className="space-y-4 p-5" onSubmit={submit}>
              <Field label="Department name">
                <input className={inputClassName()} required value={name} onChange={(event) => setName(event.target.value)} />
              </Field>
              {createDepartment.isError && <ErrorState message={createDepartment.error.message} />}
              <Button type="submit" disabled={createDepartment.isPending}><Plus size={15} /> Add department</Button>
            </form>
          </Panel>
        )}
        {canRead && (
          <Panel>
            <PanelTitle title="Current departments" />
            {departments.isLoading ? <LoadingState /> : departments.isError ? <div className="p-5"><ErrorState message={departments.error.message} /></div> : (departments.data || []).length === 0 ? <EmptyState title="No departments yet" /> : (
            <div className="divide-y divide-slate-100">
              {(departments.data || []).map((department) => <div key={department.id} className="flex items-center justify-between px-5 py-4 text-sm"><span className="font-medium">{department.name}</span><span className="font-mono text-[10px] text-slate-400">{department.id.slice(0, 8)}</span></div>)}
            </div>
            )}
          </Panel>
        )}
      </div>
    </div>
  )
}
