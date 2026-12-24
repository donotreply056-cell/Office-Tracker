import { lazy, Suspense, useState, type FormEvent, type ReactNode } from 'react'
import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { Activity, ArrowRight, ShieldCheck } from 'lucide-react'
import { AuthProvider } from './auth/AuthProvider'
import { useAuth } from './auth/useAuth'
import { AppShell } from './components/AppShell'
import { Button, Field, LoadingState } from './components/ui'
import { inputClassName } from './lib/format'
import type { Role } from './lib/types'

const DashboardPage = lazy(() =>
  import('./pages/DashboardPage').then((module) => ({ default: module.DashboardPage })),
)
const AttendancePage = lazy(() =>
  import('./pages/OperationsPages').then((module) => ({ default: module.AttendancePage })),
)
const MileagePage = lazy(() =>
  import('./pages/OperationsPages').then((module) => ({ default: module.MileagePage })),
)
const TrackingPage = lazy(() =>
  import('./pages/OperationsPages').then((module) => ({ default: module.TrackingPage })),
)
const TasksPage = lazy(() =>
  import('./pages/TasksPage').then((module) => ({ default: module.TasksPage })),
)
const DepartmentsPage = lazy(() =>
  import('./pages/OrganizationPages').then((module) => ({ default: module.DepartmentsPage })),
)
const DevicesPage = lazy(() =>
  import('./pages/OrganizationPages').then((module) => ({ default: module.DevicesPage })),
)
const EmployeesPage = lazy(() =>
  import('./pages/OrganizationPages').then((module) => ({ default: module.EmployeesPage })),
)
const ApprovalsPage = lazy(() =>
  import('./pages/FinancePages').then((module) => ({ default: module.ApprovalsPage })),
)
const TravelApprovalsPage = lazy(() =>
  import('./pages/FinancePages').then((module) => ({ default: module.TravelApprovalsPage })),
)
const AuditPage = lazy(() =>
  import('./pages/FinancePages').then((module) => ({ default: module.AuditPage })),
)
const CategoriesPage = lazy(() =>
  import('./pages/FinancePages').then((module) => ({ default: module.CategoriesPage })),
)
const ExpensesPage = lazy(() =>
  import('./pages/FinancePages').then((module) => ({ default: module.ExpensesPage })),
)
const PaymentsPage = lazy(() =>
  import('./pages/FinancePages').then((module) => ({ default: module.PaymentsPage })),
)
const ReportsPage = lazy(() =>
  import('./pages/FinancePages').then((module) => ({ default: module.ReportsPage })),
)
const AccessControlPage = lazy(() =>
  import('./pages/AccessControlPage').then((module) => ({
    default: module.AccessControlPage,
  })),
)

const queryClient = new QueryClient({
  defaultOptions: {
    queries: { staleTime: 15_000, retry: false, refetchOnWindowFocus: false },
    mutations: { retry: false },
  },
})

function LoginPage() {
  const { state, signIn } = useAuth()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setSubmitting(true)
    await signIn(username.trim(), password)
    setSubmitting(false)
  }

  return (
    <div className="grid min-h-screen bg-white lg:grid-cols-[1.05fr_0.95fr]">
      <section className="relative hidden overflow-hidden bg-[#10251f] p-12 text-white lg:flex lg:flex-col lg:justify-between">
        <div className="absolute -right-32 -top-32 h-[440px] w-[440px] rounded-full border border-emerald-100/10" />
        <div className="absolute -right-12 -top-12 h-[280px] w-[280px] rounded-full border border-emerald-100/10" />
        <div className="relative flex items-center gap-3">
          <div className="grid h-11 w-11 place-items-center rounded-xl bg-emerald-400 text-[#10251f]">
            <Activity size={23} strokeWidth={2.6} />
          </div>
          <div>
            <div className="text-lg font-semibold">OfficeTrack</div>
            <div className="text-xs text-emerald-100/60">Operations console</div>
          </div>
        </div>
        <div className="relative max-w-xl pb-10">
          <div className="mb-5 inline-flex items-center gap-2 rounded-full border border-emerald-200/20 bg-white/5 px-3 py-1.5 text-xs text-emerald-100">
            <ShieldCheck size={14} /> Secure administration
          </div>
          <h1 className="text-5xl font-semibold leading-[1.08] tracking-tight">
            Field operations,
            <br />
            in clear view.
          </h1>
          <p className="mt-5 max-w-md text-sm leading-6 text-emerald-50/65">
            Review attendance, duty routes, expenses and approvals from one role-aware workspace.
          </p>
        </div>
        <div className="relative flex items-center justify-between text-xs text-emerald-100/45">
          <span>OfficeTrack Admin</span>
          <span>Private operations workspace</span>
        </div>
      </section>
      <section className="flex items-center justify-center px-6 py-12">
        <div className="w-full max-w-[390px]">
          <div className="mb-8 lg:hidden">
            <div className="mb-4 grid h-11 w-11 place-items-center rounded-xl bg-[#183d2e] text-white">
              <Activity size={22} />
            </div>
            <div className="text-lg font-semibold">OfficeTrack</div>
            <div className="text-xs text-slate-500">Administration console</div>
          </div>
          <div className="mb-7">
            <div className="text-xs font-semibold uppercase tracking-[0.15em] text-emerald-700">
              Welcome back
            </div>
            <h2 className="mt-2 text-3xl font-semibold tracking-tight text-slate-950">
              Sign in to your workspace
            </h2>
            <p className="mt-2 text-sm text-slate-500">
              Use your OfficeTrack administrator credentials.
            </p>
          </div>
          {state.status === 'signed-out' && state.error && (
            <div role="alert" className="mb-5 rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-800">
              {state.error}
            </div>
          )}
          <form className="space-y-5" onSubmit={(event) => void handleSubmit(event)}>
            <Field label="Username">
              <input
                autoComplete="username"
                className={inputClassName()}
                onChange={(event) => setUsername(event.target.value)}
                required
                value={username}
              />
            </Field>
            <Field label="Password">
              <input
                autoComplete="current-password"
                className={inputClassName()}
                onChange={(event) => setPassword(event.target.value)}
                required
                type="password"
                value={password}
              />
            </Field>
            <Button type="submit" disabled={submitting} >
              {submitting ? 'Signing in…' : 'Sign in'}
              {!submitting && <ArrowRight size={15} />}
            </Button>
          </form>
          <p className="mt-7 border-t border-slate-100 pt-5 text-xs leading-5 text-slate-500">
            Browser sign-in does not require separate device approval. Mobile app devices remain
            subject to device approval.
          </p>
        </div>
      </section>
    </div>
  )
}

