import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { trackEvent } from '../hooks/useAnalytics'
import type { AuthUser } from '../hooks/useAuth'
import { accountErrorKey, passwordLength, PASSWORD_MIN_LENGTH } from '../utils/password'

interface Props {
  onClose: () => void
  onSuccess: (user: AuthUser) => void
  initialTab?: 'login' | 'register'
  onForgotPassword?: () => void
}

function EyeIcon({ visible }: { visible: boolean }) {
  return visible ? (
    <svg className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
      <path strokeLinecap="round" strokeLinejoin="round" d="M13.875 18.825A10.05 10.05 0 0112 19c-4.478 0-8.268-2.943-9.543-7a9.97 9.97 0 011.563-3.029m5.858.908a3 3 0 114.243 4.243M9.878 9.878l4.242 4.242M9.88 9.88l-3.29-3.29m7.532 7.532l3.29 3.29M3 3l3.59 3.59m0 0A9.953 9.953 0 0112 5c4.478 0 8.268 2.943 9.543 7a10.025 10.025 0 01-4.132 5.411m0 0L21 21" />
    </svg>
  ) : (
    <svg className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
      <path strokeLinecap="round" strokeLinejoin="round" d="M15 12a3 3 0 11-6 0 3 3 0 016 0z" />
      <path strokeLinecap="round" strokeLinejoin="round" d="M2.458 12C3.732 7.943 7.523 5 12 5c4.478 0 8.268 2.943 9.542 7-1.274 4.057-5.064 7-9.542 7-4.477 0-8.268-2.943-9.542-7z" />
    </svg>
  )
}

