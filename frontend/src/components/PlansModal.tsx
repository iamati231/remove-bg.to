import { useTranslation } from 'react-i18next'

interface Props {
  onClose: () => void
  onLogin: () => void
  onCheckout: (plan: 'STARTER' | 'PRO') => void
  checkoutLoading: 'STARTER' | 'PRO' | null
  isLoggedIn: boolean
}

export function PlansModal({ onClose, onLogin, onCheckout, checkoutLoading, isLoggedIn }: Props) {
  const { t } = useTranslation()

  const plans = [
    {
      key: 'free',
      name: t('api.planFree'),
      price: '0',
      features: t('api.featFree', { returnObjects: true }) as string[],
      highlight: false,
      cta: null,
    },
    {
      key: 'starter' as const,
      name: t('api.planStarter'),
      price: '9',
      features: t('api.featStarter', { returnObjects: true }) as string[],
      highlight: false,
      cta: 'STARTER' as const,
    },
    {
      key: 'pro' as const,
      name: t('api.planPro'),
      price: '29',
      features: t('api.featPro', { returnObjects: true }) as string[],
      highlight: true,
      cta: 'PRO' as const,
    },
  ]

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm"
      onClick={onClose}
    >
      <div
        className="w-full max-w-2xl rounded-2xl border border-gray-700 bg-gray-900 p-6 shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="mb-5 flex items-start justify-between">
          <div>
            <h2 className="text-xl font-bold text-white">{t('plansModal.title')}</h2>
            <p className="mt-1 text-sm text-gray-400">{t('plansModal.subtitle')}</p>
          </div>
          <button
            onClick={onClose}
            className="ml-4 shrink-0 text-gray-500 hover:text-white transition-colors"
          >
            <svg className="h-5 w-5" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
              <path strokeLinecap="round" strokeLinejoin="round" d="M6 18L18 6M6 6l12 12" />
            </svg>
          </button>
        </div>

        <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
          {plans.map((plan) => (
            <div
              key={plan.key}
              className={`relative rounded-xl border p-4 ${
                plan.highlight
                  ? 'border-indigo-500 bg-indigo-950/60'
                  : 'border-gray-700 bg-gray-800/60'
              }`}
            >
              {plan.highlight && (
                <span className="absolute -top-2.5 left-1/2 -translate-x-1/2 rounded-full bg-indigo-600 px-3 py-0.5 text-xs font-bold text-white">
                  {t('api.popular')}
                </span>
              )}
              <p className="font-bold text-white">{plan.name}</p>
              <p className="mt-1 text-2xl font-extrabold text-white">
                €{plan.price}
                <span className="text-sm font-normal text-gray-400">{t('api.perMonth')}</span>
              </p>
              <ul className="mt-3 space-y-1.5">
                {Array.isArray(plan.features) && plan.features.map((f, i) => (
                  <li key={i} className="flex items-center gap-2 text-xs text-gray-300">
                    <svg className="h-3.5 w-3.5 shrink-0 text-green-400" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2.5}>
                      <path strokeLinecap="round" strokeLinejoin="round" d="M5 13l4 4L19 7" />
                    </svg>
                    {f}
                  </li>
                ))}
              </ul>

              {plan.cta && (
                <button
                  onClick={() => isLoggedIn ? onCheckout(plan.cta!) : onLogin()}
                  disabled={checkoutLoading !== null}
                  className={`mt-4 w-full rounded-xl px-3 py-2 text-sm font-semibold transition-colors disabled:opacity-60 ${
                    plan.highlight
                      ? 'bg-indigo-600 text-white hover:bg-indigo-700'
                      : 'bg-gray-700 text-white hover:bg-gray-600'
                  }`}
                >
                  {checkoutLoading === plan.cta ? '…' : (isLoggedIn ? t('api.btnUpgrade') : t('auth.tabLogin'))}
                </button>
              )}
            </div>
          ))}
        </div>

        {!isLoggedIn && (
          <p className="mt-4 text-center text-sm text-gray-400">
            {t('plansModal.loginHint')}{' '}
            <button onClick={onLogin} className="text-indigo-400 hover:underline">
              {t('auth.tabLogin')}
            </button>
          </p>
        )}
      </div>
    </div>
  )
}
