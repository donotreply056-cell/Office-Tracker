import { useMemo, useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { AlertTriangle, Eye, Plus, Search } from 'lucide-react'
import { apiRequest } from '../lib/api'
import { formatDate, formatMoney, inputClassName, localDateString } from '../lib/format'
import type {
  AttendanceCorrection,
  AttendanceEvent,
  Employee,
  PetrolReport,
  ReimbursementRate,
  RoutePoint,
  TrackingRoute,
  TrackingSession,
  TravelReport,
} from '../lib/types'
import { ProtectedImage } from '../components/ProtectedImage'
import { RouteMap } from '../components/RouteMap'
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
import { useAuth } from '../auth/useAuth'
import { Link } from 'react-router-dom'

function getDateRange(days = 29): { start: string; end: string } {
  const end = new Date()
  const start = new Date(end)
  start.setDate(start.getDate() - days)
  return { start: localDateString(start), end: localDateString(end) }
}

function reportParams(start: string, end: string): string {
  return `start_date=${encodeURIComponent(start)}&end_date=${encodeURIComponent(end)}`
}

export function AttendancePage() {
  const [employeeId, setEmployeeId] = useState('')
  const [startDate, setStartDate] = useState(getDateRange().start)
  const [endDate, setEndDate] = useState(getDateRange().end)
  const [search, setSearch] = useState('')
  const [selected, setSelected] = useState<AttendanceEvent | null>(null)
  const [correctionReason, setCorrectionReason] = useState('')
  const [correctedTimestamp, setCorrectedTimestamp] = useState('')
  const queryClient = useQueryClient()
  const { state } = useAuth()
  const canReadEmployees =
    state.status === 'signed-in' && state.profile.permissions.includes('employees.read')
  const employees = useQuery({
    queryKey: ['employees'],
    queryFn: () => apiRequest<Employee[]>('/admin/employees'),
  })
  const events = useQuery({
    queryKey: ['attendance', employeeId],
    queryFn: () => {
      const params = new URLSearchParams({ limit: '500' })
      if (employeeId) params.set('employee_id', employeeId)
      return apiRequest<AttendanceEvent[]>(`/admin/attendance?${params}`)
    },
  })
  const corrections = useQuery({
    queryKey: ['attendance-corrections', selected?.id],
    queryFn: () => apiRequest<AttendanceCorrection[]>(`/admin/attendance/${selected?.id}/corrections`),
    enabled: selected !== null,
  })
  const createCorrection = useMutation({
    mutationFn: () =>
      apiRequest<{ id: string }>(`/admin/attendance/${selected?.id}/corrections`, {
        method: 'POST',
        body: {
          reason: correctionReason.trim(),
          corrected_timestamp: correctedTimestamp ? new Date(correctedTimestamp).toISOString() : null,
        },
      }),
    onSuccess: async () => {
      setCorrectionReason('')
      setCorrectedTimestamp('')
      await queryClient.invalidateQueries({ queryKey: ['attendance-corrections', selected?.id] })
    },
  })
  const visibleEvents = useMemo(
    () =>
      (events.data || []).filter((event) => {
        const eventDate = event.device_timestamp.slice(0, 10)
        const matchesDate = eventDate >= startDate && eventDate <= endDate
        const matchesSearch = `${event.id} ${event.event_type} ${event.employee_name}`
          .toLowerCase()
          .includes(search.toLowerCase())
        return matchesDate && matchesSearch
      }),
    [events.data, endDate, search, startDate],
  )

  function submitCorrection(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    createCorrection.mutate()
  }

  return (
    <div>
      <PageHeading
        eyebrow="People operations"
        title="Attendance review"
        description="Review server-received sign-in and sign-out evidence. Corrections are appended and audited."
        actions={
          <>
            <input aria-label="Start date" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs" type="date" value={startDate} onChange={(event) => setStartDate(event.target.value)} />
            <input aria-label="End date" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs" type="date" value={endDate} onChange={(event) => setEndDate(event.target.value)} />
          </>
        }
      />
      <Panel>
        <PanelTitle
          title="Attendance events"
          description="The API returns the most recent 500 events; date and text filters apply to this result."
          action={
            <div className="flex items-center gap-2">
              <select aria-label="Filter by employee" className={`${inputClassName()} w-52`} value={employeeId} onChange={(event) => setEmployeeId(event.target.value)}>
                <option value="">All visible employees</option>
                {(employees.data || []).map((employee) => <option key={employee.id} value={employee.id}>{employee.full_name}</option>)}
              </select>
              <div className="relative hidden w-48 md:block">
                <Search size={14} className="absolute left-3 top-2.5 text-slate-400" />
                <input className={`${inputClassName()} pl-8`} placeholder="Search event ID or employee" value={search} onChange={(event) => setSearch(event.target.value)} />
              </div>
            </div>
          }
        />
        {events.isLoading ? <LoadingState /> : events.isError ? <div className="p-5"><ErrorState message={events.error.message} /></div> : visibleEvents.length === 0 ? <EmptyState title="No attendance events in this view" detail="Try adjusting the employee or date filters." /> : (
          <TableFrame>
            <table className="w-full min-w-[850px] text-left text-xs">
              <thead className="bg-slate-50 text-[10px] uppercase tracking-wide text-slate-500">
                <tr><th className="px-5 py-3">Employee</th><th className="px-5 py-3">Event</th><th className="px-5 py-3">Device time</th><th className="px-5 py-3">Received</th><th className="px-5 py-3">Coordinates</th><th className="px-5 py-3">Accuracy</th><th className="px-5 py-3">Evidence</th><th className="px-5 py-3 text-right">Review</th></tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {visibleEvents.map((event) => (
                  <tr key={event.id} className="hover:bg-slate-50/70">
                    <td className="px-5 py-3.5">
                      {event.employee_id && canReadEmployees ? (
                        <Link
                          className="font-medium text-emerald-700 hover:text-emerald-800"
                          to={`/employees?employee_id=${encodeURIComponent(event.employee_id)}`}
                        >
                          {event.employee_name}
                        </Link>
                      ) : (
                        <span className="font-medium text-slate-700">{event.employee_name}</span>
                      )}
                    </td>
                    <td className="px-5 py-3.5"><StatusBadge value={event.event_type} /><div className="mt-1 font-mono text-[10px] text-slate-400">{event.id.slice(0, 12)}</div></td>
                    <td className="px-5 py-3.5 text-slate-600">{formatDate(event.device_timestamp)}</td>
                    <td className="px-5 py-3.5 text-slate-500">{formatDate(event.received_at)}</td>
                    <td className="px-5 py-3.5 font-mono text-[10px] text-slate-500">{Number(event.latitude).toFixed(5)}, {Number(event.longitude).toFixed(5)}</td>
                    <td className="px-5 py-3.5 text-slate-600">{event.accuracy_m} m</td>
                    <td className="px-5 py-3.5">{event.attachment_id ? <StatusBadge value="PHOTO ATTACHED" /> : <span className="text-slate-400">No photo</span>}</td>
                    <td className="px-5 py-3.5 text-right"><Button variant="secondary" onClick={() => setSelected(event)}><Eye size={14} /> Review</Button></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </TableFrame>
        )}
      </Panel>
      {selected && (
        <div className="fixed inset-0 z-50 flex justify-end bg-slate-950/40" onClick={(event) => { if (event.target === event.currentTarget) setSelected(null) }}>
          <aside className="h-full w-full max-w-[560px] overflow-y-auto bg-white p-5 shadow-2xl sm:p-7">
            <div className="mb-5 flex items-start justify-between">
              <div><div className="text-xs font-semibold uppercase tracking-wide text-emerald-700">Event review</div><h2 className="mt-1 text-lg font-semibold">{selected.event_type.replace('_', ' ')}</h2><p className="mt-1 break-all font-mono text-[10px] text-slate-400">{selected.id}</p></div>
              <Button variant="quiet" onClick={() => setSelected(null)}>Close</Button>
            </div>
            <div className="grid grid-cols-2 gap-3 rounded-xl bg-slate-50 p-4 text-xs">
              <div><div className="text-slate-400">Employee</div><div className="mt-1 font-medium">{selected.employee_id && canReadEmployees ? <Link className="text-emerald-700 hover:text-emerald-800" to={`/employees?employee_id=${encodeURIComponent(selected.employee_id)}`}>{selected.employee_name}</Link> : selected.employee_name}</div></div>
              <div><div className="text-slate-400">Device timestamp</div><div className="mt-1 font-medium">{formatDate(selected.device_timestamp)}</div></div>
              <div><div className="text-slate-400">Server received</div><div className="mt-1 font-medium">{formatDate(selected.received_at)}</div></div>
              <div><div className="text-slate-400">Coordinates</div><div className="mt-1 font-mono">{selected.latitude}, {selected.longitude}</div></div>
              <div><div className="text-slate-400">Accuracy</div><div className="mt-1 font-medium">{selected.accuracy_m} m</div></div>
            </div>
            {selected.attachment_id && <div className="mt-5"><div className="mb-2 text-xs font-semibold">Attendance photo</div><div className="grid min-h-48 place-items-center rounded-xl bg-slate-100 p-3"><ProtectedImage attachmentId={selected.attachment_id} alt={`${selected.event_type} attendance evidence`} /></div></div>}
            <div className="mt-6">
              <div className="mb-2 text-xs font-semibold">Correction history</div>
              {corrections.isLoading ? <LoadingState /> : corrections.isError ? <ErrorState message={corrections.error.message} /> : corrections.data?.length ? <div className="space-y-2">{corrections.data.map((correction) => <div key={correction.id} className="rounded-lg border border-slate-200 p-3 text-xs"><div className="font-medium">{correction.reason}</div><div className="mt-1 text-slate-500">{correction.corrected_timestamp ? formatDate(correction.corrected_timestamp) : 'Timestamp unchanged'} · {formatDate(correction.created_at)}</div></div>)}</div> : <p className="text-xs text-slate-500">No corrections recorded.</p>}
            </div>
            <form className="mt-6 space-y-3 border-t border-slate-100 pt-5" onSubmit={submitCorrection}>
              <div className="text-xs font-semibold">Append correction</div>
              <Field label="Reason">
                <textarea className={`${inputClassName()} min-h-20`} required value={correctionReason} onChange={(event) => setCorrectionReason(event.target.value)} />
              </Field>
              <Field label="Corrected timestamp (optional)">
                <input className={inputClassName()} type="datetime-local" value={correctedTimestamp} onChange={(event) => setCorrectedTimestamp(event.target.value)} />
              </Field>
              {createCorrection.isError && <ErrorState message={createCorrection.error.message} />}
              <Button type="submit" disabled={createCorrection.isPending}><Plus size={14} /> Add audited correction</Button>
            </form>
          </aside>
        </div>
      )}
    </div>
  )
}

export function TrackingPage() {
  const { state } = useAuth()
  const canReadEmployees =
    state.status === 'signed-in' && state.profile.permissions.includes('employees.read')
  const [selectedId, setSelectedId] = useState('')
  const [startDate, setStartDate] = useState('')
  const [endDate, setEndDate] = useState('')
  const [employeeName, setEmployeeName] = useState('')
  const sessions = useQuery({
    queryKey: ['tracking', 'history', startDate, endDate],
    queryFn: () => {
      const params = new URLSearchParams({ limit: '200' })
      if (startDate) params.set('start_date', startDate)
      if (endDate) params.set('end_date', endDate)
      return apiRequest<TrackingSession[]>(`/admin/tracking?${params.toString()}`)
    },
  })
  const employeeNames = useMemo(
    () =>
      Array.from(
        new Set(
          (sessions.data || [])
            .map((session) => session.employee_name)
            .filter((name): name is string => Boolean(name)),
        ),
      ).sort((a, b) => a.localeCompare(b)),
    [sessions.data],
  )
  const filteredSessions = useMemo(
    () =>
      (sessions.data || []).filter(
        (session) => !employeeName || session.employee_name === employeeName,
      ),
    [employeeName, sessions.data],
  )
  const selected =
    filteredSessions.find((session) => session.id === selectedId) || filteredSessions[0]
  const route = useQuery({
    queryKey: ['tracking', 'route', selected?.id],
    queryFn: () => apiRequest<TrackingRoute>(`/admin/tracking/${selected?.id}/route`),
    enabled: selected !== undefined,
  })
  const summary = useQuery({
    queryKey: ['tracking', 'summary', selected?.id],
    queryFn: () => apiRequest<{ raw_distance_km: string | number; validated_distance_km: string | number; closed: boolean }>(`/admin/tracking/${selected?.id}/summary`),
    enabled: selected !== undefined,
  })

  return (
    <div>
      <PageHeading eyebrow="Duty GPS" title="Tracking sessions" description="Review current and recent sessions, route quality and last-received time. Stale sessions are not treated as live." />
      {sessions.isError && <div className="mb-5"><ErrorState message={sessions.error.message} /></div>}
      <div className="grid gap-5 xl:grid-cols-[350px_1fr]">
        <Panel>
          <PanelTitle title="Recent sessions" description="Most recent 200 server records" />
          <div className="grid gap-3 border-b border-slate-100 p-4 sm:grid-cols-2">
            <label className="text-[11px] font-semibold text-slate-600">
              Start date
              <input
                aria-label="Tracking start date"
                className="mt-1 block w-full rounded-lg border border-slate-200 px-3 py-2 text-sm font-normal"
                type="date"
                value={startDate}
                onChange={(event) => setStartDate(event.target.value)}
              />
            </label>
            <label className="text-[11px] font-semibold text-slate-600">
              End date
              <input
                aria-label="Tracking end date"
                className="mt-1 block w-full rounded-lg border border-slate-200 px-3 py-2 text-sm font-normal"
                type="date"
                value={endDate}
                onChange={(event) => setEndDate(event.target.value)}
              />
            </label>
            <label className="text-[11px] font-semibold text-slate-600 sm:col-span-2">
              Employee
              <select
                aria-label="Tracking employee"
                className="mt-1 block w-full rounded-lg border border-slate-200 px-3 py-2 text-sm font-normal"
                value={employeeName}
                onChange={(event) => setEmployeeName(event.target.value)}
              >
                <option value="">All employees</option>
                {employeeNames.map((name) => (
                  <option key={name} value={name}>{name}</option>
                ))}
              </select>
            </label>
          </div>
          {sessions.isLoading ? <LoadingState /> : !filteredSessions.length ? <EmptyState title="No matching tracking sessions" /> : (
            <div className="max-h-[680px] divide-y divide-slate-100 overflow-y-auto">
              {filteredSessions.map((session) => (
                <div
                  key={session.id}
                  className={`px-4 py-4 transition hover:bg-slate-50 ${selected?.id === session.id ? 'bg-emerald-50/70' : ''}`}
                >
                  <div className="flex items-center justify-between gap-2">
                    {session.employee_id && canReadEmployees ? (
                      <Link
                        className="truncate text-xs font-semibold text-emerald-700 hover:text-emerald-800"
                        to={`/employees?employee_id=${encodeURIComponent(session.employee_id)}`}
                      >
                        {session.employee_name || 'Unknown employee'}
                      </Link>
                    ) : (
                      <span className="truncate text-xs font-semibold text-slate-800">
                        {session.employee_name || session.user_id.slice(0, 16)}
                      </span>
                    )}
                    <StatusBadge value={session.stale && session.status === 'active' ? 'STALE' : session.status || 'active'} />
                  </div>
                  <button
                    className="mt-2 w-full text-left"
                    onClick={() => setSelectedId(session.id)}
                  >
                    <div className="text-[11px] text-slate-500">Started {formatDate(session.started_at)}</div>
                    <div className="mt-1 flex items-center justify-between text-[10px] text-slate-400">
                      <span>Last received {formatDate(session.last_received_at)}</span>
                      <span>{Number(session.validated_distance_km || 0).toFixed(2)} km</span>
                    </div>
                  </button>
                </div>
              ))}
            </div>
          )}
        </Panel>
        <div className="space-y-5">
          <Panel>
            <PanelTitle
              title={selected ? `Route · ${selected.id.slice(0, 12)}` : 'Route history'}
              description={selected ? `Last received ${formatDate(selected.last_received_at)}` : 'Select a session to inspect its route.'}
              action={selected && <StatusBadge value={selected.stale && selected.status === 'active' ? 'STALE / NOT LIVE' : selected.status || 'active'} />}
            />
            {route.isLoading ? <LoadingState /> : route.isError ? <div className="p-5"><ErrorState message={route.error.message} /></div> : route.data ? <div className="p-4"><RouteMap points={route.data.locations} /></div> : <EmptyState title="Select a tracking session" />}
          </Panel>
          {selected && (
            <div className="grid gap-5 lg:grid-cols-[0.7fr_1.3fr]">
              <Panel>
                <PanelTitle title="Mileage summary" />
                {summary.isLoading ? <LoadingState /> : summary.isError ? <div className="p-5"><ErrorState message={summary.error.message} /></div> : (
                  <div className="grid grid-cols-2 gap-4 p-5">
                    <div><div className="text-[11px] text-slate-500">Raw</div><div className="mt-1 text-xl font-semibold">{Number(summary.data?.raw_distance_km || 0).toFixed(3)} km</div></div>
                    <div><div className="text-[11px] text-slate-500">Validated</div><div className="mt-1 text-xl font-semibold text-emerald-800">{Number(summary.data?.validated_distance_km || 0).toFixed(3)} km</div></div>
                  </div>
                )}
              </Panel>
              <Panel>
                <PanelTitle title="Point quality" description="Red markers indicate server-excluded points." />
                {route.data?.locations.length ? <div className="max-h-52 divide-y divide-slate-100 overflow-auto">{route.data.locations.map((point: RoutePoint) => <div key={point.id} className="flex items-center justify-between gap-3 px-4 py-2.5 text-[11px]"><span className="text-slate-600">#{point.sequence_number} · {formatDate(point.recorded_at)}</span>{point.excluded_reason ? <StatusBadge value={point.excluded_reason} /> : <span className="text-emerald-700">Included · ±{point.accuracy_m} m</span>}</div>)}</div> : <EmptyState title="No GPS points received" />}
              </Panel>
            </div>
          )}
        </div>
      </div>
      <div className="mt-5 flex items-center gap-2 rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-xs text-amber-900">
        <AlertTriangle size={15} /> Location status is based on server receipt time; a stale session does not establish a live device state.
      </div>
    </div>
  )
}

export function MileagePage() {
  const { state } = useAuth()
  const queryClient = useQueryClient()
  const permissions = state.status === 'signed-in' ? state.profile.permissions : []
  const canViewTravel = permissions.includes('reports.travel')
  const canViewPetrol = permissions.includes('reports.petrol')
  const canReadRates = permissions.includes('rates.read')
  const canManageRates = permissions.includes('rates.manage')
  const [range] = useState(getDateRange)
  const [startDate, setStartDate] = useState(() => range.start)
  const [endDate, setEndDate] = useState(() => range.end)
  const [ratePerKm, setRatePerKm] = useState('')
  const [currency, setCurrency] = useState('INR')
  const [effectiveFrom, setEffectiveFrom] = useState(() => localDateString())
  const params = reportParams(startDate, endDate)
  const travel = useQuery({
    queryKey: ['report', 'travel', startDate, endDate],
    queryFn: () => apiRequest<TravelReport>(`/reports/travel?${params}`),
    enabled: canViewTravel,
  })
  const petrol = useQuery({
    queryKey: ['report', 'petrol', startDate, endDate],
    queryFn: () => apiRequest<PetrolReport>(`/reports/petrol?${params}`),
    enabled: canViewPetrol,
  })
  const rates = useQuery({
    queryKey: ['rates'],
    queryFn: () => apiRequest<ReimbursementRate[]>('/admin/reimbursement-rates'),
    enabled: canReadRates,
  })
  const createRate = useMutation({
    mutationFn: () => apiRequest<ReimbursementRate>('/admin/reimbursement-rates', {
      method: 'POST',
      body: { rate_per_km: ratePerKm, currency, effective_from: effectiveFrom },
    }),
    onSuccess: async () => {
      setRatePerKm('')
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['rates'] }),
        queryClient.invalidateQueries({ queryKey: ['report', 'petrol'] }),
      ])
    },
  })

  function submitRate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    createRate.mutate()
  }

  return (
    <div>
      <PageHeading
        eyebrow="Travel & petrol"
        title="Mileage and reimbursement"
        description="Raw and validated travel remain distinct. Petrol values are estimates, not approved payments."
        actions={<><input aria-label="Start date" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs" type="date" value={startDate} onChange={(event) => setStartDate(event.target.value)} /><input aria-label="End date" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs" type="date" value={endDate} onChange={(event) => setEndDate(event.target.value)} /></>}
      />
      {(travel.isError || petrol.isError) && <div className="mb-5"><ErrorState message={travel.error?.message || petrol.error?.message || 'Report unavailable'} /></div>}
      {canViewTravel && (
        <div className="grid gap-4 sm:grid-cols-3">
          <Panel className="p-5"><div className="text-xs text-slate-500">Sessions</div><div className="mt-2 text-2xl font-semibold">{travel.isLoading ? '…' : travel.data?.session_count ?? '—'}</div></Panel>
          <Panel className="p-5"><div className="text-xs text-slate-500">Raw distance</div><div className="mt-2 text-2xl font-semibold">{travel.isLoading ? '…' : `${Number(travel.data?.raw_distance_km || 0).toFixed(2)} km`}</div></Panel>
          <Panel className="p-5"><div className="text-xs text-slate-500">Validated distance</div><div className="mt-2 text-2xl font-semibold text-emerald-800">{travel.isLoading ? '…' : `${Number(travel.data?.validated_distance_km || 0).toFixed(2)} km`}</div></Panel>
        </div>
      )}
      <div className="mt-5 grid gap-5 lg:grid-cols-[0.8fr_1.2fr]">
        {canViewPetrol && (
          <Panel>
            <PanelTitle title="Petrol estimate" description={petrol.data?.warning || 'Applying effective-dated rates.'} />
            <div className="p-5">
              {petrol.isLoading ? <LoadingState /> : petrol.data?.estimated_amount !== null && petrol.data?.estimated_amount !== undefined ? <div className="text-3xl font-semibold">{formatMoney(petrol.data.estimated_amount, petrol.data.currency || 'INR')}</div> : petrol.data?.estimated_amount_by_currency && Object.keys(petrol.data.estimated_amount_by_currency).length > 0 ? <div className="space-y-2">{Object.entries(petrol.data.estimated_amount_by_currency).map(([code, value]) => <div key={code} className="text-xl font-semibold">{formatMoney(value, code)}</div>)}</div> : <div className="rounded-xl border border-amber-200 bg-amber-50 p-4 text-sm text-amber-900">{petrol.data?.warning || 'A complete estimate is unavailable.'}</div>}
              <div className="mt-3 text-xs text-slate-500">{Number(petrol.data?.validated_distance_km || 0).toFixed(3)} validated kilometres</div>
            </div>
          </Panel>
        )}
        {canReadRates && (
          <Panel>
            <PanelTitle title="Reimbursement rates" description="Rates are effective-dated and historical policies cannot be overwritten." />
            {canManageRates && <form className="grid gap-3 p-5 sm:grid-cols-4" onSubmit={submitRate}>
              <Field label="Rate per km"><input className={inputClassName()} min="0" required step="0.0001" type="number" value={ratePerKm} onChange={(event) => setRatePerKm(event.target.value)} /></Field>
              <Field label="Currency"><input className={inputClassName()} maxLength={3} pattern="[A-Z]{3}" required value={currency} onChange={(event) => setCurrency(event.target.value.toUpperCase())} /></Field>
              <Field label="Effective from"><input className={inputClassName()} required type="date" value={effectiveFrom} onChange={(event) => setEffectiveFrom(event.target.value)} /></Field>
              <div className="flex items-end"><Button type="submit" disabled={createRate.isPending}><Plus size={14} /> Add rate</Button></div>
            </form>}
            {createRate.isError && <div className="px-5 pb-4"><ErrorState message={createRate.error.message} /></div>}
            {rates.isLoading ? <LoadingState /> : rates.isError ? <div className="p-5"><ErrorState message={rates.error.message} /></div> : rates.data?.length ? <TableFrame><table className="w-full text-left text-xs"><thead className="bg-slate-50 text-[10px] uppercase text-slate-500"><tr><th className="px-5 py-3">Rate</th><th className="px-5 py-3">Currency</th><th className="px-5 py-3">From</th><th className="px-5 py-3">To</th></tr></thead><tbody className="divide-y divide-slate-100">{rates.data.map((rate) => <tr key={rate.id}><td className="px-5 py-3">{Number(rate.rate_per_km).toFixed(4)}</td><td className="px-5 py-3">{rate.currency}</td><td className="px-5 py-3">{rate.effective_from}</td><td className="px-5 py-3">{rate.effective_to || 'Open'}</td></tr>)}</tbody></table></TableFrame> : <EmptyState title="No rates configured" />}
          </Panel>
        )}
        {!canReadRates && canManageRates && (
          <Panel>
            <PanelTitle title="Policy note" />
            <div className="p-5 text-sm leading-6 text-slate-600">
              Rate management is available; grant rate viewing to display the rate history.
            </div>
          </Panel>
        )}
      </div>
    </div>
  )
}
