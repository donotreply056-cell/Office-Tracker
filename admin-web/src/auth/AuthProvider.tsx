import {
  useCallback,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { AuthContext, type AuthState } from './AuthContext'
import { clearSessionTokens, login, logout, restoreProfile } from '../lib/api'

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient()
  const [state, setState] = useState<AuthState>({ status: 'loading' })

  useEffect(() => {
    let active = true
    const handleUnauthorized = () => {
      clearSessionTokens()
      queryClient.clear()
      setState({ status: 'signed-out', error: 'Your session expired or was revoked. Please sign in again.' })
    }
    window.addEventListener('officetrack:unauthorized', handleUnauthorized)
    void restoreProfile()
      .then((profile) => {
        if (active) {
          setState(profile ? { status: 'signed-in', profile } : { status: 'signed-out' })
        }
      })
      .catch((error: unknown) => {
        clearSessionTokens()
        if (active) {
          setState({
            status: 'signed-out',
            error: error instanceof Error ? error.message : 'Unable to restore the session',
          })
        }
      })
    return () => {
      active = false
      window.removeEventListener('officetrack:unauthorized', handleUnauthorized)
    }
  }, [queryClient])

  const signIn = useCallback(async (username: string, password: string) => {
    queryClient.clear()
    setState({ status: 'loading' })
    try {
      const profile = await login(username, password)
      setState({ status: 'signed-in', profile })
    } catch (error) {
      clearSessionTokens()
      setState({
        status: 'signed-out',
        error: error instanceof Error ? error.message : 'Unable to sign in',
      })
    }
  }, [queryClient])

  const signOut = useCallback(async () => {
    queryClient.clear()
    if (state.status !== 'signed-in') {
      clearSessionTokens()
      setState({ status: 'signed-out' })
      return
    }
    try {
      await logout()
    } catch (error) {
      setState({
        status: 'signed-out',
        error: `Signed out locally, but server logout failed: ${
          error instanceof Error ? error.message : 'Unknown error'
        }`,
      })
      return
    }
    setState({ status: 'signed-out' })
  }, [queryClient, state.status])

  const value = useMemo(() => ({ state, signIn, signOut }), [state, signIn, signOut])
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
