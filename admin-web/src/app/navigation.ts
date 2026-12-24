import {
  Activity,
  Banknote,
  Building2,
  ChartNoAxesCombined,
  Clock3,
  FileText,
  LayoutDashboard,
  ShieldCheck,
  Smartphone,
  Settings,
  Tags,
  Users,
  WalletCards,
  ClipboardCheck,
  ListTodo,
  type LucideIcon,
} from 'lucide-react'
import type { Role } from '../lib/types'

interface NavigationItem {
  label: string
  path: string
  icon: LucideIcon
  anyPermissions?: string[]
  roles?: Role[]
  group?: 'Workspace' | 'Settings'
}

const navigationItems: NavigationItem[] = [
  { label: 'Overview', path: '/', icon: LayoutDashboard },
  { label: 'Employees', path: '/employees', icon: Users, anyPermissions: ['employees.read'] },
  { label: 'Devices', path: '/devices', icon: Smartphone, anyPermissions: ['devices.read'] },
  { label: 'Attendance', path: '/attendance', icon: Clock3, anyPermissions: ['attendance.read'] },
  { label: 'Live tracking', path: '/tracking', icon: Activity, anyPermissions: ['tracking.read'] },
  { label: 'Tasks', path: '/tasks', icon: ListTodo, anyPermissions: ['tasks.manage', 'tasks.read'] },
  { label: 'Mileage & rates', path: '/mileage', icon: ChartNoAxesCombined, anyPermissions: ['reports.travel', 'reports.petrol'] },
  { label: 'Expenses', path: '/expenses', icon: WalletCards, anyPermissions: ['expenses.read'] },
  { label: 'Expense categories', path: '/categories', icon: Tags, anyPermissions: ['categories.manage'] },
  { label: 'Approvals', path: '/approvals', icon: ClipboardCheck, anyPermissions: ['claims.manager_review', 'claims.accounts_review', 'expenses.read'] },
  { label: 'Travel approvals', path: '/travel-approvals', icon: ClipboardCheck, anyPermissions: ['travel.approve'] },
  { label: 'Payments', path: '/payments', icon: Banknote, anyPermissions: ['payments.view'] },
  {
    label: 'Reports',
    path: '/reports',
    icon: FileText,
    anyPermissions: ['reports.attendance', 'reports.travel', 'reports.petrol', 'reports.expenses', 'reports.claims'],
  },
  { label: 'Departments', path: '/departments', icon: Building2, anyPermissions: ['departments.read', 'departments.manage'] },
  { label: 'Audit log', path: '/audit', icon: ShieldCheck, anyPermissions: ['audit.read'] },
  { label: 'Access control', path: '/settings/access-control', icon: Settings, roles: ['SUPER_ADMIN'], group: 'Settings' },
]

export function visibleNavigation(role: Role, permissions: string[]): NavigationItem[] {
  return navigationItems.filter((item) => {
    if (item.roles && !item.roles.includes(role)) return false
    if (
      item.anyPermissions &&
      !item.anyPermissions.some((permission) => permissions.includes(permission))
    ) {
      return false
    }
    return true
  })
}
