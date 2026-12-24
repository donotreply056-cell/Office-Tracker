import { useMemo, useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Download, ExternalLink, FileCheck2, Plus, Search } from 'lucide-react'
import { useAuth } from '../auth/useAuth'
import { ProtectedAttachment } from '../components/ProtectedAttachment'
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
import { apiBlob, apiRequest } from '../lib/api'
import { formatDate, formatMoney, inputClassName, localDateString } from '../lib/format'
import type {
  AuditLog,
  Claim,
  ClaimItem,
  ClaimQueueItem,
  ClaimStatusReport,
  Expense,
  ExpenseCategory,
  PayableClaim,
  Payment,
  PaymentCreated,
  TravelApprovalQueueItem,
  TravelSummary,
} from '../lib/types'

function dateRange(days = 29): { start: string; end: string } {
  const end = new Date()
  const start = new Date(end)
  start.setDate(start.getDate() - days)
  return { start: localDateString(start), end: localDateString(end) }
}

function queryRange(start: string, end: string): string {
  return `start_date=${encodeURIComponent(start)}&end_date=${encodeURIComponent(end)}`
}

function ReceiptPreview({
  attachmentId,
  close,
}: {
  attachmentId: string
  close: () => void
}) {
  return (
    <div className="fixed inset-0 z-50 grid place-items-center bg-slate-950/60 p-4" onClick={(event) => { if (event.target === event.currentTarget) close() }}>
      <div className="max-h-[90vh] w-full max-w-3xl overflow-auto rounded-2xl bg-white p-4 shadow-2xl">
        <div className="mb-3 flex items-center justify-between">
          <div className="text-sm font-semibold">Private receipt review</div>
          <Button variant="quiet" onClick={close}>Close</Button>
        </div>
        <ProtectedAttachment attachmentId={attachmentId} filename={`receipt-${attachmentId}`} />
      </div>
    </div>
  )
}

function ExpenseReviewDialog({
  expense,
  canApprove,
  comment,
  onCommentChange,
  onClose,
  onDecision,
  isPending,
  error,
}: {
  expense: Expense
  canApprove: boolean
  comment: string
  onCommentChange: (value: string) => void
  onClose: () => void
  onDecision: (decision: 'APPROVED' | 'REJECTED') => void
  isPending: boolean
  error: string | null
}) {
  const canDecide = canApprove && !expense.submitted && expense.approval_status === 'PENDING'
  const statusMessage = expense.approval_status === 'PENDING'
    ? 'Awaiting Accounts review.'
    : expense.approval_status === 'APPROVED'
      ? expense.submitted
        ? 'Included in a submitted claim; this expense is locked.'
        : 'Approved and eligible for a monthly claim.'
      : 'Rejected. The employee must edit this expense to return it to Pending.'

  return (
    <div className="fixed inset-0 z-50 grid place-items-center bg-slate-950/60 p-4" onClick={(event) => { if (event.target === event.currentTarget) onClose() }}>
      <div className="max-h-[90vh] w-full max-w-3xl overflow-auto rounded-2xl bg-white p-5 shadow-2xl">
        <div className="mb-4 flex items-center justify-between">
          <div>
            <div className="text-sm font-semibold">Expense review</div>
            <div className="mt-1 text-xs text-slate-500">{expense.employee_name} · {expense.category_name} · {expense.spent_on}</div>
          </div>
          <Button variant="quiet" onClick={onClose}>Close</Button>
        </div>
        <div className="mb-4 grid gap-2 rounded-xl bg-slate-50 p-4 text-xs sm:grid-cols-2">
          <div><span className="text-slate-500">Amount: </span><span className="font-semibold">{formatMoney(expense.amount, expense.currency)}</span></div>
          <div><span className="text-slate-500">Claim state: </span>{expense.submitted ? 'Claimed' : 'Not claimed'}</div>
          <div className="sm:col-span-2"><span className="text-slate-500">Description: </span>{expense.description || '—'}</div>
          <div className="sm:col-span-2"><StatusBadge value={expense.approval_status} /> <span className="ml-2 text-slate-600">{statusMessage}</span></div>
        </div>
        {expense.attachment_id
          ? <ProtectedAttachment attachmentId={expense.attachment_id} filename={`receipt-${expense.attachment_id}`} />
          : <div className="rounded-xl border border-dashed border-slate-300 p-6 text-center text-sm text-slate-500">No receipt attached.</div>}
        {expense.approval_status === 'REJECTED' && expense.rejection_comment && (
          <div className="mt-4 rounded-lg border border-rose-200 bg-rose-50 p-3 text-xs text-rose-800">
            <span className="font-semibold">Rejection reason:</span> {expense.rejection_comment}
          </div>
        )}
        {canDecide && (
          <div className="mt-5 border-t border-slate-100 pt-4">
            <Field label="Rejection reason (required to reject)">
              <textarea
                className={`${inputClassName()} min-h-20`}
                value={comment}
                onChange={(event) => onCommentChange(event.target.value)}
              />
            </Field>
            {error && <div className="mt-3"><ErrorState message={error} /></div>}
            <div className="mt-4 flex flex-wrap justify-end gap-2">
              <Button
                variant="danger"
                disabled={isPending || !comment.trim()}
                onClick={() => onDecision('REJECTED')}
              >
                Reject expense
              </Button>
              <Button disabled={isPending} onClick={() => onDecision('APPROVED')}>
                Approve expense
              </Button>
            </div>
          </div>
        )}
        {!canApprove && expense.approval_status === 'PENDING' && (
          <p className="mt-4 text-xs text-slate-500">Only Accounts and Super Admin can approve or reject expenses.</p>
        )}
      </div>
    </div>
  )
}

