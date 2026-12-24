import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { apiRequest } from '../lib/api'
import { ApprovalsPage, ExpensesPage, TravelApprovalsPage } from './FinancePages'

vi.mock('../lib/api', () => ({
  apiRequest: vi.fn(),
  apiBlob: vi.fn(),
}))

vi.mock('../auth/useAuth', () => ({
  useAuth: () => ({
    state: {
      status: 'signed-in',
      profile: {
        role: 'ACCOUNTS',
        permissions: ['expenses.approve', 'expenses.read', 'claims.accounts_review'],
      },
    },
  }),
}))

afterEach(cleanup)

const queueItem = {
  summary: {
    id: 'summary-1',
    travel_date: '2026-12-22',
    raw_distance_km: '3.000',
    validated_distance_km: '2.500',
    approved_distance_km: null,
    approval_status: 'PENDING' as const,
    approved_by_id: null,
    approved_at: null,
    rejection_comment: null,
    rate_per_km: null,
    currency: null,
    amount: null,
  },
  employee_id: 'employee-1',
  employee_name: 'Test Employee',
}

describe('travel approvals', () => {
  beforeEach(() => {
    vi.mocked(apiRequest).mockReset()
    vi.mocked(apiRequest).mockImplementation(async (path) => {
      if (path === '/approvals/travel-queue') return [queueItem] as never
      return { ...queueItem.summary, approval_status: 'APPROVED' } as never
    })
  })

  describe('approved expense history', () => {
    it('shows approved expenses in the Admin Approvals page', async () => {
      const approvedExpense = {
        id: 'expense-approved-1',
        spent_on: '2026-12-22',
        category_id: 'category-1',
        amount: '50.00',
        currency: 'INR',
        description: 'Parking receipt',
        payment_mode: 'UPI',
        attachment_id: null,
        submitted: false,
        approval_status: 'APPROVED' as const,
        approved_by_id: 'accounts-1',
        approved_at: '2026-12-22T12:00:00Z',
        rejection_comment: null,
        user_id: 'user-1',
        employee_id: 'employee-1',
        employee_code: 'EMP-1',
        employee_name: 'Test Employee',
        category_name: 'Parking',
      }
      vi.mocked(apiRequest).mockReset()
      vi.mocked(apiRequest).mockImplementation(async (path) => {
        if (path === '/admin/expenses?approval_status=APPROVED&limit=500') {
          return [approvedExpense] as never
        }
        if (path === '/approvals/accounts-queue') return [] as never
        return [] as never
      })
      const client = new QueryClient({
        defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
      })

      render(
        <QueryClientProvider client={client}>
          <ApprovalsPage />
        </QueryClientProvider>,
      )

      expect(await screen.findByText('Approved expenses')).toBeInTheDocument()
      expect(await screen.findByText('Parking receipt')).toBeInTheDocument()
      expect(screen.getByText('Test Employee')).toBeInTheDocument()
      expect(screen.getByText('APPROVED')).toBeInTheDocument()
      expect(apiRequest).toHaveBeenCalledWith(
        '/admin/expenses?approval_status=APPROVED&limit=500',
      )
    })
  })

  describe('expense review approval guidance', () => {
    const expenseRecord: {
      id: string
      spent_on: string
      category_id: string
      amount: string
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
      employee_id: string
      employee_code: string
      employee_name: string
      category_name: string
    } = {
      id: 'expense-1',
      spent_on: '2026-12-22',
      category_id: 'category-1',
      amount: '50.00',
      currency: 'INR',
      description: 'Parking',
      payment_mode: 'UPI',
      attachment_id: null,
      submitted: false,
      approval_status: 'PENDING' as const,
      approved_by_id: null,
      approved_at: null,
      rejection_comment: null,
      user_id: 'user-1',
      employee_id: 'employee-1',
      employee_code: 'EMP-1',
      employee_name: 'Test Employee',
      category_name: 'Parking',
    }

    let currentExpense = { ...expenseRecord }

    beforeEach(() => {
      currentExpense = { ...expenseRecord }
      vi.mocked(apiRequest).mockReset()
      vi.mocked(apiRequest).mockImplementation(async (path, options) => {
        if (path.startsWith('/admin/expenses?')) return [currentExpense] as never
        if (path.endsWith('/decision')) {
          const body = options?.body as {
            decision: 'APPROVED' | 'REJECTED'
            comment: string
          }
          currentExpense = {
            ...currentExpense,
            approval_status: body.decision,
            approved_by_id: 'accounts-1',
            approved_at: '2026-12-22T12:00:00Z',
            rejection_comment: body.decision === 'REJECTED' ? body.comment : null,
          }
          return currentExpense as never
        }
        return [] as never
      })
    })

    it('allows an authorized accounts user to approve a reviewed draft expense', async () => {
      const client = new QueryClient({
        defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
      })
      render(
        <QueryClientProvider client={client}>
          <MemoryRouter>
            <ExpensesPage />
          </MemoryRouter>
        </QueryClientProvider>,
      )

      expect(await screen.findByText('Approve each expense before it is claimed')).toBeInTheDocument()
      fireEvent.click(await screen.findByRole('button', { name: 'Review' }))
      fireEvent.click(await screen.findByRole('button', { name: 'Approve expense' }))

      await waitFor(() => {
        expect(apiRequest).toHaveBeenCalledWith(
          '/admin/expenses/expense-1/decision',
          {
            method: 'POST',
            body: { decision: 'APPROVED', comment: '' },
          },
        )
      })
      expect(await screen.findByText('Approved and eligible for a monthly claim.')).toBeInTheDocument()
    })

    it('requires a rejection reason and displays it on the reviewed expense', async () => {
      const client = new QueryClient({
        defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
      })
      render(
        <QueryClientProvider client={client}>
          <MemoryRouter>
            <ExpensesPage />
          </MemoryRouter>
        </QueryClientProvider>,
      )

      fireEvent.click(await screen.findByRole('button', { name: 'Review' }))
      const reject = await screen.findByRole('button', { name: 'Reject expense' })
      expect(reject).toBeDisabled()
      fireEvent.change(screen.getByLabelText('Rejection reason (required to reject)'), {
        target: { value: 'Receipt is unreadable' },
      })
      fireEvent.click(reject)

      await waitFor(() => {
        expect(apiRequest).toHaveBeenCalledWith(
          '/admin/expenses/expense-1/decision',
          {
            method: 'POST',
            body: { decision: 'REJECTED', comment: 'Receipt is unreadable' },
          },
        )
      })
      expect(await screen.findByText('Rejection reason:')).toBeInTheDocument()
      expect(await screen.findByText('Receipt is unreadable')).toBeInTheDocument()
    })
  })

  it('posts manager-approved distance from the selected server summary', async () => {
    const client = new QueryClient({
      defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
    })
    render(
      <QueryClientProvider client={client}>
        <TravelApprovalsPage />
      </QueryClientProvider>,
    )

    expect(await screen.findByText('Test Employee')).toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Approve distance' }))

    await waitFor(() => {
      expect(apiRequest).toHaveBeenCalledWith(
        '/travel/summaries/summary-1/manager-decision',
        {
          method: 'POST',
          body: {
            decision: 'APPROVED',
            approved_distance_km: '2.500',
            comment: '',
          },
        },
      )
    })
  })
})
