import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { upgradeSubscription } from '../api'

interface Props {
  onClose: () => void
  /** Reloads the account after the plan changed, or may have changed. */
  onUpgraded: () => Promise<void>
  /** A cancellation is scheduled; the upgrade withdraws it. */
  cancelled: boolean
}

/**
 * Asks before a running subscription is moved to Pro, because the difference is charged at once
 * without a Stripe page in between.
 */
export function UpgradeModal({ onClose, onUpgraded, cancelled }: Props) {
  const { t } = useTranslation()
  const [loading, setLoading] = useState(false)
  const [redirecting, setRedirecting] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [done, setDone] = useState(false)

  // Closing would not stop a charge that is under way, so the dialog stays until there is an answer.
  const close = () => { if (!loading) onClose() }

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape' && !loading) onClose() }
    document.addEventListener('keydown', onKey)
    return () => document.removeEventListener('keydown', onKey)
  }, [loading, onClose])

  // Back from Stripe's payment page the browser may restore this dialog as it was left.
  useEffect(() => {
    const onShow = (e: PageTransitionEvent) => { if (e.persisted) { void onUpgraded(); onClose() } }
    window.addEventListener('pageshow', onShow)
    return () => window.removeEventListener('pageshow', onShow)
  }, [onClose, onUpgraded])

  const confirm = async () => {
    setLoading(true)
    setError(null)
    try {
      const { paymentUrl } = await upgradeSubscription('PRO')
      if (paymentUrl) {
        // The card was declined or needs a confirmation. The button stays off: a second request
        // would void the invoice that is being opened.
        setRedirecting(true)
        window.location.href = paymentUrl
        return
      }
      await onUpgraded()
      setDone(true)
    } catch (e) {
      const code = e instanceof Error ? e.message : ''
      // Whatever went wrong: show what the account says now.
      await onUpgraded()
      if (code === 'ALREADY_SUBSCRIBED') setDone(true) // an earlier attempt did go through
      else setError(code === 'PAYMENT_OPEN' ? 'auth.switchProUnpaid' : 'auth.switchProFailed')
    }
    setLoading(false)
  }

  return (
    /* z-[120]: above the header and the cookie banner, as in PlansModal */
    <div className="fixed inset-0 z-[120] flex items-center justify-center bg-black/60 p-4 backdrop-blur-sm" onClick={close}>
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="switch-pro-title"
        aria-describedby="switch-pro-text"
        className="max-h-full w-full max-w-sm overflow-y-auto overscroll-contain rounded-2xl border border-gray-200 bg-white p-6 shadow-2xl dark:border-gray-700 dark:bg-gray-900"
        onClick={(e) => e.stopPropagation()}
      >
        <h2 id="switch-pro-title" className="text-base font-bold text-gray-900 dark:text-white">{t('auth.switchProTitle')}</h2>
        {done ? (
          <>
            <div id="switch-pro-text" role="status" className="mt-3 space-y-2 text-sm text-gray-700 dark:text-gray-300">
              <p>{t('auth.switchProDone')}</p>
              {/* Withdrawing the cancellation is a second request to Stripe, and that one can fail alone. */}
              {cancelled && <p>{t('auth.switchProStillCancelled')}</p>}
            </div>
            <button onClick={onClose} autoFocus className="mt-5 w-full rounded-xl bg-indigo-600 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700">
              {t('auth.switchProClose')}
            </button>
          </>
        ) : (
          <>
            <p id="switch-pro-text" className="mt-3 text-sm text-gray-700 dark:text-gray-300">{t('auth.switchProText')}</p>
            {cancelled && <p className="mt-2 text-sm text-gray-700 dark:text-gray-300">{t('auth.switchProKeeps')}</p>}
            {redirecting && <p role="status" className="mt-3 text-sm text-gray-700 dark:text-gray-300">{t('auth.switchProRedirect')}</p>}
            {error && <p role="alert" className="mt-3 text-sm text-red-600 dark:text-red-400">{t(error)}</p>}
            <div className="mt-5 flex flex-col-reverse gap-2 sm:flex-row">
              <button onClick={close} disabled={loading} autoFocus className="flex-1 rounded-xl border border-gray-300 py-2.5 text-sm font-medium text-gray-700 hover:bg-gray-50 disabled:opacity-60 dark:border-gray-600 dark:text-gray-300 dark:hover:bg-gray-800">
                {t('auth.switchProBack')}
              </button>
              <button onClick={confirm} disabled={loading} className="flex-1 rounded-xl bg-indigo-600 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-60">
                {loading ? '…' : t('auth.switchProConfirm')}
              </button>
            </div>
          </>
        )}
      </div>
    </div>
  )
}
