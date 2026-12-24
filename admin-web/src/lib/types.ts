export type Role = 'SUPER_ADMIN' | 'HR_ADMIN' | 'MANAGER' | 'ACCOUNTS' | 'EMPLOYEE'

export interface Profile {
  id: string
  name: string
  email: string
  role: Role
  access_role_name: string | null
  permissions: string[]
}

export interface TokenResponse {
  access_token: string
  refresh_token: string
  access_expires_in: number
  refresh_expires_in: number
}

export interface LoginResponse extends TokenResponse {
  profile: Profile
}

export interface DeviceRegistration {
  device_id: string
  status: 'ACTIVE' | 'PENDING'
}

export interface Employee {
  id: string
  employee_code: string
  full_name: string
  email: string
  department_id: string | null
  manager_id: string | null
  active: boolean
}

export interface EmployeeLoginAccount {
  configured: boolean
  username: string | null
  role: Role | null
  active: boolean | null
  employee_active: boolean
}

export interface Department {
  id: string
  name: string
}

export interface PermissionDefinition {
  key: string
  label: string
  description: string
  group: string
}

export interface AccessRole {
  id: string
  name: string
  description: string
  permissions: string[]
  assigned_users: number
}

export interface AccessUser {
  id: string
  username: string
  name: string
  role: Role
  active: boolean
  access_role_id: string | null
  access_role_name: string | null
}

export interface Device {
  device_id: string
  user_id: string
  employee_id: string | null
  employee_name: string | null
  display_name: string
  platform: string
  app_version: string
  status: 'ACTIVE' | 'PENDING' | 'REVOKED'
  created_at: string
}

export interface AttendanceEvent {
  id: string
  employee_id: string | null
  employee_name: string
  event_type: 'SIGN_IN' | 'SIGN_OUT'
  device_timestamp: string
  received_at: string
  latitude: string | number
  longitude: string | number
  accuracy_m: string | number
  attachment_id: string | null
}

export interface AttendanceCorrection {
  id: string
  reason: string
  corrected_timestamp: string | null
  corrected_latitude: string | number | null
  corrected_longitude: string | number | null
  created_at: string
}

export interface TrackingSession {
  id: string
  user_id: string
  employee_id: string | null
  employee_name: string | null
  started_at: string
  ended_at?: string | null
  last_received_at: string
  stale: boolean
  status?: 'active' | 'closed'
  validated_distance_km?: string | number
}

export interface RoutePoint {
  id: string
  sequence_number: number
  recorded_at: string
  latitude: string | number
  longitude: string | number
  accuracy_m: string | number
  excluded_reason: string | null
}

export interface TrackingRoute {
  session_id: string
  last_received_at: string
  status: 'active' | 'closed'
  locations: RoutePoint[]
}

export interface TravelReport {
  start_date: string
  end_date: string
  session_count: number
  raw_distance_km: string | number
  validated_distance_km: string | number
}

export interface TravelSummary {
  id: string
  travel_date: string
  raw_distance_km: string | number
  validated_distance_km: string | number
  approved_distance_km: string | number | null
  approval_status: 'PENDING' | 'APPROVED' | 'REJECTED'
  approved_by_id: string | null
  approved_at: string | null
  rejection_comment: string | null
  rate_per_km: string | number | null
  currency: string | null
  amount: string | number | null
}

export interface TravelApprovalQueueItem {
  summary: TravelSummary
  employee_id: string
  employee_name: string
}

export interface PetrolReport {
  validated_distance_km: string | number
  estimated_amount: string | number | null
  currency: string | null
  estimated_amount_by_currency: Record<string, string | number> | null
  warning: string
}

export interface AttendanceReport {
  start_date: string
  end_date: string
  sign_ins: number
  sign_outs: number
  event_count: number
}

export interface ClaimStatusReport {
  claim_count: number
  count_by_status: Record<string, number>
  totals_by_currency: Record<string, string | number>
}

export interface Expense {
  id: string
  spent_on: string
  category_id: string
  amount: string | number
  currency: string
  description: string
  payment_mode: string
  attachment_id: string | null
  submitted: boolean
  approval_status: 'PENDING' | 'APPROVED' | 'REJECTED'
  approved_by_id: string | null
  approved_at: string | null
  rejection_comment: string | null
  user_id: string
  employee_id: string | null
  employee_code: string | null
  employee_name: string
  category_name: string
}

export interface Claim {
  id: string
  claim_month: number
  claim_year: number
  status: string
  total_amount: string | number
  currency: string | null
  submitted_at: string | null
}

export interface ClaimItem {
  id: string
  expense_id: string | null
  description: string
  amount: string | number
  currency: string
  snapshot: Record<string, unknown>
}

export interface ClaimQueueItem {
  claim: Claim
  employee_id: string
  employee_name: string
}

export interface PayableClaim extends Claim {
  user_id: string
  employee_id: string | null
  employee_code: string | null
  employee_name: string
}

export interface Payment {
  id: string
  claim_id: string
  user_id: string
  employee_id: string | null
  employee_code: string | null
  employee_name: string
  amount: string | number
  currency: string
  paid_on: string
  reference: string
  paid_by_id: string
}

export interface PaymentCreated {
  id: string
  claim_id: string
  amount: string | number
  currency: string
  paid_on: string
  reference: string
}

export interface ReimbursementRate {
  id: string
  rate_per_km: string | number
  currency: string
  effective_from: string
  effective_to: string | null
}

export interface ExpenseCategory {
  id: string
  name: string
}

export interface AuditLog {
  id: string
  actor_id: string | null
  action: string
  resource_type: string
  resource_id: string | null
  occurred_at: string
}

export interface ApiErrorPayload {
  detail?: string | Array<{ msg?: string }>
}
