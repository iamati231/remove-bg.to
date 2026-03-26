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

const TOKEN_KEY = 'auth_token'

export function useAuth() {
  const [user, setUser] = useState<AuthUser | null>(null)
  const [loading, setLoading] = useState(true)

  const fetchMe = useCallback(async (token: string) => {
    try {
      const res = await fetch('/api/v1/auth/me', {
        headers: { Authorization: `Bearer ${token}` },
      })
      if (!res.ok) { localStorage.removeItem(TOKEN_KEY); setUser(null); return }
      const data = await res.json()
      setUser(data as AuthUser)
    } catch {
      setUser(null)
    }
  }, [])

  useEffect(() => {
    const token = localStorage.getItem(TOKEN_KEY)
    if (token) { fetchMe(token).finally(() => setLoading(false)) }
    else { setLoading(false) }
  }, [fetchMe])

  const login = useCallback((token: string, userData: AuthUser) => {
    localStorage.setItem(TOKEN_KEY, token)
    setUser(userData)
  }, [])

  const logout = useCallback(() => {
    localStorage.removeItem(TOKEN_KEY)
    setUser(null)
  }, [])

  const getToken = useCallback(() => localStorage.getItem(TOKEN_KEY), [])

  return { user, loading, login, logout, getToken }
}