export function ExpensesPage() {
  const { state } = useAuth()
  const [startDate, setStartDate] = useState(dateRange().start)
  const [endDate, setEndDate] = useState(dateRange().end)
  const [search, setSearch] = useState('')
  const [selectedExpenseId, setSelectedExpenseId] = useState<string | null>(null)
  const [comment, setComment] = useState('')
  const canApproveExpenses =
    state.status === 'signed-in' &&
    ['SUPER_ADMIN', 'ACCOUNTS'].includes(state.profile.role) &&
    state.profile.permissions.includes('expenses.approve')
  const queryClient = useQueryClient()
  const query = useQuery({
    queryKey: ['admin-expenses', startDate, endDate],
    queryFn: () =>
      apiRequest<Expense[]>(`/admin/expenses?${queryRange(startDate, endDate)}&limit=500`),
  })
  const filtered = useMemo(
    () =>
      (query.data || []).filter((expense) =>
        `${expense.employee_name} ${expense.employee_code || ''} ${expense.category_name} ${expense.description}`
          .toLowerCase()
          .includes(search.toLowerCase()),
      ),
    [query.data, search],
  )
  const selectedExpense = filtered.find((expense) => expense.id === selectedExpenseId) || null
  const decide = useMutation({
    mutationFn: (decision: 'APPROVED' | 'REJECTED') => {
    if (!selectedExpenseId) throw new Error('Select an expense before deciding')
    return apiRequest<Expense>(`/admin/expenses/${selectedExpenseId}/decision`, {
      method: 'POST',
      body: { decision, comment: comment.trim() },
    })
    },
    onSuccess: async () => {
    setComment('')
    await Promise.all([
      queryClient.invalidateQueries({ queryKey: ['admin-expenses', startDate, endDate] }),
      queryClient.invalidateQueries({ queryKey: ['approved-expenses'] }),
    ])
    },
  })

  return (
    <div>
      <PageHeading
        eyebrow="Finance"
        title="Expense review"
        description="Review expense details and receipts, then record the individual Accounts decision."
        actions={
          <>
            <input aria-label="Start date" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs" type="date" value={startDate} onChange={(event) => setStartDate(event.target.value)} />
            <input aria-label="End date" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs" type="date" value={endDate} onChange={(event) => setEndDate(event.target.value)} />
          </>
        }
      />
      <div className="mb-5 flex flex-col gap-3 rounded-xl border border-emerald-200 bg-emerald-50/70 p-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <div className="text-sm font-semibold text-emerald-950">Approve each expense before it is claimed</div>
          <p className="mt-1 text-xs leading-5 text-emerald-900">
            Accounts and Super Admin can approve or reject drafts here. Rejected expenses return to Pending when the employee edits them; only approved expenses can be added to a monthly claim.
          </p>
        </div>
      </div>
      <Panel>
        <PanelTitle
          title="Employee expenses"
          description="Finance-only data · latest 500 records in the selected date range"
          action={
            <div className="relative w-56">
              <Search size={14} className="absolute left-3 top-2.5 text-slate-400" />
              <input className={`${inputClassName()} pl-8`} placeholder="Search expenses" value={search} onChange={(event) => setSearch(event.target.value)} />
            </div>
          }
        />
        {query.isLoading ? <LoadingState /> : query.isError ? <div className="p-5"><ErrorState message={query.error.message} /></div> : filtered.length === 0 ? <EmptyState title="No expenses in this period" /> : (
          <TableFrame>
            <table className="w-full min-w-[980px] text-left text-xs">
              <thead className="bg-slate-50 text-[10px] uppercase tracking-wide text-slate-500">
                <tr><th className="px-5 py-3">Employee</th><th className="px-5 py-3">Date</th><th className="px-5 py-3">Category</th><th className="px-5 py-3">Description</th><th className="px-5 py-3">Amount</th><th className="px-5 py-3">Approval</th><th className="px-5 py-3">Claim state</th><th className="px-5 py-3 text-right">Review</th></tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {filtered.map((expense) => (
                  <tr key={expense.id} className="hover:bg-slate-50/70">
                    <td className="px-5 py-3.5"><div className="font-medium text-slate-800">{expense.employee_name}</div><div className="text-[10px] text-slate-400">{expense.employee_code || expense.user_id}</div></td>
                    <td className="px-5 py-3.5 text-slate-600">{expense.spent_on}</td>
                    <td className="px-5 py-3.5 text-slate-600">{expense.category_name}</td>
                    <td className="max-w-[240px] truncate px-5 py-3.5 text-slate-500" title={expense.description}>{expense.description || '—'}</td>
                    <td className="px-5 py-3.5 font-semibold">{formatMoney(expense.amount, expense.currency)}</td>
                    <td className="px-5 py-3.5"><StatusBadge value={expense.approval_status} /></td>
                    <td className="px-5 py-3.5"><StatusBadge value={expense.submitted ? 'CLAIMED' : 'DRAFT'} /></td>
                    <td className="px-5 py-3.5 text-right"><Button variant="secondary" onClick={() => { setSelectedExpenseId(expense.id); setComment(''); decide.reset() }}><FileCheck2 size={14} /> Review</Button></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </TableFrame>
        )}
      </Panel>
      {selectedExpense && (
        <ExpenseReviewDialog
          expense={selectedExpense}
          canApprove={canApproveExpenses}
          comment={comment}
          onCommentChange={setComment}
          onClose={() => { setSelectedExpenseId(null); decide.reset() }}
          onDecision={(decision) => decide.mutate(decision)}
          isPending={decide.isPending}
          error={decide.error?.message || null}
        />
      )}
    </div>
  )
}

export function CategoriesPage() {
  const queryClient = useQueryClient()
  const [name, setName] = useState('')
  const categories = useQuery({
    queryKey: ['expense-categories'],
    queryFn: () => apiRequest<ExpenseCategory[]>('/expenses/categories'),
  })
  const create = useMutation({
    mutationFn: () =>
      apiRequest<ExpenseCategory>('/admin/expenses/categories', {
        method: 'POST',
        body: { name: name.trim() },
      }),
    onSuccess: async () => {
      setName('')
      await queryClient.invalidateQueries({ queryKey: ['expense-categories'] })
    },
  })

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    create.mutate()
  }

  return (
    <div>
      <PageHeading eyebrow="Settings" title="Expense categories" description="Add a category to the server list used when employees enter expenses." />
      <div className="grid gap-5 lg:grid-cols-[0.7fr_1.3fr]">
        <Panel>
          <PanelTitle title="Add category" />
          <form className="space-y-4 p-5" onSubmit={submit}>
            <Field label="Category name"><input className={inputClassName()} required value={name} onChange={(event) => setName(event.target.value)} /></Field>
            {create.isError && <ErrorState message={create.error.message} />}
            <Button type="submit" disabled={create.isPending}><Plus size={14} /> Add category</Button>
          </form>
        </Panel>
        <Panel>
          <PanelTitle title="Available categories" />
          {categories.isLoading ? <LoadingState /> : categories.isError ? <div className="p-5"><ErrorState message={categories.error.message} /></div> : (categories.data || []).length === 0 ? <EmptyState title="No active categories" /> : <div className="grid gap-2 p-5 sm:grid-cols-2">{(categories.data || []).map((category) => <div key={category.id} className="rounded-lg border border-slate-100 bg-slate-50 px-3 py-2 text-sm">{category.name}</div>)}</div>}
        </Panel>
      </div>
    </div>
  )
}

export function ApprovalsPage() {
  const { state } = useAuth()
  const queryClient = useQueryClient()
  const [selectedId, setSelectedId] = useState('')
  const [comment, setComment] = useState('')
  const [receiptId, setReceiptId] = useState<string | null>(null)
  const permissions = state.status === 'signed-in' ? state.profile.permissions : []
  const canManage = permissions.includes('claims.manager_review')
  const canReviewAccounts = permissions.includes('claims.accounts_review')
  const canReadExpenses = permissions.includes('expenses.read')
  const managerQueue = useQuery({
    queryKey: ['approvals', 'manager'],
    queryFn: () => apiRequest<ClaimQueueItem[]>('/approvals/manager-queue'),
    enabled: canManage,
  })
  const accountsQueue = useQuery({
    queryKey: ['approvals', 'accounts'],
    queryFn: () => apiRequest<ClaimQueueItem[]>('/approvals/accounts-queue'),
    enabled: canReviewAccounts,
  })
  const approvedExpenses = useQuery({
    queryKey: ['approved-expenses'],
    queryFn: () =>
      apiRequest<Expense[]>('/admin/expenses?approval_status=APPROVED&limit=500'),
    enabled: canReadExpenses,
  })
  const rows = [
    ...(managerQueue.data || []).map((item) => ({ ...item, stage: 'manager' as const })),
    ...(accountsQueue.data || []).map((item) => ({ ...item, stage: 'accounts' as const })),
  ]
  const selected = rows.find((item) => item.claim.id === selectedId) || rows[0]
  const items = useQuery({
    queryKey: ['claim-items', selected?.claim.id],
    queryFn: () => apiRequest<ClaimItem[]>(`/claims/${selected?.claim.id}/items`),
    enabled: selected !== undefined,
  })
  const decide = useMutation({
    mutationFn: (decision: 'APPROVED' | 'REJECTED') =>
      apiRequest<Claim>(`/claims/${selected?.claim.id}/${selected?.stage}-decision`, {
        method: 'POST',
        body: { decision, comment: comment.trim() },
      }),
    onSuccess: async () => {
      setComment('')
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['approvals', 'manager'] }),
        queryClient.invalidateQueries({ queryKey: ['approvals', 'accounts'] }),
        queryClient.invalidateQueries({ queryKey: ['report', 'claims'] }),
      ])
    },
  })

  function decideAs(decision: 'APPROVED' | 'REJECTED') {
    if (decision === 'REJECTED' && !comment.trim()) return
    decide.mutate(decision)
  }

  const loading = managerQueue.isLoading || accountsQueue.isLoading
  const error = managerQueue.error || accountsQueue.error

  return (
    <div>
      <PageHeading eyebrow="Workflow" title="Approvals" description="Review claims and look up approved expense decisions available to your role." />
      {error && <div className="mb-5"><ErrorState message={error.message} /></div>}
      {(canManage || canReviewAccounts) && (
      <div className="grid gap-5 xl:grid-cols-[350px_1fr]">
        <Panel>
          <PanelTitle title="Awaiting your review" description={`${rows.length} claims in available queues`} />
          {loading ? <LoadingState /> : rows.length === 0 ? <EmptyState title="No claims awaiting review" detail="New submissions appear here after server acknowledgement." /> : (
            <div className="max-h-[720px] divide-y divide-slate-100 overflow-y-auto">
              {rows.map((row) => (
                <button key={`${row.stage}-${row.claim.id}`} className={`w-full px-4 py-4 text-left hover:bg-slate-50 ${selected?.claim.id === row.claim.id ? 'bg-emerald-50/70' : ''}`} onClick={() => setSelectedId(row.claim.id)}>
                  <div className="flex items-center justify-between gap-2"><span className="text-xs font-semibold">{row.employee_name}</span><StatusBadge value={row.stage} /></div>
                  <div className="mt-2 text-[11px] text-slate-500">{row.claim.claim_year}-{String(row.claim.claim_month).padStart(2, '0')} · {row.claim.status}</div>
                  <div className="mt-1 text-sm font-semibold">{formatMoney(row.claim.total_amount, row.claim.currency || 'INR')}</div>
                </button>
              ))}
            </div>
          )}
        </Panel>
        <Panel>
          {!selected ? <EmptyState title="Select a claim" detail="Claim details and line-item snapshots will appear here." /> : (
            <>
              <PanelTitle title={`${selected.employee_name} · ${selected.claim.claim_year}-${String(selected.claim.claim_month).padStart(2, '0')}`} description={`Submitted ${formatDate(selected.claim.submitted_at)} · ${selected.stage} review`} action={<StatusBadge value={selected.claim.status} />} />
              <div className="p-5">
                <div className="mb-4 flex flex-wrap items-center justify-between gap-3 rounded-xl bg-slate-50 p-4">
                  <div><div className="text-[11px] text-slate-500">Claim total</div><div className="mt-1 text-2xl font-semibold">{formatMoney(selected.claim.total_amount, selected.claim.currency || 'INR')}</div></div>
                  <div className="text-right text-[11px] text-slate-500">{items.data?.length ?? 0} line items</div>
                </div>
                {items.isLoading ? <LoadingState /> : items.isError ? <ErrorState message={items.error.message} /> : !items.data?.length ? <EmptyState title="No line items" /> : (
                  <TableFrame>
                    <table className="w-full min-w-[560px] text-left text-xs">
                      <thead className="bg-slate-50 text-[10px] uppercase text-slate-500"><tr><th className="px-4 py-3">Description</th><th className="px-4 py-3">Amount</th><th className="px-4 py-3">Source</th><th className="px-4 py-3">Receipt</th></tr></thead>
                      <tbody className="divide-y divide-slate-100">
                        {items.data.map((item) => {
                          const attachmentId = item.snapshot.receipt_attachment_id
                          return (
                            <tr key={item.id}>
                              <td className="px-4 py-3.5"><div className="font-medium">{item.description}</div><div className="mt-1 text-[10px] text-slate-400">{String(item.snapshot.spent_on || '')}</div></td>
                              <td className="px-4 py-3.5 font-semibold">{formatMoney(item.amount, item.currency)}</td>
                              <td className="px-4 py-3.5 text-slate-500">{item.expense_id ? 'Expense' : 'Manual line'}</td>
                              <td className="px-4 py-3.5">{typeof attachmentId === 'string' ? <Button variant="secondary" onClick={() => setReceiptId(attachmentId)}><ExternalLink size={13} /> View</Button> : <span className="text-slate-400">—</span>}</td>
                            </tr>
                          )
                        })}
                      </tbody>
                    </table>
                  </TableFrame>
                )}
                <div className="mt-6 border-t border-slate-100 pt-5">
                  <Field label="Review comment (required when rejecting)">
                    <textarea className={`${inputClassName()} min-h-20`} value={comment} onChange={(event) => setComment(event.target.value)} />
                  </Field>
                  {decide.isError && <div className="mt-3"><ErrorState message={decide.error.message} /></div>}
                  <div className="mt-4 flex flex-wrap justify-end gap-2">
                    <Button variant="danger" disabled={decide.isPending || !comment.trim()} onClick={() => decideAs('REJECTED')}>Reject with reason</Button>
                    <Button disabled={decide.isPending} onClick={() => decideAs('APPROVED')}>Approve claim</Button>
                  </div>
                </div>
              </div>
            </>
          )}
        </Panel>
      </div>
      )}
      {canReadExpenses && (
        <Panel className="mt-5">
          <PanelTitle
            title="Approved expenses"
            description="Expense decisions recorded by Accounts or Super Admin."
          />
          {approvedExpenses.isLoading ? (
            <LoadingState />
          ) : approvedExpenses.isError ? (
            <div className="p-5">
              <ErrorState message={approvedExpenses.error.message} />
            </div>
          ) : !approvedExpenses.data?.length ? (
            <EmptyState
              title="No approved expenses"
              detail="Approved expenses appear here after an administrator records the decision."
            />
          ) : (
            <TableFrame>
              <table className="w-full min-w-[900px] text-left text-xs">
                <thead className="bg-slate-50 text-[10px] uppercase tracking-wide text-slate-500">
                  <tr>
                    <th className="px-5 py-3">Employee</th>
                    <th className="px-5 py-3">Date</th>
                    <th className="px-5 py-3">Category</th>
                    <th className="px-5 py-3">Description</th>
                    <th className="px-5 py-3">Amount</th>
                    <th className="px-5 py-3">Approval</th>
                    <th className="px-5 py-3">Claim state</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {approvedExpenses.data.map((expense) => (
                    <tr key={expense.id} className="hover:bg-slate-50/70">
                      <td className="px-5 py-3.5">
                        <div className="font-medium text-slate-800">{expense.employee_name}</div>
                        <div className="text-[10px] text-slate-400">
                          {expense.employee_code || expense.user_id}
                        </div>
                      </td>
                      <td className="px-5 py-3.5 text-slate-600">{expense.spent_on}</td>
                      <td className="px-5 py-3.5 text-slate-600">{expense.category_name}</td>
                      <td
                        className="max-w-[240px] truncate px-5 py-3.5 text-slate-500"
                        title={expense.description}
                      >
                        {expense.description || '—'}
                      </td>
                      <td className="px-5 py-3.5 font-semibold">
                        {formatMoney(expense.amount, expense.currency)}
                      </td>
                      <td className="px-5 py-3.5">
                        <StatusBadge value={expense.approval_status} />
                        <div className="mt-1 text-[10px] text-slate-400">
                          {expense.approved_at ? formatDate(expense.approved_at) : '—'}
                        </div>
                      </td>
                      <td className="px-5 py-3.5">
                        <StatusBadge value={expense.submitted ? 'CLAIMED' : 'NOT CLAIMED'} />
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </TableFrame>
          )}
        </Panel>
      )}
      {receiptId && <ReceiptPreview attachmentId={receiptId} close={() => setReceiptId(null)} />}
    </div>
  )
}

export function TravelApprovalsPage() {
  const queryClient = useQueryClient()
  const [selectedId, setSelectedId] = useState('')
  const [distanceDraft, setDistanceDraft] = useState<{
    summaryId: string
    value: string
  } | null>(null)
  const [comment, setComment] = useState('')
  const queue = useQuery({
    queryKey: ['travel-approvals'],
    queryFn: () => apiRequest<TravelApprovalQueueItem[]>('/approvals/travel-queue'),
  })
  const rows = queue.data || []
  const selected = rows.find((row) => row.summary.id === selectedId) || rows[0]
  const approvedDistance = selected
    ? distanceDraft?.summaryId === selected.summary.id
      ? distanceDraft.value
      : String(selected.summary.validated_distance_km)
    : ''

  const decide = useMutation({
    mutationFn: (decision: 'APPROVED' | 'REJECTED') =>
      apiRequest<TravelSummary>(
        `/travel/summaries/${selected?.summary.id}/manager-decision`,
        {
          method: 'POST',
          body: {
            decision,
            approved_distance_km: decision === 'APPROVED' ? approvedDistance : undefined,
            comment: comment.trim(),
          },
        },
      ),
    onSuccess: async () => {
      setComment('')
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['travel-approvals'] }),
        queryClient.invalidateQueries({ queryKey: ['reports'] }),
      ])
    },
  })

  function decideAs(decision: 'APPROVED' | 'REJECTED') {
    if (!selected || (decision === 'REJECTED' && !comment.trim())) return
    decide.mutate(decision)
  }

  return (
    <div>
      <PageHeading
        eyebrow="Workflow"
        title="Travel approvals"
        description="Review server-validated daily GPS totals for your team. Approved distance cannot exceed the validated route."
      />
      {queue.isError && <div className="mb-5"><ErrorState message={queue.error.message} /></div>}
      <div className="grid gap-5 xl:grid-cols-[350px_1fr]">
        <Panel>
          <PanelTitle title="Awaiting review" description={`${rows.length} daily summaries`} />
          {queue.isLoading ? <LoadingState /> : rows.length === 0 ? (
            <EmptyState title="No travel summaries awaiting review" />
          ) : (
            <div className="max-h-[720px] divide-y divide-slate-100 overflow-y-auto">
              {rows.map((row) => (
                <button
                  key={row.summary.id}
                  className={`w-full px-4 py-4 text-left hover:bg-slate-50 ${selected?.summary.id === row.summary.id ? 'bg-emerald-50/70' : ''}`}
                  onClick={() => setSelectedId(row.summary.id)}
                >
                  <div className="text-xs font-semibold">{row.employee_name}</div>
                  <div className="mt-1 text-[11px] text-slate-500">{row.summary.travel_date}</div>
                  <div className="mt-1 text-sm font-semibold">
                    {Number(row.summary.validated_distance_km).toFixed(3)} validated km
                  </div>
                </button>
              ))}
            </div>
          )}
        </Panel>
        <Panel>
          {!selected ? <EmptyState title="Select a travel summary" /> : (
            <>
              <PanelTitle
                title={`${selected.employee_name} · ${selected.summary.travel_date}`}
                description="Distance is aggregated from server-validated GPS points."
                action={<StatusBadge value={selected.summary.approval_status} />}
              />
              <div className="grid gap-4 p-5 sm:grid-cols-2">
                <div className="rounded-xl bg-slate-50 p-4">
                  <div className="text-[11px] text-slate-500">Raw distance</div>
                  <div className="mt-1 text-xl font-semibold">
                    {Number(selected.summary.raw_distance_km).toFixed(3)} km
                  </div>
                </div>
                <div className="rounded-xl bg-emerald-50 p-4">
                  <div className="text-[11px] text-emerald-800">Validated distance</div>
                  <div className="mt-1 text-xl font-semibold text-emerald-950">
                    {Number(selected.summary.validated_distance_km).toFixed(3)} km
                  </div>
                </div>
                <Field label="Approved distance (km)">
                  <input
                    aria-label="Approved distance in kilometres"
                    className={inputClassName()}
                    max={String(selected.summary.validated_distance_km)}
                    min="0.001"
                    required
                    step="0.001"
                    type="number"
                    value={approvedDistance}
                    onChange={(event) => setDistanceDraft({
                      summaryId: selected.summary.id,
                      value: event.target.value,
                    })}
                  />
                </Field>
                <Field label="Review comment (required when rejecting)">
                  <textarea
                    className={`${inputClassName()} min-h-20`}
                    value={comment}
                    onChange={(event) => setComment(event.target.value)}
                  />
                </Field>
                {decide.isError && <div className="sm:col-span-2"><ErrorState message={decide.error.message} /></div>}
                <div className="sm:col-span-2 flex flex-wrap justify-end gap-2">
                  <Button
                    variant="danger"
                    disabled={decide.isPending || !comment.trim()}
                    onClick={() => decideAs('REJECTED')}
                  >
                    Reject with reason
                  </Button>
                  <Button
                    disabled={
                      decide.isPending ||
                      !approvedDistance ||
                      Number(approvedDistance) <= 0 ||
                      Number(approvedDistance) > Number(selected.summary.validated_distance_km)
                    }
                    onClick={() => decideAs('APPROVED')}
                  >
                    Approve distance
                  </Button>
                </div>
              </div>
            </>
          )}
        </Panel>
      </div>
    </div>
  )
}

