import { useState, useCallback, useEffect } from 'react'

export interface AuthUser {
  email: string
  plan: 'FREE' | 'STARTER' | 'PRO'
  maxFileSizeMb?: number
  maxFilesPerJob?: number
  hdDownloadAvailable?: boolean
  emailVerified?: boolean
  monthlyImagesRemaining?: number
}

export function useAuth() {
  const [user, setUser] = useState<AuthUser | null>(null)
  const [loading, setLoading] = useState(true)

  const fetchMe = useCallback(async () => {
    try {
      const res = await fetch('/api/v1/auth/me', {
        credentials: 'include', // sends HttpOnly cookie automatically
      })
      if (!res.ok) { setUser(null); return }
      const data = await res.json()
      setUser(data as AuthUser)
    } catch {
      setUser(null)
    }
  }, [])

  // Check session on mount — cookie is sent automatically by the browser
  useEffect(() => {
    fetchMe().finally(() => setLoading(false))
  }, [fetchMe])

  const login = useCallback((userData: AuthUser) => {
    // Cookie is already set by the server response; just update local state
    setUser(userData)
  }, [])

  const logout = useCallback(async () => {
    try {
      await fetch('/api/v1/auth/logout', {
        method: 'POST',
        credentials: 'include',
      })
    } catch { /* ignore network errors on logout */ }
    setUser(null)
  }, [])

  return { user, loading, login, logout }
}
