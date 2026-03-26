import { useTranslation } from 'react-i18next'
import { useNavigate } from 'react-router-dom'

interface Props {
  lang: string
  isLoggedIn: boolean
  onLogin: () => void
  onCheckout: (plan: 'STARTER' | 'PRO') => Promise<void>
  checkoutLoading: 'STARTER' | 'PRO' | null
}

export function PricingPage({ lang, isLoggedIn, onLogin, onCheckout, checkoutLoading }: Props) {
  const { t } = useTranslation()
  const navigate = useNavigate()

  const plans = [
    {
      key: 'free',
      name: t('api.planFree'),
      price: '0',
      features: t('api.featFree', { returnObjects: true }) as string[],
      highlight: false,
      cta: null as 'STARTER' | 'PRO' | null,
    },
    {
      key: 'starter',
      name: t('api.planStarter'),
      price: '9',
      features: t('api.featStarter', { returnObjects: true }) as string[],
      highlight: false,
      cta: 'STARTER' as const,
    },
    {
      key: 'pro',
      name: t('api.planPro'),
      price: '29',
      features: t('api.featPro', { returnObjects: true }) as string[],
      highlight: true,
      cta: 'PRO' as const,
    },
  ]

  return (
    <div className="mx-auto max-w-5xl px-4 py-16 sm:px-6">
      <div className="mb-12 text-center">
        <h1 className="text-4xl font-extrabold text-gray-900 dark:text-white">{t('pricing.title')}</h1>
        <p className="mt-3 text-lg text-gray-500 dark:text-gray-400">{t('pricing.subtitle')}</p>
      </div>

      <div className="grid grid-cols-1 gap-6 sm:grid-cols-3">
        {plans.map((plan) => (
          <div
            key={plan.key}
            className={`relative rounded-2xl border p-6 ${
              plan.highlight
                ? 'border-indigo-500 bg-indigo-50 dark:bg-indigo-950/40 shadow-lg'
                : 'border-gray-200 bg-white dark:border-gray-700 dark:bg-gray-800'
            }`}
          >
            {plan.highlight && (
              <span className="absolute -top-3 left-1/2 -translate-x-1/2 rounded-full bg-indigo-600 px-4 py-1 text-sm font-bold text-white">
                {t('api.popular')}
              </span>
            )}
            <p className="text-lg font-bold text-gray-900 dark:text-white">{plan.name}</p>
            <p className="mt-2 text-3xl font-extrabold text-gray-900 dark:text-white">
              €{plan.price}
              <span className="text-base font-normal text-gray-500 dark:text-gray-400">{t('api.perMonth')}</span>
            </p>
            <ul className="mt-5 space-y-2.5">
              {Array.isArray(plan.features) && plan.features.map((f, i) => (
                <li key={i} className="flex items-center gap-2 text-sm text-gray-600 dark:text-gray-300">
                  <svg className="h-4 w-4 shrink-0 text-green-500" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2.5}>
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
                className={`mt-6 w-full rounded-xl px-4 py-2.5 text-sm font-semibold transition-colors disabled:opacity-60 ${
                  plan.highlight
                    ? 'bg-indigo-600 text-white hover:bg-indigo-700'
                    : 'bg-gray-900 text-white hover:bg-gray-700 dark:bg-gray-700 dark:hover:bg-gray-600'
                }`}
              >
                {checkoutLoading === plan.cta ? '…' : (isLoggedIn ? t('api.btnUpgrade') : t('auth.tabLogin'))}
              </button>
            )}
          </div>
        ))}
      </div>

      <p className="mt-10 text-center text-sm text-gray-400">
        {t('pricing.freeTip')}
        {' '}
        <button onClick={() => navigate(`/${lang}`)} className="text-indigo-600 hover:underline dark:text-indigo-400">
          {t('pricing.tryFree')}
        </button>
      </p>
    </div>
  )
}