function UnauthorizedPage() {
  const { signOut, state } = useAuth()
  return (
    <div className="grid min-h-screen place-items-center bg-[#f5f7f5] p-6">
      <div className="max-w-md rounded-2xl border border-slate-200 bg-white p-8 text-center">
        <h1 className="text-xl font-semibold">Admin portal access unavailable</h1>
        <p className="mt-2 text-sm text-slate-500">
          This workspace is for administrators, HR, managers and accounts staff.
        </p>
        {state.status === 'signed-in' && (
          <div className="mt-5">
            <Button variant="secondary" onClick={() => void signOut()}>
              Sign out
            </Button>
          </div>
        )}
      </div>
    </div>
  )
}

function PermissionGate({
  allowAny = [],
  allowRoles = [],
  children,
}: {
  allowAny?: string[]
  allowRoles?: Role[]
  children: ReactNode
}) {
  const { state } = useAuth()
  if (
    state.status !== 'signed-in' ||
    (!allowRoles.includes(state.profile.role) &&
      !allowAny.some((permission) => state.profile.permissions.includes(permission)))
  ) {
    return (
      <div className="rounded-2xl border border-amber-200 bg-amber-50 p-6 text-sm text-amber-900">
        This page is not available for your role. API authorization remains authoritative.
      </div>
    )
  }
  return children
}

function PortalRoutes() {
  const { state } = useAuth()
  if (state.status === 'loading') return <LoadingState label="Restoring secure session…" />
  if (state.status === 'signed-out') return <LoginPage />
  if (state.profile.role === 'EMPLOYEE') return <UnauthorizedPage />

  return (
    <Suspense fallback={<LoadingState label="Opening workspace…" />}>
      <Routes>
        <Route element={<AppShell />}>
          <Route index element={<DashboardPage />} />
          <Route path="employees" element={<PermissionGate allowAny={['employees.read']}><EmployeesPage /></PermissionGate>} />
          <Route path="devices" element={<PermissionGate allowAny={['devices.read']}><DevicesPage /></PermissionGate>} />
          <Route path="attendance" element={<PermissionGate allowAny={['attendance.read']}><AttendancePage /></PermissionGate>} />
          <Route path="tracking" element={<PermissionGate allowAny={['tracking.read']}><TrackingPage /></PermissionGate>} />
          <Route path="tasks" element={<PermissionGate allowAny={['tasks.read', 'tasks.manage']}><TasksPage /></PermissionGate>} />
          <Route path="mileage" element={<PermissionGate allowAny={['reports.travel', 'reports.petrol', 'rates.read']}><MileagePage /></PermissionGate>} />
          <Route path="expenses" element={<PermissionGate allowAny={['expenses.read']}><ExpensesPage /></PermissionGate>} />
          <Route path="categories" element={<PermissionGate allowAny={['categories.manage']}><CategoriesPage /></PermissionGate>} />
          <Route path="approvals" element={<PermissionGate allowAny={['claims.manager_review', 'claims.accounts_review', 'expenses.read']}><ApprovalsPage /></PermissionGate>} />
          <Route path="travel-approvals" element={<PermissionGate allowAny={['travel.approve']}><TravelApprovalsPage /></PermissionGate>} />
          <Route path="payments" element={<PermissionGate allowAny={['payments.view']}><PaymentsPage /></PermissionGate>} />
          <Route path="reports" element={<PermissionGate allowAny={['reports.attendance', 'reports.travel', 'reports.petrol', 'reports.expenses', 'reports.claims']}><ReportsPage /></PermissionGate>} />
          <Route path="departments" element={<PermissionGate allowAny={['departments.read', 'departments.manage']}><DepartmentsPage /></PermissionGate>} />
          <Route path="audit" element={<PermissionGate allowAny={['audit.read']}><AuditPage /></PermissionGate>} />
          <Route path="settings/access-control" element={<PermissionGate allowRoles={['SUPER_ADMIN']}><AccessControlPage /></PermissionGate>} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Route>
      </Routes>
    </Suspense>
  )
}

export default function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <BrowserRouter>
          <PortalRoutes />
        </BrowserRouter>
      </AuthProvider>
    </QueryClientProvider>
  )
}
