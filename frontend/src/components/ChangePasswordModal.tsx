import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { accountErrorKey, passwordLength, PASSWORD_MIN_LENGTH } from '../utils/password'

interface Props {
  onClose: () => void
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

function PasswordField({
  label, value, onChange, autoComplete, required, minLength,
}: {
  label: string; value: string; onChange: (v: string) => void
  autoComplete: string; required?: boolean; minLength?: number
}) {
  const [show, setShow] = useState(false)
  return (
    <div>
      <label className="mb-1 block text-xs font-medium text-gray-600 dark:text-gray-400">{label}</label>
      <div className="relative">
        <input
          type={show ? 'text' : 'password'}
          autoComplete={autoComplete}
          value={value}
          onChange={e => onChange(e.target.value)}
          required={required}
          minLength={minLength}
          className="w-full rounded-lg border border-gray-300 bg-white px-3 py-2 pr-9 text-sm text-gray-900 placeholder-gray-400 focus:border-indigo-500 focus:outline-none dark:border-gray-600 dark:bg-gray-800 dark:text-white"
        />
        <button
          type="button"
          tabIndex={-1}
          onClick={() => setShow(v => !v)}
          className="absolute right-2.5 top-1/2 -translate-y-1/2 text-gray-500 hover:text-gray-600 dark:text-gray-400 dark:hover:text-gray-200 transition-colors"
        >
          <EyeIcon visible={show} />
        </button>
      </div>
    </div>
  )
}

export function ChangePasswordModal({ onClose }: Props) {
  const { t } = useTranslation()
  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [success, setSuccess] = useState(false)

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault()
    setError(null)

    if (passwordLength(newPassword) < PASSWORD_MIN_LENGTH) {
      setError(t('auth.errorPasswordTooShort'))
      return
    }
    if (newPassword === currentPassword) {
      setError(t('auth.errorPasswordUnchanged'))
      return
    }
    if (newPassword !== confirmPassword) {
      setError(t('auth.changePasswordMismatch'))
      return
    }

    setLoading(true)
    try {
      const res = await fetch('/api/v1/auth/change-password', {
        method: 'POST',
        credentials: 'include',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ currentPassword, newPassword }),
      })
      const data = await res.json()
      if (!res.ok) {
        const code = data?.error ?? 'ERROR'
        if (code === 'WRONG_PASSWORD') setError(t('auth.changePasswordWrong'))
        else setError(t(accountErrorKey(code) ?? 'auth.changePasswordError'))
      } else {
        setSuccess(true)
        setTimeout(onClose, 1800)
      }
    } catch {
      setError(t('auth.changePasswordError'))
    } finally {
      setLoading(false)
    }
  }

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm"
      onClick={onClose}
    >
      <div
        className="w-full max-w-sm rounded-2xl border border-gray-200 bg-white dark:border-gray-700 dark:bg-gray-900 p-6 shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="mb-5 flex items-center justify-between">
          <h2 className="text-base font-bold text-gray-900 dark:text-white">{t('auth.changePasswordTitle')}</h2>
          <button onClick={onClose} className="text-gray-500 hover:text-gray-600 dark:text-gray-400 dark:hover:text-gray-200">
            <svg className="h-5 w-5" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
              <path strokeLinecap="round" strokeLinejoin="round" d="M6 18L18 6M6 6l12 12" />
            </svg>
          </button>
        </div>

        {success ? (
          <div className="flex flex-col items-center gap-3 py-4">
            <svg className="h-10 w-10 text-green-600 dark:text-green-500" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
              <path strokeLinecap="round" strokeLinejoin="round" d="M5 13l4 4L19 7" />
            </svg>
            <p className="text-sm font-medium text-gray-700 dark:text-gray-200">{t('auth.changePasswordSuccess')}</p>
          </div>
        ) : (
          <form onSubmit={handleSubmit} className="space-y-4">
            <PasswordField
              label={t('auth.changePasswordCurrent')}
              value={currentPassword}
              onChange={setCurrentPassword}
              autoComplete="current-password"
              required
            />
            <div>
              <PasswordField
                label={t('auth.changePasswordNew')}
                value={newPassword}
                onChange={setNewPassword}
                autoComplete="new-password"
                required
                minLength={PASSWORD_MIN_LENGTH}
              />
              <p className="mt-1 text-xs text-gray-500 dark:text-gray-400">{t('auth.passwordHint')}</p>
            </div>
            <PasswordField
              label={t('auth.changePasswordConfirm')}
              value={confirmPassword}
              onChange={setConfirmPassword}
              autoComplete="new-password"
              required
            />

            {error && (
              <p className="rounded-lg bg-red-50 px-3 py-2 text-xs text-red-700 dark:bg-red-900/30 dark:text-red-400">
                {error}
              </p>
            )}

            <button
              type="submit"
              disabled={loading}
              className="w-full rounded-xl bg-indigo-600 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-60 transition-colors"
            >
              {loading ? '…' : t('auth.changePasswordBtn')}
            </button>
          </form>
        )}
      </div>
    </div>
  )
}
