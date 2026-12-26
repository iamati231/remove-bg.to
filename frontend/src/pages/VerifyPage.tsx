import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'

interface Props {
  token: string
  lang: string
}

export function VerifyPage({ token, lang }: Props) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const [state, setState] = useState<'loading' | 'success' | 'error'>('loading')

  useEffect(() => {
    fetch(`/api/v1/auth/verify/${token}`)
      .then((r) => (r.ok ? setState('success') : setState('error')))
      .catch(() => setState('error'))
  }, [token])

  return (
    <div className="flex min-h-[60vh] items-center justify-center p-8 text-center">
      {state === 'loading' && (
        <div className="flex flex-col items-center gap-4">
          <svg className="h-10 w-10 animate-spin text-indigo-600 dark:text-indigo-400" viewBox="0 0 24 24" fill="none">
            <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
            <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8v8H4z" />
          </svg>
          <p className="text-gray-500 dark:text-gray-400">{t('verify.loading')}</p>
        </div>
      )}
      {state === 'success' && (
        <div className="flex flex-col items-center gap-4">
          <div className="flex h-16 w-16 items-center justify-center rounded-full bg-green-100 dark:bg-green-900/40">
            <svg className="h-8 w-8 text-green-600" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
              <path strokeLinecap="round" strokeLinejoin="round" d="M5 13l4 4L19 7" />
            </svg>
          </div>
          <h2 className="text-2xl font-bold text-gray-900 dark:text-white">{t('verify.success')}</h2>
          <p className="text-gray-500 dark:text-gray-400">{t('verify.successDesc')}</p>
          <button
            onClick={() => navigate(`/${lang}`)}
            className="mt-2 rounded-xl bg-indigo-600 px-6 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700"
          >
            {t('verify.goHome')}
          </button>
        </div>
      )}
      {state === 'error' && (
        <div className="flex flex-col items-center gap-4">
          <div className="flex h-16 w-16 items-center justify-center rounded-full bg-red-100 dark:bg-red-900/40">
            <svg className="h-8 w-8 text-red-600" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
              <path strokeLinecap="round" strokeLinejoin="round" d="M6 18L18 6M6 6l12 12" />
            </svg>
          </div>
          <h2 className="text-2xl font-bold text-gray-900 dark:text-white">{t('verify.error')}</h2>
          <p className="text-gray-500 dark:text-gray-400">{t('verify.errorDesc')}</p>
          <button
            onClick={() => navigate(`/${lang}`)}
            className="mt-2 rounded-xl border border-gray-300 px-6 py-2.5 text-sm font-medium text-gray-600 hover:bg-gray-50 dark:border-gray-600 dark:text-gray-400 dark:hover:bg-gray-700 dark:hover:text-gray-200"
          >
            {t('verify.goHome')}
          </button>
        </div>
      )}
    </div>
  )
}
