import { useState } from 'react'
import { useTranslation } from 'react-i18next'

interface Props {
  token: string
  onBack: () => void
}

export function ResetPasswordPage({ token, onBack }: Props) {
  const { t } = useTranslation()
  const [password, setPassword] = useState('')
  const [loading, setLoading] = useState(false)
  const [success, setSuccess] = useState(false)
  const [error, setError] = useState('')

  const handleSubmit = async () => {
    if (!password) return
    setLoading(true)
    setError('')
    try {
      const res = await fetch('/api/v1/auth/reset-password', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ token, password }),
      })
      const data = await res.json()
      if (res.ok && data.success) {
        setSuccess(true)
      } else {
        const code: string = data.error ?? ''
        const codeMap: Record<string, string> = {
          PASSWORD_TOO_SHORT: t('auth.errorPasswordTooWeak'),
          PASSWORD_TOO_WEAK: t('auth.errorPasswordTooWeak'),
        }
        setError(codeMap[code] ?? t('auth.resetPasswordError'))
      }
    } catch {
      setError('Network error')
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="mx-auto max-w-sm px-4 py-16">
      <div className="rounded-2xl border border-gray-200 bg-white p-8 shadow-sm dark:border-gray-700 dark:bg-gray-800">
        <h1 className="mb-2 text-xl font-bold text-gray-900 dark:text-white">{t('auth.resetPasswordTitle')}</h1>
        <p className="mb-6 text-sm text-gray-500 dark:text-gray-400">{t('auth.resetPasswordDesc')}</p>

        {success ? (
          <div className="rounded-xl border border-green-200 bg-green-50 px-4 py-3 text-sm text-green-700 dark:bg-green-900/20 dark:border-green-700 dark:text-green-300">
            {t('auth.resetPasswordSuccess')}
          </div>
        ) : (
          <>
            <input
              type="password"
              placeholder={t('auth.passwordPlaceholder')}
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              onKeyDown={(e) => e.key === 'Enter' && handleSubmit()}
              className="w-full rounded-xl border border-gray-300 bg-white px-4 py-2.5 text-sm text-gray-900 [@media(pointer:coarse)]:text-base placeholder-gray-500 focus:border-indigo-500 focus:outline-none focus:ring-1 focus:ring-indigo-500 dark:border-gray-600 dark:bg-gray-700 dark:text-white dark:placeholder-gray-300"
            />
            <p className="mt-1 text-xs text-gray-500 dark:text-gray-400">{t('auth.passwordHint')}</p>
            {error && <p className="mt-2 text-sm text-red-600 dark:text-red-400">{error}</p>}
            <button
              onClick={handleSubmit}
              disabled={loading || password.length < 8}
              className="mt-4 w-full rounded-xl bg-indigo-600 px-4 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-50 transition-colors"
            >
              {loading ? '…' : t('auth.resetPasswordBtn')}
            </button>
          </>
        )}

        <button
          onClick={onBack}
          className="mt-4 w-full text-center text-xs text-gray-500 hover:text-gray-700 dark:text-gray-400 dark:hover:text-gray-200 hover:underline transition-colors"
        >
          {t('auth.backToLogin')}
        </button>
      </div>
    </div>
  )
}
