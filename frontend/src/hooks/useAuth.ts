import { useState, useCallback, useEffect } from 'react'

export interface AuthUser {
  email: string
  plan: 'FREE' | 'STARTER' | 'PRO'
  firstName?: string | null
  lastName?: string | null
  maxFileSizeMb?: number
  maxFilesPerJob?: number
  hdDownloadAvailable?: boolean
  emailVerified?: boolean
  monthlyImagesRemaining?: number
  monthlyJobLimit?: number
  monthlyApiJobCount?: number
  monthlyUiJobCount?: number
  admin?: boolean
  /** Set while a cancelled subscription still runs (ISO timestamp). */
  subscriptionCancelAt?: string | null
}

export function useAuth() {
  const [user, setUser] = useState<AuthUser | null>(null)
  const [loading, setLoading] = useState(true)

  const fetchMe = useCallback(async () => {
    try {
      const res = await fetch('/api/v1/auth/me', {
        credentials: 'include',
      })
      if (!res.ok) {
        // Any other status (a restart, a proxy error) says nothing about the session.
        if ([401, 403, 404].includes(res.status)) setUser(null)
        return
      }
      const data = await res.json()
      setUser(data as AuthUser)
    } catch {
      // Offline: keep what is known. On the first load that is "logged out" anyway.
    }
  }, [])

  // Check session on mount — cookie is sent automatically by the browser
  useEffect(() => {
    fetchMe().finally(() => setLoading(false))
  }, [fetchMe])

  const login = useCallback((userData: AuthUser) => {
    setUser(userData)
  }, [])

  const logout = useCallback(async () => {
    try {
      await fetch('/api/v1/auth/logout', {
        method: 'POST',
        credentials: 'include',
      })
    } catch {
      // ignore network errors on logout cleanup
    }
    setUser(null)
    // Full reload clears all client state and ensures cookies are flushed
    window.location.reload()
  }, [])

  const getToken = useCallback(() => null, [])

  return { user, loading, login, logout, getToken, refetch: fetchMe }
}
