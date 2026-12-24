import { describe, expect, it } from 'vitest'
import { visibleNavigation } from './navigation'

describe('permission-aware navigation', () => {
  it('limits managers to team operations and approvals', () => {
    const labels = visibleNavigation('MANAGER', [
      'attendance.read',
      'claims.manager_review',
      'travel.approve',
      'reports.attendance',
      'reports.travel',
      'reports.petrol',
      'reports.claims',
    ]).map((item) => item.label)
    expect(labels).toContain('Attendance')
    expect(labels).toContain('Approvals')
    expect(labels).toContain('Travel approvals')
    expect(labels).not.toContain('Devices')
    expect(labels).not.toContain('Audit log')
  })

  it('limits accounts to finance workflows', () => {
    const labels = visibleNavigation('ACCOUNTS', [
      'expenses.read',
      'payments.view',
      'reports.petrol',
      'reports.expenses',
      'reports.claims',
    ]).map((item) => item.label)
    expect(labels).toContain('Expenses')
    expect(labels).toContain('Approvals')
    expect(labels).toContain('Payments')
    expect(labels).not.toContain('Travel approvals')
    expect(labels).not.toContain('Employees')
    expect(labels).not.toContain('Live tracking')
  })

  it('shows only pages granted to custom roles and separates Settings', () => {
    const customRoleLabels = visibleNavigation('MANAGER', [
      'expenses.read',
      'payments.view',
    ]).map((item) => item.label)
    expect(customRoleLabels).toContain('Expenses')
    expect(customRoleLabels).toContain('Payments')
    expect(customRoleLabels).not.toContain('Attendance')
    expect(customRoleLabels).not.toContain('Access control')
    expect(
      visibleNavigation('SUPER_ADMIN', []).find((item) => item.group === 'Settings')?.label,
    ).toBe('Access control')
  })
})
