import { useTranslation } from 'react-i18next'
import { useNavigate } from 'react-router-dom'

type Plan = 'FREE' | 'STARTER' | 'PRO'
const PLAN_RANK: Record<Plan, number> = { FREE: 0, STARTER: 1, PRO: 2 }

interface Props {
  lang: string
  isLoggedIn: boolean
  currentPlan?: Plan
  onLogin: () => void
  onCheckout: (plan: 'STARTER' | 'PRO') => Promise<void>
  checkoutLoading: 'STARTER' | 'PRO' | null
}

export function PricingPage({ lang, isLoggedIn, currentPlan, onLogin, onCheckout, checkoutLoading }: Props) {
  const { t } = useTranslation()
  const navigate = useNavigate()

  const currentRank = currentPlan ? PLAN_RANK[currentPlan] : -1

  const plans: Array<{
    key: Plan
    name: string
    price: string
    features: string[]
    highlight: boolean
    cta: 'STARTER' | 'PRO' | null
  }> = [
    {
      key: 'FREE',
      name: t('api.planFree'),
      price: '0',
      features: t('api.featFree', { returnObjects: true }) as string[],
      highlight: false,
      cta: null,
    },
    {
      key: 'STARTER',
      name: t('api.planStarter'),
      price: '9',
      features: t('api.featStarter', { returnObjects: true }) as string[],
      highlight: false,
      cta: 'STARTER',
    },
    {
      key: 'PRO',
      name: t('api.planPro'),
      price: '29',
      features: t('api.featPro', { returnObjects: true }) as string[],
      highlight: true,
      cta: 'PRO',
    },
  ]

  return (
    <div className="mx-auto max-w-5xl px-4 pt-10 sm:px-6">
      <div className="mb-12 text-center">
        <h1 className="text-4xl font-extrabold text-gray-900 dark:text-white">{t('pricing.title')}</h1>
        <p className="mt-3 text-lg text-gray-500 dark:text-gray-400">{t('pricing.subtitle')}</p>
      </div>

      <div className="grid grid-cols-1 gap-6 sm:grid-cols-3 items-stretch">
        {plans.map((plan) => {
          const isCurrent = currentPlan === plan.key
          const canUpgrade = plan.cta !== null && PLAN_RANK[plan.key] > currentRank

          return (
            <div
              key={plan.key}
              className={`relative flex flex-col rounded-2xl border p-6 transition-opacity ${
                isCurrent
                  ? 'border-gray-300 bg-gray-100 dark:border-gray-600 dark:bg-gray-800/50'
                  : plan.highlight
                  ? 'border-indigo-500 bg-indigo-50 dark:bg-indigo-950/40 shadow-lg'
                  : 'border-gray-200 bg-white dark:border-gray-700 dark:bg-gray-800'
              }`}
            >
              {isCurrent && (
                <span className="absolute -top-3 left-1/2 -translate-x-1/2 rounded-full bg-gray-500 px-4 py-1 text-sm font-bold text-white whitespace-nowrap">
                  {t('plansModal.currentBadge')}
                </span>
              )}
              {!isCurrent && plan.highlight && (
                <span className="absolute -top-3 left-1/2 -translate-x-1/2 rounded-full bg-indigo-600 px-4 py-1 text-sm font-bold text-white whitespace-nowrap">
                  {t('api.popular')}
                </span>
              )}

              <p className={`text-lg font-bold ${isCurrent ? 'text-gray-600 dark:text-gray-400' : 'text-gray-900 dark:text-white'}`}>{plan.name}</p>
              <p className={`mt-2 text-3xl font-extrabold ${isCurrent ? 'text-gray-500 dark:text-gray-400' : 'text-gray-900 dark:text-white'}`}>
                €{plan.price}
                <span className="text-base font-normal text-gray-600 dark:text-gray-400">{t('api.perMonth')}</span>
              </p>
              <ul className="mt-5 grow space-y-2.5">
                {Array.isArray(plan.features) && plan.features.map((f, i) => (
                  <li key={i} className={`flex items-center gap-2 text-sm ${isCurrent ? 'text-gray-600 dark:text-gray-400' : 'text-gray-600 dark:text-gray-300'}`}>
                    <svg className={`h-4 w-4 shrink-0 ${isCurrent ? 'text-gray-500' : 'text-green-700 dark:text-green-500'}`} fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2.5}>
                      <path strokeLinecap="round" strokeLinejoin="round" d="M5 13l4 4L19 7" />
                    </svg>
                    {f}
                  </li>
                ))}
              </ul>

              {/* Button area — same height on every card */}
              <div className="mt-6">
                {isCurrent ? (
                  <div className="h-10 w-full rounded-xl border border-gray-400 dark:border-gray-600 flex items-center justify-center text-sm font-semibold text-gray-600 dark:text-gray-400 cursor-default">
                    {t('plansModal.currentBadge')}
                  </div>
                ) : canUpgrade ? (
                  <button
                    onClick={() => isLoggedIn ? onCheckout(plan.cta!) : onLogin()}
                    disabled={checkoutLoading !== null}
                    className={`h-10 w-full rounded-xl px-4 text-sm font-semibold transition-colors disabled:opacity-60 ${
                      plan.highlight
                        ? 'bg-indigo-600 text-white hover:bg-indigo-700'
                        : 'bg-gray-900 text-white hover:bg-gray-700 dark:bg-gray-700 dark:hover:bg-gray-600'
                    }`}
                  >
                    {checkoutLoading === plan.cta ? '…' : (isLoggedIn ? t('api.btnUpgrade') : t('auth.tabLogin'))}
                  </button>
                ) : (
                  /* FREE card when not logged in — no action needed */
                  <div className="h-10" />
                )}
              </div>
            </div>
          )
        })}
      </div>

      {/* Only show free-tier hint when NOT logged in */}
      {!isLoggedIn && (
        <p className="mt-10 text-center text-sm text-gray-500 dark:text-gray-400">
          {t('pricing.freeTip')}
          {' '}
          <button onClick={() => navigate(`/${lang}`)} className="text-indigo-600 hover:underline dark:text-indigo-400">
            {t('pricing.tryFree')}
          </button>
        </p>
      )}
    </div>
  )
}
