import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { AuthUser } from '../hooks/useAuth'

interface Props {
  onClose: () => void
  onSuccess: (user: AuthUser) => void
  initialTab?: 'login' | 'register'
  onForgotPassword?: () => void
}

export function AuthModal({ onClose, onSuccess, initialTab = 'login', onForgotPassword }: Props) {
  const { t } = useTranslation()
  const [tab, setTab] = useState<'login' | 'register'>(initialTab)
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [registrationPending, setRegistrationPending] = useState(false)
  const [resendLoading, setResendLoading] = useState(false)
  const [resendDone, setResendDone] = useState(false)

  const handleSubmit = async () => {
    setError('')
    if (!email.includes('@') || password.length < 8) {
      setError(t('auth.validationError'))
      return
    }
    setLoading(true)
    try {
      const endpoint = tab === 'login' ? '/api/v1/auth/login' : '/api/v1/auth/register'
      const res = await fetch(endpoint, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        credentials: 'include', // ensures Set-Cookie from server is stored by the browser
        body: JSON.stringify({ email, password, lang: localStorage.getItem('lang') || 'de' }),
      })
      const data = await res.json()
      if (!res.ok) throw new Error(data.error || 'Fehler')

      if (data.emailVerified === false) {
        // Registration succeeded but email not verified yet
        setRegistrationPending(true)
      } else {
        onSuccess({
          email: data.email,
          plan: data.plan,
          emailVerified: data.emailVerified,
          maxFileSizeMb: data.maxFileSizeMb,
          maxFilesPerJob: data.maxFilesPerJob,
          hdDownloadAvailable: data.hdDownloadAvailable,
          monthlyImagesRemaining: data.monthlyImagesRemaining,
        })
        onClose()
      }
    } catch (e: unknown) {
      const raw = e instanceof Error ? e.message : ''
      const codeMap: Record<string, string> = {
        EMAIL_ALREADY_REGISTERED: t('auth.errorEmailAlreadyRegistered'),
        INVALID_CREDENTIALS: t('auth.errorInvalidCredentials'),
        INVALID_INPUT: t('auth.errorInvalidInput'),
        USER_NOT_FOUND: t('auth.errorUserNotFound'),
        TOO_MANY_ATTEMPTS: t('auth.validationError'),
      }
      setError(codeMap[raw] ?? raw)
    } finally {
      setLoading(false)
    }
  }

  const handleResend = async () => {
    setResendLoading(true)
    try {
      await fetch('/api/v1/auth/resend-verification', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email, lang: localStorage.getItem('lang') || 'de' }),
      })
      setResendDone(true)
    } catch {
      // ignore
    } finally {
      setResendLoading(false)
    }
  }

  if (registrationPending) {
    return (
      <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm" onClick={onClose}>
        <div className="w-full max-w-sm rounded-2xl border border-gray-700 bg-gray-900 p-6 shadow-2xl text-center" onClick={e => e.stopPropagation()}>
          <div className="flex justify-center mb-4">
            <div className="flex h-14 w-14 items-center justify-center rounded-full bg-indigo-900/40">
              <svg className="h-7 w-7 text-indigo-400" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                <path strokeLinecap="round" strokeLinejoin="round" d="M3 8l7.89 5.26a2 2 0 002.22 0L21 8M5 19h14a2 2 0 002-2V7a2 2 0 00-2-2H5a2 2 0 00-2 2v10a2 2 0 002 2z" />
              </svg>
            </div>
          </div>
          <h2 className="text-lg font-bold text-white mb-2">{t('auth.verificationPending')}</h2>
          <p className="text-sm text-gray-400 mb-6">{t('auth.verificationPendingDesc')}</p>

          {resendDone ? (
            <p className="text-sm text-green-400 mb-4">E-Mail gesendet!</p>
          ) : (
            <button
              onClick={handleResend}
              disabled={resendLoading}
              className="mb-3 w-full rounded-xl border border-indigo-600 px-4 py-2.5 text-sm font-semibold text-indigo-400 hover:bg-indigo-900/30 disabled:opacity-50 transition-colors"
            >
              {resendLoading ? '…' : t('auth.resendVerificationBtn')}
            </button>
          )}

          <button
            onClick={onClose}
            className="w-full rounded-xl border border-gray-600 px-4 py-2.5 text-sm font-medium text-gray-400 hover:bg-gray-800 transition-colors"
          >
            {t('auth.close')}
          </button>
        </div>
      </div>
    )
  }

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm" onClick={onClose}>
      <div className="w-full max-w-sm rounded-2xl border border-gray-700 bg-gray-900 p-6 shadow-2xl" onClick={e => e.stopPropagation()}>
        {/* Tabs */}
        <div className="mb-6 flex rounded-xl border border-gray-700 overflow-hidden text-sm font-semibold">
          {(['login', 'register'] as const).map(t2 => (
            <button key={t2} onClick={() => { setTab(t2); setError('') }}
              className={`flex-1 py-2.5 transition-colors ${tab === t2 ? 'bg-indigo-600 text-white' : 'text-gray-400 hover:text-white'}`}>
              {t2 === 'login' ? t('auth.tabLogin') : t('auth.tabRegister')}
            </button>
          ))}
        </div>

        <div className="space-y-3">
          <input type="email" placeholder={t('auth.emailPlaceholder')} value={email}
            onChange={e => setEmail(e.target.value)} onKeyDown={e => e.key === 'Enter' && handleSubmit()}
            className="w-full rounded-xl border border-gray-600 bg-gray-800 px-4 py-2.5 text-sm text-white placeholder-gray-500 focus:border-indigo-500 focus:outline-none focus:ring-1 focus:ring-indigo-500" />
          <input type="password" placeholder={t('auth.passwordPlaceholder')} value={password}
            onChange={e => setPassword(e.target.value)} onKeyDown={e => e.key === 'Enter' && handleSubmit()}
            className="w-full rounded-xl border border-gray-600 bg-gray-800 px-4 py-2.5 text-sm text-white placeholder-gray-500 focus:border-indigo-500 focus:outline-none focus:ring-1 focus:ring-indigo-500" />
          {tab === 'register' && (
            <p className="text-xs text-gray-500">{t('auth.passwordHint')}</p>
          )}
        </div>

        {error && <p className="mt-3 text-sm text-red-400">{error}</p>}

        <button onClick={handleSubmit} disabled={loading}
          className="mt-4 w-full rounded-xl bg-indigo-600 px-4 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-50 transition-colors">
          {loading ? '…' : tab === 'login' ? t('auth.btnLogin') : t('auth.btnRegister')}
        </button>

        <p className="mt-4 text-center text-xs text-gray-500">
          {tab === 'login' ? t('auth.switchToRegister') : t('auth.switchToLogin')}{' '}
          <button onClick={() => setTab(tab === 'login' ? 'register' : 'login')} className="text-indigo-400 hover:underline">
            {tab === 'login' ? t('auth.tabRegister') : t('auth.tabLogin')}
          </button>
        </p>
        {tab === 'login' && onForgotPassword && (
          <p className="mt-2 text-center text-xs">
            <button onClick={onForgotPassword} className="text-gray-500 hover:text-gray-300 hover:underline transition-colors">
              {t('auth.forgotPassword')}
            </button>
          </p>
        )}
      </div>
    </div>
  )
}
