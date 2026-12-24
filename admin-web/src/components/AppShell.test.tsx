import { cleanup, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { AppShell } from './AppShell'

vi.mock('../auth/useAuth', () => ({
  useAuth: () => ({
    state: {
      status: 'signed-in',
      profile: {
        role: 'ACCOUNTS',
        name: 'Accounts User',
        permissions: ['claims.accounts_review', 'expenses.read'],
      },
    },
    signOut: vi.fn(),
  }),
}))

afterEach(cleanup)

describe('Admin application shell', () => {
  it('uses the Approvals page title for the claim and expense history screen', () => {
    render(
      <MemoryRouter initialEntries={['/approvals']}>
        <Routes>
          <Route element={<AppShell />}>
            <Route path="/approvals" element={<div>Approval content</div>} />
          </Route>
        </Routes>
      </MemoryRouter>,
    )

    expect(screen.getByRole('heading', { name: 'Approvals', level: 1 })).toBeInTheDocument()
    expect(screen.getByText('Approval content')).toBeInTheDocument()
  })
})
