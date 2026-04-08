import { useState, useEffect } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { getConsentStatus, setConsentStatus, grantAnalyticsConsent, denyAnalyticsConsent } from '../hooks/useAnalytics'

export function CookieBanner() {
  const [visible, setVisible] = useState(false)
  const navigate = useNavigate()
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
    <div className="fixed bottom-0 left-0 right-0 z-[100] p-4 sm:p-6">
      <div className="mx-auto max-w-4xl rounded-2xl border border-gray-200 bg-white shadow-2xl dark:border-gray-700 dark:bg-gray-900">
        <div className="flex flex-col gap-4 p-5 sm:flex-row sm:items-center sm:gap-6">
          {/* Icon */}
          <div className="shrink-0 hidden sm:flex h-10 w-10 items-center justify-center rounded-xl bg-indigo-100 dark:bg-indigo-900/40">
            <svg className="h-5 w-5 text-indigo-600 dark:text-indigo-400" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
              <path strokeLinecap="round" strokeLinejoin="round" d="M12 8c-1.657 0-3 .895-3 2s1.343 2 3 2 3 .895 3 2-1.343 2-3 2m0-8c1.11 0 2.08.402 2.599 1M12 8V7m0 1v8m0 0v1m0-1c-1.11 0-2.08-.402-2.599-1M21 12a9 9 0 11-18 0 9 9 0 0118 0z" />
            </svg>
          </div>

          {/* Text */}
          <div className="flex-1 min-w-0">
            <p className="text-sm font-semibold text-gray-900 dark:text-white">
              🍪 Wir verwenden Cookies
            </p>
            <p className="mt-0.5 text-xs text-gray-500 dark:text-gray-400 leading-relaxed">
              Mit deiner Zustimmung nutzen wir Google Analytics, um zu verstehen wie Besucher unsere Website verwenden.
              Bei Ablehnung werden keinerlei Daten erhoben. Mehr Infos in unserer{' '}
              <button
                onClick={() => navigate(`/${lang}/datenschutz`)}
                className="text-indigo-600 hover:underline dark:text-indigo-400"
              >
                Datenschutzerklärung
              </button>
              .
            </p>
          </div>

          {/* Buttons */}
          <div className="flex shrink-0 gap-2">
            <button
              onClick={reject}
              className="rounded-lg border border-gray-300 px-4 py-2 text-xs font-semibold text-gray-600 hover:bg-gray-50 dark:border-gray-600 dark:text-gray-400 dark:hover:bg-gray-800 transition-colors"
            >
              Ablehnen
            </button>
            <button
              onClick={accept}
              className="rounded-lg bg-indigo-600 px-4 py-2 text-xs font-semibold text-white hover:bg-indigo-700 transition-colors"
            >
              Akzeptieren
            </button>
          </div>
        </div>
      </div>
    </div>
  )
}
