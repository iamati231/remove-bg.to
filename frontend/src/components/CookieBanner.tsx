import { useState, useEffect } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { getConsentStatus, setConsentStatus, grantAnalyticsConsent, denyAnalyticsConsent } from '../hooks/useAnalytics'

// Accepting and declining must look the same.
const BUTTON_CLASS = 'rounded-lg border border-gray-300 px-4 py-2 text-xs font-semibold text-gray-600 hover:bg-gray-50 dark:border-gray-600 dark:text-gray-400 dark:hover:bg-gray-800 transition-colors'

export function CookieBanner({ aboveMobileBar = false }: { aboveMobileBar?: boolean }) {
  const [visible, setVisible] = useState(false)
  const navigate = useNavigate()
  const { t } = useTranslation()
  const { lang = 'de' } = useParams<{ lang: string }>()

  useEffect(() => {
    if (getConsentStatus() === null) {
      setVisible(true)
    }
  }, [])

  const accept = () => {
    setConsentStatus('accepted')
    grantAnalyticsConsent()
    setVisible(false)
  }

  const reject = () => {
    setConsentStatus('rejected')
    denyAnalyticsConsent()
    setVisible(false)
  }

  if (!visible) return null

  return (
    // On phones the banner sits on top of the action bar from App.tsx (3.5rem plus its bottom padding).
    <div className={`fixed left-0 right-0 z-[100] p-4 sm:bottom-0 sm:p-6 ${aboveMobileBar ? 'bottom-[calc(3.5rem+max(0.75rem,env(safe-area-inset-bottom)))]' : 'bottom-0'}`}>
      <div className="mx-auto max-w-4xl rounded-2xl border border-gray-200 bg-white shadow-2xl dark:border-gray-700 dark:bg-gray-900">
        <div className="flex flex-col gap-4 p-5 sm:flex-row sm:items-center sm:gap-6">
          {/* Text */}
          <div className="flex-1 min-w-0">
            <p className="text-sm font-semibold text-gray-900 dark:text-white">
              {t('cookie.title')}
            </p>
            <p className="mt-0.5 text-xs text-gray-500 dark:text-gray-400 leading-relaxed">
              {t('cookie.text')}{' '}
              <button
                onClick={() => navigate(`/${lang}/datenschutz`)}
                className="text-indigo-600 hover:underline dark:text-indigo-400"
              >
                {t('cookie.privacy')}
              </button>
              .
            </p>
          </div>

          {/* Buttons */}
          <div className="flex shrink-0 gap-2">
            <button onClick={reject} className={BUTTON_CLASS}>
              {t('cookie.reject')}
            </button>
            <button onClick={accept} className={BUTTON_CLASS}>
              {t('cookie.accept')}
            </button>
          </div>
        </div>
      </div>
    </div>
  )
}
