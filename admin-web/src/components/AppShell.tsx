import { useState } from 'react'
import {
  Activity,
  ChevronDown,
  LogOut,
  Menu,
  X,
} from 'lucide-react'
import { NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/useAuth'
import { visibleNavigation } from '../app/navigation'

const pageTitles: Record<string, string> = {
  '/': 'Overview',
  '/employees': 'Employees',
  '/devices': 'Device approvals',
  '/attendance': 'Attendance review',
  '/tracking': 'Duty tracking',
  '/tasks': 'Employee tasks',
  '/mileage': 'Mileage & petrol',
  '/expenses': 'Expense review',
  '/categories': 'Expense categories',
  '/approvals': 'Approvals',
  '/payments': 'Payments',
  '/reports': 'Reports & exports',
  '/departments': 'Departments',
  '/audit': 'Audit log',
  '/settings/access-control': 'Access control',
}

export function AppShell() {
  const { state, signOut } = useAuth()
  const [mobileOpen, setMobileOpen] = useState(false)
  const location = useLocation()
  const navigate = useNavigate()
  if (state.status !== 'signed-in') return null

  const navigation = visibleNavigation(state.profile.role, state.profile.permissions)
  const workspaceNavigation = navigation.filter((item) => item.group !== 'Settings')
  const settingsNavigation = navigation.filter((item) => item.group === 'Settings')
  const title = pageTitles[location.pathname] || 'OfficeTrack'

  async function handleSignOut() {
    await signOut()
    navigate('/', { replace: true })
  }

  return (
    <div className="min-h-screen bg-[#f5f7f5] text-slate-800">
      {mobileOpen && (
        <button
          aria-label="Close navigation"
          className="fixed inset-0 z-30 bg-slate-950/40 lg:hidden"
          onClick={() => setMobileOpen(false)}
        />
      )}
      <aside
        className={`fixed inset-y-0 left-0 z-40 flex w-[260px] flex-col bg-[#10251f] text-white transition-transform lg:translate-x-0 ${
          mobileOpen ? 'translate-x-0' : '-translate-x-full'
        }`}
      >
        <div className="flex h-[78px] items-center gap-3 border-b border-white/10 px-6">
          <div className="grid h-10 w-10 place-items-center rounded-xl bg-emerald-400 text-[#10251f]">
            <Activity size={21} strokeWidth={2.6} />
          </div>
          <div className="min-w-0 flex-1">
            <div className="font-semibold tracking-tight">OfficeTrack</div>
            <div className="text-xs text-emerald-100/60">Operations console</div>
          </div>
          <button
            aria-label="Close menu"
            className="rounded-lg p-2 text-white/70 hover:bg-white/10 lg:hidden"
            onClick={() => setMobileOpen(false)}
          >
            <X size={18} />
          </button>
        </div>
        <nav className="flex-1 space-y-1 overflow-y-auto px-3 py-5">
          <div className="px-3 pb-2 text-[10px] font-semibold uppercase tracking-[0.16em] text-emerald-100/45">
            Workspace
          </div>
          {workspaceNavigation.map((item) => (
            <NavLink
              key={item.path}
              end={item.path === '/'}
              to={item.path}
              onClick={() => setMobileOpen(false)}
              className={({ isActive }) =>
                `group flex items-center gap-3 rounded-xl px-3 py-2.5 text-[13px] transition ${
                  isActive
                    ? 'bg-emerald-400 font-semibold text-[#10251f] shadow-sm'
                    : 'text-white/70 hover:bg-white/8 hover:text-white'
                }`
              }
            >
              <item.icon size={17} />
              <span>{item.label}</span>
            </NavLink>
          ))}
          {settingsNavigation.length > 0 && (
            <>
              <div className="px-3 pb-2 pt-6 text-[10px] font-semibold uppercase tracking-[0.16em] text-emerald-100/45">
                Settings
              </div>
              {settingsNavigation.map((item) => (
                <NavLink
                  key={item.path}
                  to={item.path}
                  onClick={() => setMobileOpen(false)}
                  className={({ isActive }) =>
                    `group flex items-center gap-3 rounded-xl px-3 py-2.5 text-[13px] transition ${
                      isActive
                        ? 'bg-emerald-400 font-semibold text-[#10251f] shadow-sm'
                        : 'text-white/70 hover:bg-white/8 hover:text-white'
                    }`
                  }
                >
                  <item.icon size={17} />
                  <span>{item.label}</span>
                </NavLink>
              ))}
            </>
          )}
        </nav>
        <div className="border-t border-white/10 p-4">
          <div className="mb-3 flex items-center gap-3 rounded-xl bg-white/5 px-3 py-3">
            <div className="grid h-9 w-9 place-items-center rounded-full bg-[#d7e8d9] text-sm font-bold text-[#183b2c]">
              {state.profile.name.slice(0, 1).toUpperCase()}
            </div>
            <div className="min-w-0 flex-1">
              <div className="truncate text-sm font-medium">{state.profile.name}</div>
              <div className="truncate text-[11px] text-white/55">
                {state.profile.access_role_name || state.profile.role.replaceAll('_', ' ')}
              </div>
            </div>
            <ChevronDown size={15} className="text-white/45" />
          </div>
          <button
            className="flex w-full items-center gap-3 rounded-xl px-3 py-2.5 text-sm text-white/65 hover:bg-white/8 hover:text-white"
            onClick={() => void handleSignOut()}
          >
            <LogOut size={16} />
            Sign out
          </button>
        </div>
      </aside>

      <div className="min-h-screen lg:pl-[260px]">
        <header className="sticky top-0 z-20 flex h-[78px] items-center justify-between border-b border-slate-200/80 bg-white/90 px-5 backdrop-blur md:px-8">
          <div className="flex items-center gap-3">
            <button
              aria-label="Open menu"
              className="rounded-lg p-2 text-slate-600 hover:bg-slate-100 lg:hidden"
              onClick={() => setMobileOpen(true)}
            >
              <Menu size={20} />
            </button>
            <div>
              <div className="text-[11px] font-medium uppercase tracking-[0.13em] text-slate-400">
                OfficeTrack / Administration
              </div>
              <h1 className="mt-0.5 text-lg font-semibold tracking-tight text-slate-900">{title}</h1>
            </div>
          </div>
          <div className="hidden items-center gap-2 rounded-full border border-emerald-100 bg-emerald-50 px-3 py-1.5 text-xs font-medium text-emerald-800 sm:flex">
            <span className="h-1.5 w-1.5 rounded-full bg-emerald-500" />
            Authenticated API session
          </div>
        </header>
        <main className="mx-auto max-w-[1500px] px-4 py-6 md:px-8 md:py-8">
          <Outlet />
        </main>
      </div>
    </div>
  )
}