export function PaymentsPage() {
  const queryClient = useQueryClient()
  const [selectedId, setSelectedId] = useState('')
  const [amount, setAmount] = useState('')
  const [paidOn, setPaidOn] = useState(() => localDateString())
  const [reference, setReference] = useState('')
  const [startDate, setStartDate] = useState(dateRange().start)
  const [endDate, setEndDate] = useState(dateRange().end)
  const range = queryRange(startDate, endDate)
  const queue = useQuery({
    queryKey: ['payment-queue'],
    queryFn: () => apiRequest<PayableClaim[]>('/payments/queue'),
  })
  const history = useQuery({
    queryKey: ['payment-history', startDate, endDate],
    queryFn: () => apiRequest<Payment[]>(`/admin/payments?${range}&limit=500`),
  })
  const selected = queue.data?.find((claim) => claim.id === selectedId) || queue.data?.[0]
  const recordPayment = useMutation({
    mutationFn: () =>
      apiRequest<PaymentCreated>(`/claims/${selected?.id}/payment`, {
        method: 'POST',
        body: { amount, paid_on: paidOn, reference: reference.trim() },
      }),
    onSuccess: async () => {
      setAmount('')
      setReference('')
      setSelectedId('')
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['payment-queue'] }),
        queryClient.invalidateQueries({ queryKey: ['payment-history'] }),
        queryClient.invalidateQueries({ queryKey: ['payments'] }),
      ])
    },
  })

  function submitPayment(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    recordPayment.mutate()
  }

  return (
    <div>
      <PageHeading
        eyebrow="Accounts"
        title="Payment history"
        description="Record an approved claim payment and reconcile historical payments by date."
        actions={<><input aria-label="Start date" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs" type="date" value={startDate} onChange={(event) => setStartDate(event.target.value)} /><input aria-label="End date" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs" type="date" value={endDate} onChange={(event) => setEndDate(event.target.value)} /></>}
      />
      <div className="grid gap-5 xl:grid-cols-[0.8fr_1.2fr]">
        <Panel>
          <PanelTitle title="Ready for payment" description="Claims approved by accounts and awaiting payment." />
          {queue.isLoading ? <LoadingState /> : queue.isError ? <div className="p-5"><ErrorState message={queue.error.message} /></div> : !queue.data?.length ? <EmptyState title="No approved claims to pay" /> : (
            <div className="divide-y divide-slate-100">
              {queue.data.map((claim) => <button key={claim.id} className={`w-full px-5 py-4 text-left hover:bg-slate-50 ${selected?.id === claim.id ? 'bg-emerald-50/70' : ''}`} onClick={() => { setSelectedId(claim.id); setAmount(String(claim.total_amount)) }}><div className="flex items-center justify-between gap-2"><span className="text-sm font-semibold">{claim.employee_name}</span><span className="text-sm font-semibold">{formatMoney(claim.total_amount, claim.currency || 'INR')}</span></div><div className="mt-1 text-[11px] text-slate-500">{claim.claim_year}-{String(claim.claim_month).padStart(2, '0')} · {claim.status}</div></button>)}
            </div>
          )}
        </Panel>
        <Panel>
          <PanelTitle title="Record payment" description="The amount must match the approved claim total." />
          {!selected ? <EmptyState title="Select an approved claim" /> : (
            <form className="grid gap-4 p-5 sm:grid-cols-2" onSubmit={submitPayment}>
              <div className="sm:col-span-2 rounded-xl bg-slate-50 p-4"><div className="text-xs text-slate-500">{selected.employee_name} · claim {selected.claim_year}-{String(selected.claim_month).padStart(2, '0')}</div><div className="mt-1 text-xl font-semibold">{formatMoney(selected.total_amount, selected.currency || 'INR')}</div></div>
              <Field label="Payment amount"><input className={inputClassName()} required min="0.01" step="0.01" type="number" value={amount} onChange={(event) => setAmount(event.target.value)} /></Field>
              <Field label="Paid on"><input className={inputClassName()} required type="date" value={paidOn} onChange={(event) => setPaidOn(event.target.value)} /></Field>
              <Field label="Payment reference"><input className={inputClassName()} maxLength={120} required value={reference} onChange={(event) => setReference(event.target.value)} /></Field>
              {recordPayment.isError && <div className="sm:col-span-2"><ErrorState message={recordPayment.error.message} /></div>}
              <div className="flex items-end"><Button type="submit" disabled={recordPayment.isPending}>Confirm payment</Button></div>
            </form>
          )}
        </Panel>
      </div>
      <Panel className="mt-5">
        <PanelTitle title="Recorded payments" description="Latest 500 records in the selected paid date range." />
        {history.isLoading ? <LoadingState /> : history.isError ? <div className="p-5"><ErrorState message={history.error.message} /></div> : !history.data?.length ? <EmptyState title="No payments in this period" /> : (
          <TableFrame>
            <table className="w-full min-w-[760px] text-left text-xs">
              <thead className="bg-slate-50 text-[10px] uppercase text-slate-500"><tr><th className="px-5 py-3">Employee</th><th className="px-5 py-3">Claim</th><th className="px-5 py-3">Paid on</th><th className="px-5 py-3">Amount</th><th className="px-5 py-3">Reference</th><th className="px-5 py-3">Recorded by</th></tr></thead>
              <tbody className="divide-y divide-slate-100">{history.data.map((payment) => <tr key={payment.id}><td className="px-5 py-3.5 font-medium">{payment.employee_name}</td><td className="px-5 py-3.5 font-mono text-[10px]">{payment.claim_id.slice(0, 12)}</td><td className="px-5 py-3.5">{payment.paid_on}</td><td className="px-5 py-3.5 font-semibold">{formatMoney(payment.amount, payment.currency)}</td><td className="px-5 py-3.5">{payment.reference}</td><td className="px-5 py-3.5 font-mono text-[10px]">{payment.paid_by_id.slice(0, 12)}</td></tr>)}</tbody>
            </table>
          </TableFrame>
        )}
      </Panel>
    </div>
  )
}

