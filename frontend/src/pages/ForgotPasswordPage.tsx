import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { accountErrorKey } from '../utils/password'

interface Props {
  lang: string
  onBack: () => void
}

export function ForgotPasswordPage({ lang, onBack }: Props) {
  const { t } = useTranslation()
  const [email, setEmail] = useState('')
  const [loading, setLoading] = useState(false)
  const [sent, setSent] = useState(false)
  const [error, setError] = useState('')

  const handleSubmit = async () => {
    if (!email.includes('@')) return
    setLoading(true)
    setError('')
    try {
      const res = await fetch('/api/v1/auth/forgot-password', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email: email.trim().toLowerCase(), lang }),
      })
      if (res.ok) {
        setSent(true)
      } else {
        const data = await res.json()
        // Never the server's own words: they are not translated.
        setError(t(accountErrorKey(data.error) ?? 'errors.unknown'))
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
        <h1 className="mb-2 text-xl font-bold text-gray-900 dark:text-white">{t('auth.forgotPasswordTitle')}</h1>
        <p className="mb-6 text-sm text-gray-500 dark:text-gray-400">{t('auth.forgotPasswordDesc')}</p>

        {sent ? (
          <div className="rounded-xl border border-green-200 bg-green-50 px-4 py-3 text-sm text-green-700 dark:bg-green-900/20 dark:border-green-700 dark:text-green-300">
            {t('auth.forgotPasswordSent')}
          </div>
        ) : (
          <>
            <input
              type="email"
              placeholder={t('auth.emailPlaceholder')}
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              onKeyDown={(e) => e.key === 'Enter' && handleSubmit()}
              className="w-full rounded-xl border border-gray-300 bg-white px-4 py-2.5 text-sm text-gray-900 [@media(pointer:coarse)]:text-base placeholder-gray-500 focus:border-indigo-500 focus:outline-none focus:ring-1 focus:ring-indigo-500 dark:border-gray-600 dark:bg-gray-700 dark:text-white dark:placeholder-gray-300"
            />
            {error && <p className="mt-2 text-sm text-red-600 dark:text-red-400">{error}</p>}
            <button
              onClick={handleSubmit}
              disabled={loading || !email.includes('@')}
              className="mt-4 w-full rounded-xl bg-indigo-600 px-4 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-50 transition-colors"
            >
              {loading ? '…' : t('auth.forgotPasswordBtn')}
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
