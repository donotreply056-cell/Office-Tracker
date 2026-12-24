import { lazy, Suspense, useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import {
  Activity,
  Banknote,
  Clock3,
  MapPinned,
  Users,
  WalletCards,
} from 'lucide-react'
import { useAuth } from '../auth/useAuth'
import { ErrorState, LoadingState, PageHeading, Panel, PanelTitle } from '../components/ui'
import { apiRequest } from '../lib/api'
import { formatMoney, localDateString } from '../lib/format'
import type {
  AttendanceReport,
  ClaimQueueItem,
  ClaimStatusReport,
  Employee,
  Payment,
  PetrolReport,
  TrackingSession,
  TravelReport,
} from '../lib/types'

const ClaimsChart = lazy(() =>
  import('../components/ClaimsChart').then((module) => ({ default: module.ClaimsChart })),
)

function todayString(): string {
  return localDateString()
}

function dateOffset(days: number): string {
  const date = new Date()
  date.setDate(date.getDate() - days)
  return localDateString(date)
}

function rangeQuery(start: string, end: string): string {
  return `start_date=${encodeURIComponent(start)}&end_date=${encodeURIComponent(end)}`
}

function StatCard({
  label,
  value,
  note,
  icon: Icon,
  tone,
}: {
  label: string
  value: string
  note: string
  icon: typeof Users
  tone: 'green' | 'amber' | 'blue' | 'violet'
}) {
  const tones = {
    green: 'bg-emerald-50 text-emerald-800',
    amber: 'bg-amber-50 text-amber-800',
    blue: 'bg-sky-50 text-sky-800',
    violet: 'bg-violet-50 text-violet-800',
  }
  return (
    <Panel className="p-5">
      <div className="flex items-start justify-between">
        <div>
          <div className="text-xs font-medium text-slate-500">{label}</div>
          <div className="mt-3 text-3xl font-semibold tracking-tight text-slate-950">{value}</div>
          <div className="mt-1 text-[11px] text-slate-500">{note}</div>
        </div>
        <div className={`grid h-10 w-10 place-items-center rounded-xl ${tones[tone]}`}>
          <Icon size={18} />
        </div>
      </div>
    </Panel>
  )
}

export function DashboardPage() {
  const { state } = useAuth()
  const permissions = state.status === 'signed-in' ? state.profile.permissions : []
  const [startDate, setStartDate] = useState(dateOffset(29))
  const [endDate, setEndDate] = useState(todayString())
  const query = rangeQuery(startDate, endDate)
  const canSeePeople = permissions.includes('employees.read')
  const canSeeTracking = permissions.includes('tracking.read')
  const canSeeAttendanceReport = permissions.includes('reports.attendance')
  const canSeeTravelReport = permissions.includes('reports.travel')
  const canSeePetrol = permissions.includes('reports.petrol')
  const canSeeClaims = permissions.includes('reports.claims')
  const canReviewManagerClaims = permissions.includes('claims.manager_review')
  const canReviewAccountsClaims = permissions.includes('claims.accounts_review')
  const canSeePayments = permissions.includes('payments.view')

  const employees = useQuery({
    queryKey: ['employees'],
    queryFn: () => apiRequest<Employee[]>('/admin/employees'),
    enabled: canSeePeople,
  })
  const activeTracking = useQuery({
    queryKey: ['tracking', 'active'],
    queryFn: () => apiRequest<TrackingSession[]>('/admin/tracking/active'),
    enabled: canSeeAttendanceReport,
  })
  const attendance = useQuery({
    queryKey: ['report', 'attendance', startDate, endDate],
    queryFn: () => apiRequest<AttendanceReport>(`/reports/attendance?${query}`),
    enabled: canSeeTravelReport,
  })
  const travel = useQuery({
    queryKey: ['report', 'travel', startDate, endDate],
    queryFn: () => apiRequest<TravelReport>(`/reports/travel?${query}`),
    enabled: canSeeTracking,
  })
  const petrol = useQuery({
    queryKey: ['report', 'petrol', startDate, endDate],
    queryFn: () => apiRequest<PetrolReport>(`/reports/petrol?${query}`),
    enabled: canSeePetrol,
  })
  const claims = useQuery({
    queryKey: ['report', 'claims', startDate, endDate],
    queryFn: () => apiRequest<ClaimStatusReport>(`/reports/claims?${query}`),
    enabled: canSeeClaims,
  })
  const managerQueue = useQuery({
    queryKey: ['approvals', 'manager'],
    queryFn: () => apiRequest<ClaimQueueItem[]>('/approvals/manager-queue'),
    enabled: canReviewManagerClaims,
  })
  const accountsQueue = useQuery({
    queryKey: ['approvals', 'accounts'],
    queryFn: () => apiRequest<ClaimQueueItem[]>('/approvals/accounts-queue'),
    enabled: canReviewAccountsClaims,
  })
  const payments = useQuery({
    queryKey: ['payments', startDate, endDate],
    queryFn: () => apiRequest<Payment[]>(`/admin/payments?${query}&limit=500`),
    enabled: canSeePayments,
  })

  const errorQueries = [
    employees,
    activeTracking,
    attendance,
    travel,
    petrol,
    claims,
    managerQueue,
    accountsQueue,
    payments,
  ].filter((item) => item.isError)
  const activeCount = activeTracking.data?.length
  const staleCount = activeTracking.data?.filter((session) => session.stale).length
  const pendingCount = (managerQueue.data?.length || 0) + (accountsQueue.data?.length || 0)
  const paidByCurrency = Object.entries(
    (payments.data || []).reduce<Record<string, number>>((totals, payment) => {
      totals[payment.currency] = (totals[payment.currency] || 0) + Number(payment.amount)
      return totals
    }, {}),
  )
  const claimChart = Object.entries(claims.data?.count_by_status || {})
    .filter(([, count]) => count > 0)
    .map(([name, count]) => ({ name: name.replaceAll('_', ' '), count }))
  const petrolValue = petrol.isLoading
    ? '…'
    : petrol.data?.estimated_amount !== null && petrol.data?.estimated_amount !== undefined
      ? formatMoney(petrol.data.estimated_amount, petrol.data.currency || 'INR')
      : Object.entries(petrol.data?.estimated_amount_by_currency || {})
          .map(([currency, amount]) => formatMoney(amount, currency))
          .join(' · ') || (Number(petrol.data?.validated_distance_km || 0) === 0 ? 'No travel' : 'Rates missing')

  return (
    <div>
      <PageHeading
        eyebrow="Operations snapshot"
        title="Good day"
        description="A current view of workforce activity, duty tracking and claim workflows."
        actions={
          <>
            <input
              aria-label="Period start"
              className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs"
              onChange={(event) => setStartDate(event.target.value)}
              type="date"
              value={startDate}
            />
            <span className="text-xs text-slate-400">to</span>
            <input
              aria-label="Period end"
              className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs"
              onChange={(event) => setEndDate(event.target.value)}
              type="date"
              value={endDate}
            />
          </>
        }
      />
      {errorQueries.length > 0 && (
        <div className="mb-5">
          <ErrorState message="Some dashboard sections could not load. Check the API connection and your role permissions." />
        </div>
      )}
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        {canSeePeople && (
          <StatCard
            label="Employees"
            value={employees.isLoading ? '…' : String(employees.data?.length ?? '—')}
            note="Employee records"
            icon={Users}
            tone="green"
          />
        )}
        {canSeeAttendanceReport && (
          <StatCard
            label="Active tracking"
            value={activeTracking.isLoading ? '…' : String(activeCount ?? '—')}
            note={`${staleCount ?? 0} stale · last server update`}
            icon={MapPinned}
            tone={staleCount ? 'amber' : 'green'}
          />
        )}
        {canSeeTravelReport && (
          <StatCard
            label="Sign-in events"
            value={attendance.isLoading ? '…' : String(attendance.data?.sign_ins ?? '—')}
            note={`${attendance.data?.sign_outs ?? 0} sign-outs in selected period`}
            icon={Clock3}
            tone="blue"
          />
        )}
        {canSeeTracking && (
          <StatCard
            label="Validated distance"
            value={
              travel.isLoading
                ? '…'
                : `${Number(travel.data?.validated_distance_km || 0).toFixed(1)} km`
            }
            note="Server-calculated, selected period"
            icon={Activity}
            tone="violet"
          />
        )}
        {canSeePetrol && (
          <StatCard
            label="Petrol estimate"
            value={petrolValue}
            note={petrol.data?.warning || 'Unapproved estimate'}
            icon={Banknote}
            tone="amber"
          />
        )}
        {(canReviewManagerClaims || canReviewAccountsClaims) && (
          <StatCard
            label="Awaiting review"
            value={managerQueue.isLoading || accountsQueue.isLoading ? '…' : String(pendingCount)}
            note="Claims in your approval queues"
            icon={WalletCards}
            tone="blue"
          />
        )}
        {canSeePayments && (
          <StatCard
            label="Payments recorded"
            value={payments.isLoading ? '…' : String(payments.data?.length ?? '—')}
            note={paidByCurrency.length
              ? paidByCurrency.map(([currency, total]) => `${currency} ${total.toFixed(2)}`).join(' · ')
              : 'No payments in selected period'}
            icon={Banknote}
            tone="green"
          />
        )}
      </div>

      <div className="mt-5 grid gap-5 xl:grid-cols-[1.25fr_0.75fr]">
        {canSeeClaims && (
          <Panel>
            <PanelTitle
              title="Claim status"
              description={`Server-reported claims created from ${startDate} through ${endDate}`}
            />
            <div className="grid min-h-[300px] place-items-center p-5">
              {claims.isLoading ? (
                <LoadingState />
              ) : claimChart.length === 0 ? (
                <div className="text-sm text-slate-500">No claims in this period.</div>
              ) : (
                <Suspense fallback={<LoadingState label="Loading chart…" />}>
                  <ClaimsChart data={claimChart} />
                </Suspense>
              )}
            </div>
          </Panel>
        )}
        <Panel>
          <PanelTitle title="Operational notes" description="Keep an eye on these workflow signals." />
          <div className="space-y-4 p-5">
            <div className="rounded-xl border border-amber-100 bg-amber-50/70 p-4">
              <div className="text-xs font-semibold text-amber-900">Stale location data</div>
              <p className="mt-1 text-xs leading-5 text-amber-800">
                Active sessions are marked stale when no GPS batch has arrived for more than five
                minutes. Stale does not mean the employee is currently offline.
              </p>
            </div>
            <div className="rounded-xl border border-emerald-100 bg-emerald-50/70 p-4">
              <div className="text-xs font-semibold text-emerald-900">Approval queue</div>
              <p className="mt-1 text-xs leading-5 text-emerald-800">
                Claims are shown only for the review stage available to your role. Decisions and
                payments are recorded by the API.
              </p>
            </div>
            <div className="text-[11px] text-slate-400">
              {errorQueries.length === 0
                ? 'Dashboard data is sourced from the current API endpoints.'
                : 'Some API requests failed; retry by refreshing this page.'}
            </div>
          </div>
        </Panel>
      </div>
    </div>
  )
}