export function ReportsPage() {
  const { state } = useAuth()
  const permissions = state.status === 'signed-in' ? state.profile.permissions : []
  const range = dateRange()
  const [startDate, setStartDate] = useState(range.start)
  const [endDate, setEndDate] = useState(range.end)
  const [exporting, setExporting] = useState<string | null>(null)
  const [exportError, setExportError] = useState<string | null>(null)
  const query = queryRange(startDate, endDate)
  const canAttendance = permissions.includes('reports.attendance')
  const canTravel = permissions.includes('reports.travel')
  const canPetrol = permissions.includes('reports.petrol')
  const canExpenses = permissions.includes('reports.expenses')
  const canClaims = permissions.includes('reports.claims')
  const attendance = useQuery({
    queryKey: ['report', 'attendance', startDate, endDate],
    queryFn: () => apiRequest<{ sign_ins: number; sign_outs: number; event_count: number }>(`/reports/attendance?${query}`),
    enabled: canAttendance,
  })
  const travel = useQuery({
    queryKey: ['report', 'travel', startDate, endDate],
    queryFn: () => apiRequest<{ session_count: number; raw_distance_km: string | number; validated_distance_km: string | number }>(`/reports/travel?${query}`),
    enabled: canTravel,
  })
  const petrol = useQuery({
    queryKey: ['report', 'petrol', startDate, endDate],
    queryFn: () => apiRequest<{ validated_distance_km: string | number; estimated_amount: string | number | null; estimated_amount_by_currency: Record<string, string | number> | null; currency: string | null; warning: string }>(`/reports/petrol?${query}`),
    enabled: canPetrol,
  })
  const expenses = useQuery({
    queryKey: ['report', 'expenses', startDate, endDate],
    queryFn: () => apiRequest<{ expense_count: number; totals_by_currency: Record<string, string | number> }>(`/reports/expenses?${query}`),
    enabled: canExpenses,
  })
  const claims = useQuery({
    queryKey: ['report', 'claims', startDate, endDate],
    queryFn: () => apiRequest<ClaimStatusReport>(`/reports/claims?${query}`),
    enabled: canClaims,
  })

  async function exportCsv(report: 'attendance' | 'travel' | 'expenses' | 'claims') {
    setExporting(report)
    setExportError(null)
    try {
      const blob = await apiBlob(`/reports/export?report=${report}&${query}`)
      const url = URL.createObjectURL(blob)
      const anchor = document.createElement('a')
      anchor.href = url
      anchor.download = `officetrack-${report}-${startDate}-${endDate}.csv`
      document.body.appendChild(anchor)
      anchor.click()
      anchor.remove()
      window.setTimeout(() => URL.revokeObjectURL(url), 1000)
    } catch (error) {
      setExportError(error instanceof Error ? error.message : 'Export failed')
    } finally {
      setExporting(null)
    }
  }

  return (
    <div>
      <PageHeading
        eyebrow="Analytics"
        title="Reports & exports"
        description="Summary totals are returned by the API; CSV exports use the same date range and server-side role scope."
        actions={<><input aria-label="Start date" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs" type="date" value={startDate} onChange={(event) => setStartDate(event.target.value)} /><input aria-label="End date" className="rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs" type="date" value={endDate} onChange={(event) => setEndDate(event.target.value)} /></>}
      />
      {exportError && <div className="mb-5"><ErrorState message={exportError} /></div>}
      <div className="grid gap-5 md:grid-cols-2">
        {canAttendance && (
          <Panel>
            <PanelTitle title="Attendance" action={<Button variant="secondary" disabled={exporting === 'attendance'} onClick={() => void exportCsv('attendance')}><Download size={14} /> Export CSV</Button>} />
            {attendance.isLoading ? <LoadingState /> : attendance.isError ? <div className="p-5"><ErrorState message={attendance.error.message} /></div> : <div className="grid grid-cols-3 gap-3 p-5"><div><div className="text-[11px] text-slate-500">Sign-ins</div><div className="mt-1 text-xl font-semibold">{attendance.data?.sign_ins}</div></div><div><div className="text-[11px] text-slate-500">Sign-outs</div><div className="mt-1 text-xl font-semibold">{attendance.data?.sign_outs}</div></div><div><div className="text-[11px] text-slate-500">Events</div><div className="mt-1 text-xl font-semibold">{attendance.data?.event_count}</div></div></div>}
          </Panel>
        )}
        {canTravel && (
          <Panel>
            <PanelTitle title="Duty travel" action={<Button variant="secondary" disabled={exporting === 'travel'} onClick={() => void exportCsv('travel')}><Download size={14} /> Export CSV</Button>} />
            {travel.isLoading ? <LoadingState /> : travel.isError ? <div className="p-5"><ErrorState message={travel.error.message} /></div> : <div className="grid grid-cols-3 gap-3 p-5"><div><div className="text-[11px] text-slate-500">Sessions</div><div className="mt-1 text-xl font-semibold">{travel.data?.session_count}</div></div><div><div className="text-[11px] text-slate-500">Raw km</div><div className="mt-1 text-xl font-semibold">{Number(travel.data?.raw_distance_km || 0).toFixed(2)}</div></div><div><div className="text-[11px] text-slate-500">Validated km</div><div className="mt-1 text-xl font-semibold text-emerald-800">{Number(travel.data?.validated_distance_km || 0).toFixed(2)}</div></div></div>}
          </Panel>
        )}
        {canPetrol && (
          <Panel>
            <PanelTitle title="Petrol estimate" />
            {petrol.isLoading ? <LoadingState /> : petrol.isError ? <div className="p-5"><ErrorState message={petrol.error.message} /></div> : <div className="p-5"><div className="text-2xl font-semibold">{petrol.data?.estimated_amount !== null && petrol.data?.currency ? formatMoney(petrol.data?.estimated_amount || 0, petrol.data.currency) : petrol.data?.estimated_amount_by_currency ? Object.entries(petrol.data.estimated_amount_by_currency).map(([currency, value]) => formatMoney(value, currency)).join(' · ') : 'Unavailable'}</div><div className="mt-2 text-xs text-slate-500">{petrol.data?.warning}</div></div>}
          </Panel>
        )}
        {canExpenses && (
          <Panel>
            <PanelTitle title="Expenses" action={<Button variant="secondary" disabled={exporting === 'expenses'} onClick={() => void exportCsv('expenses')}><Download size={14} /> Export CSV</Button>} />
            {expenses.isLoading ? <LoadingState /> : expenses.isError ? <div className="p-5"><ErrorState message={expenses.error.message} /></div> : <div className="p-5"><div className="text-2xl font-semibold">{expenses.data?.expense_count} records</div><div className="mt-3 flex flex-wrap gap-2">{Object.entries(expenses.data?.totals_by_currency || {}).map(([currency, total]) => <span key={currency} className="rounded-lg bg-slate-50 px-3 py-2 text-xs font-medium">{formatMoney(total, currency)}</span>)}</div></div>}
          </Panel>
        )}
        {canClaims && (
          <Panel>
            <PanelTitle title="Monthly claims" action={<Button variant="secondary" disabled={exporting === 'claims'} onClick={() => void exportCsv('claims')}><Download size={14} /> Export CSV</Button>} />
            {claims.isLoading ? <LoadingState /> : claims.isError ? <div className="p-5"><ErrorState message={claims.error.message} /></div> : <div className="p-5"><div className="text-2xl font-semibold">{claims.data?.claim_count} claims</div><div className="mt-4 grid grid-cols-2 gap-2">{Object.entries(claims.data?.count_by_status || {}).filter(([, count]) => count > 0).map(([status, count]) => <div key={status} className="flex items-center justify-between rounded-lg bg-slate-50 px-3 py-2 text-xs"><span className="text-slate-600">{status.replaceAll('_', ' ')}</span><span className="font-semibold">{count}</span></div>)}</div><div className="mt-3 flex flex-wrap gap-2">{Object.entries(claims.data?.totals_by_currency || {}).map(([currency, total]) => <span key={currency} className="rounded-lg bg-emerald-50 px-3 py-2 text-xs font-medium text-emerald-900">{formatMoney(total, currency)}</span>)}</div></div>}
          </Panel>
        )}
      </div>
    </div>
  )
}

export function AuditPage() {
  const logs = useQuery({
    queryKey: ['audit-logs'],
    queryFn: () => apiRequest<AuditLog[]>('/admin/audit-logs?limit=300'),
  })
  return (
    <div>
      <PageHeading eyebrow="Security" title="Audit log" description="Recent administrative and financial actions recorded by the API." />
      <Panel>
        <PanelTitle title="Recent events" description="Super administrator access only" />
        {logs.isLoading ? <LoadingState /> : logs.isError ? <div className="p-5"><ErrorState message={logs.error.message} /></div> : (logs.data || []).length === 0 ? <EmptyState title="No audit events recorded" /> : (
          <TableFrame>
            <table className="w-full min-w-[780px] text-left text-xs">
              <thead className="bg-slate-50 text-[10px] uppercase text-slate-500"><tr><th className="px-5 py-3">Time</th><th className="px-5 py-3">Action</th><th className="px-5 py-3">Resource</th><th className="px-5 py-3">Actor</th><th className="px-5 py-3">Resource ID</th></tr></thead>
              <tbody className="divide-y divide-slate-100">{(logs.data || []).map((log) => <tr key={log.id}><td className="px-5 py-3.5 text-slate-500">{formatDate(log.occurred_at)}</td><td className="px-5 py-3.5 font-medium">{log.action}</td><td className="px-5 py-3.5">{log.resource_type}</td><td className="px-5 py-3.5 font-mono text-[10px]">{log.actor_id?.slice(0, 12) || 'System'}</td><td className="px-5 py-3.5 font-mono text-[10px]">{log.resource_id?.slice(0, 12) || '—'}</td></tr>)}</tbody>
            </table>
          </TableFrame>
        )}
      </Panel>
    </div>
  )
}