export function AuthModal({ onClose, onSuccess, initialTab = 'login', onForgotPassword }: Props) {
  const { t } = useTranslation()
  const [tab, setTab] = useState<'login' | 'register'>(initialTab)
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [showPassword, setShowPassword] = useState(false)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [registrationPending, setRegistrationPending] = useState(false)
  const [resendLoading, setResendLoading] = useState(false)
  const [resendDone, setResendDone] = useState(false)

  const handleSubmit = async () => {
    setError('')
    if (!email.includes('@') || password.length < 1) {
      setError(t('auth.validationError'))
      return
    }
    // Only when a password is set: older, shorter ones must still sign in.
    if (tab === 'register' && passwordLength(password) < PASSWORD_MIN_LENGTH) {
      setError(t('auth.errorPasswordTooShort'))
      return
    }
    setLoading(true)
    try {
      const endpoint = tab === 'login' ? '/api/v1/auth/login' : '/api/v1/auth/register'
      const res = await fetch(endpoint, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        credentials: 'include',
        body: JSON.stringify({ email, password, lang: localStorage.getItem('lang') || 'de' }),
      })
      const data = await res.json()
      if (!res.ok) throw new Error(data.error || 'ERROR')

      if (data.emailVerified === false) {
        setRegistrationPending(true)
        trackEvent('sign_up')
      } else {
        trackEvent(tab === 'register' ? 'sign_up' : 'login')
        onSuccess({
          email: data.email,
          plan: data.plan,
          emailVerified: data.emailVerified,
          maxFileSizeMb: data.maxFileSizeMb,
          maxFilesPerJob: data.maxFilesPerJob,
          hdDownloadAvailable: data.hdDownloadAvailable,
          monthlyImagesRemaining: data.monthlyImagesRemaining,
          firstName: data.firstName,
          lastName: data.lastName,
        })
        onClose()
      }
    } catch (e: unknown) {
      const raw = e instanceof Error ? e.message : ''
      const codeMap: Record<string, string> = {
        EMAIL_ALREADY_REGISTERED: t('auth.errorEmailAlreadyRegistered'),
        INVALID_CREDENTIALS: t('auth.errorInvalidCredentials'),
        ACCOUNT_LOCKED: t('auth.errorAccountLocked'),
        INVALID_INPUT: t('auth.errorInvalidInput'),
        USER_NOT_FOUND: t('auth.errorUserNotFound'),
      }
      const shared = accountErrorKey(raw)
      setError(shared ? t(shared) : codeMap[raw] ?? t('auth.errorInvalidInput'))
    } finally {
      setLoading(false)
    }
  }

  const handleResend = async () => {
    setError('')
    setResendLoading(true)
    try {
      const res = await fetch('/api/v1/auth/resend-verification', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email, lang: localStorage.getItem('lang') || 'de' }),
      })
      if (res.status === 429) setError(t('auth.errorTooManyAttempts'))
      else setResendDone(true)
    } catch {
      // ignore
    } finally {
      setResendLoading(false)
    }
  }

  if (registrationPending) {
    return (
      <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm" onClick={onClose}>
        <div className="w-full max-w-sm rounded-2xl border border-gray-200 bg-white dark:border-gray-700 dark:bg-gray-900 p-6 shadow-2xl text-center" onClick={e => e.stopPropagation()}>
          <div className="flex justify-center mb-4">
            <div className="flex h-14 w-14 items-center justify-center rounded-full bg-indigo-100 dark:bg-indigo-900/40">
              <svg className="h-7 w-7 text-indigo-600 dark:text-indigo-400" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                <path strokeLinecap="round" strokeLinejoin="round" d="M3 8l7.89 5.26a2 2 0 002.22 0L21 8M5 19h14a2 2 0 002-2V7a2 2 0 00-2-2H5a2 2 0 00-2 2v10a2 2 0 002 2z" />
              </svg>
            </div>
          </div>
          <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">{t('auth.verificationPending')}</h2>
          <p className="text-sm text-gray-600 dark:text-gray-400 mb-6">{t('auth.verificationPendingDesc')}</p>

          {resendDone ? (
            <p className="text-sm text-green-700 dark:text-green-400 mb-4">{t('auth.resendVerificationDone')}</p>
          ) : (
            <button
              onClick={handleResend}
              disabled={resendLoading}
              className="mb-3 w-full rounded-xl border border-indigo-600 px-4 py-2.5 text-sm font-semibold text-indigo-600 hover:bg-indigo-50 dark:text-indigo-400 dark:hover:bg-indigo-900/30 disabled:opacity-50 transition-colors"
            >
              {resendLoading ? '…' : t('auth.resendVerificationBtn')}
            </button>
          )}
          {error && <p className="mb-3 text-sm text-red-600 dark:text-red-400">{error}</p>}

          <button
            onClick={onClose}
            className="w-full rounded-xl border border-gray-300 dark:border-gray-600 px-4 py-2.5 text-sm font-medium text-gray-600 hover:bg-gray-100 dark:text-gray-400 dark:hover:bg-gray-800 transition-colors"
          >
            {t('auth.close')}
          </button>
        </div>
      </div>
    )
  }

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm" onClick={onClose}>
      <div className="w-full max-w-sm rounded-2xl border border-gray-200 bg-white dark:border-gray-700 dark:bg-gray-900 p-6 shadow-2xl" onClick={e => e.stopPropagation()}>
        {/* Tabs */}
        <div className="mb-6 flex rounded-xl border border-gray-200 dark:border-gray-700 overflow-hidden text-sm font-semibold">
          {(['login', 'register'] as const).map(t2 => (
            <button key={t2} onClick={() => { setTab(t2); setError('') }}
              className={`flex-1 py-2.5 transition-colors ${tab === t2 ? 'bg-indigo-600 text-white' : 'text-gray-600 hover:text-gray-900 dark:text-gray-400 dark:hover:text-white'}`}>
              {t2 === 'login' ? t('auth.tabLogin') : t('auth.tabRegister')}
            </button>
          ))}
        </div>

        <div className="space-y-3">
          <input
            type="email"
            autoComplete="username"
            placeholder={t('auth.emailPlaceholder')}
            value={email}
            onChange={e => setEmail(e.target.value)}
            onKeyDown={e => e.key === 'Enter' && handleSubmit()}
            className="w-full rounded-xl border border-gray-300 bg-white dark:border-gray-600 dark:bg-gray-800 px-4 py-2.5 text-sm text-gray-900 dark:text-white [@media(pointer:coarse)]:text-base placeholder-gray-500 dark:placeholder-gray-400 focus:border-indigo-500 dark:focus:border-indigo-500 focus:outline-none focus:ring-1 focus:ring-indigo-500"
          />
          <div className="relative">
            <input
              type={showPassword ? 'text' : 'password'}
              autoComplete={tab === 'login' ? 'current-password' : 'new-password'}
              placeholder={t('auth.passwordPlaceholder')}
              value={password}
              onChange={e => setPassword(e.target.value)}
              onKeyDown={e => e.key === 'Enter' && handleSubmit()}
              className="w-full rounded-xl border border-gray-300 bg-white dark:border-gray-600 dark:bg-gray-800 px-4 py-2.5 pr-10 text-sm text-gray-900 dark:text-white [@media(pointer:coarse)]:text-base placeholder-gray-500 dark:placeholder-gray-400 focus:border-indigo-500 dark:focus:border-indigo-500 focus:outline-none focus:ring-1 focus:ring-indigo-500"
            />
            <button
              type="button"
              onClick={() => setShowPassword(v => !v)}
              className="absolute right-3 top-1/2 -translate-y-1/2 text-gray-500 hover:text-gray-700 dark:text-gray-400 dark:hover:text-gray-200 transition-colors"
              tabIndex={-1}
            >
              <EyeIcon visible={showPassword} />
            </button>
          </div>
          {tab === 'register' && (
            <p className="text-xs text-gray-500 dark:text-gray-400">{t('auth.passwordHint')}</p>
          )}
        </div>

        {error && <p className="mt-3 text-sm text-red-600 dark:text-red-400">{error}</p>}

        <button onClick={handleSubmit} disabled={loading}
          className="mt-4 w-full rounded-xl bg-indigo-600 px-4 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-50 transition-colors">
          {loading ? '…' : tab === 'login' ? t('auth.btnLogin') : t('auth.btnRegister')}
        </button>

        <p className="mt-4 text-center text-xs text-gray-500 dark:text-gray-400">
          {tab === 'login' ? t('auth.switchToRegister') : t('auth.switchToLogin')}{' '}
          <button onClick={() => setTab(tab === 'login' ? 'register' : 'login')} className="text-indigo-600 dark:text-indigo-400 hover:underline">
            {tab === 'login' ? t('auth.tabRegister') : t('auth.tabLogin')}
          </button>
        </p>
        {tab === 'login' && onForgotPassword && (
          <p className="mt-2 text-center text-xs">
            <button onClick={onForgotPassword} className="text-gray-500 hover:text-gray-700 dark:text-gray-400 dark:hover:text-gray-300 hover:underline transition-colors">
              {t('auth.forgotPassword')}
            </button>
          </p>
        )}
      </div>
    </div>
  )
}
