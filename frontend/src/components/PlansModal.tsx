import { useTranslation } from 'react-i18next'

type Plan = 'FREE' | 'STARTER' | 'PRO'

interface Props {
  onClose: () => void
  onLogin: () => void
  onCheckout: (plan: 'STARTER' | 'PRO') => void
  checkoutLoading: 'STARTER' | 'PRO' | null
  isLoggedIn: boolean
  currentPlan?: Plan
}

const PLAN_RANK: Record<Plan, number> = { FREE: 0, STARTER: 1, PRO: 2 }

export function PlansModal({ onClose, onLogin, onCheckout, checkoutLoading, isLoggedIn, currentPlan }: Props) {
  const { t } = useTranslation()

  const currentRank = currentPlan ? PLAN_RANK[currentPlan] : -1
  const nextRank = currentRank + 1

  const allPlans = [
    {
      key: 'FREE' as Plan,
      name: t('api.planFree'),
      price: '0',
      features: t('api.featFree', { returnObjects: true }) as string[],
      cta: null as null | 'STARTER' | 'PRO',
    },
    {
      key: 'STARTER' as Plan,
      name: t('api.planStarter'),
      price: '9',
      features: t('api.featStarter', { returnObjects: true }) as string[],
      cta: 'STARTER' as const,
    },
    {
      key: 'PRO' as Plan,
      name: t('api.planPro'),
      price: '29',
      features: t('api.featPro', { returnObjects: true }) as string[],
      cta: 'PRO' as const,
    },
  ]

  // Show current plan (grayed) + all plans above. If not logged in, show all.
  const visiblePlans = currentPlan
    ? allPlans.filter((p) => PLAN_RANK[p.key] >= currentRank)
    : allPlans

  const title =
    currentPlan === 'FREE'
      ? t('plansModal.titleFree')
      : currentPlan === 'STARTER'
      ? t('plansModal.titleStarter')
      : t('plansModal.title')

  const subtitle =
    currentPlan === 'FREE'
      ? t('plansModal.subtitleFree')
      : currentPlan === 'STARTER'
      ? t('plansModal.subtitleStarter')
      : t('plansModal.subtitle')

  const gridCols = visiblePlans.length === 2 ? 'sm:grid-cols-2' : 'sm:grid-cols-3'

  return (
    /* z-[120]: above the header (up to z-110 with an open menu) and the cookie banner (z-100) */
    <div
      className="fixed inset-0 z-[120] flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm"
      onClick={onClose}
    >
      {/* max-h-full, not dvh: browsers without dvh drop the cap and the dialog cannot scroll */}
      <div
        className="max-h-full w-full max-w-2xl overflow-y-auto overscroll-contain rounded-2xl border border-gray-200 bg-white dark:border-gray-700 dark:bg-gray-900 p-6 shadow-2xl"
        onClick={(e) => e.stopPropagation()}
      >
        <div className="mb-5 flex items-start justify-between">
          <div>
            <h2 className="text-xl font-bold text-gray-900 dark:text-white">{title}</h2>
            <p className="mt-1 text-sm text-gray-600 dark:text-gray-400">{subtitle}</p>
          </div>
          <button
            onClick={onClose}
            className="ml-4 shrink-0 text-gray-500 hover:text-gray-900 dark:hover:text-white transition-colors"
          >
            <svg className="h-5 w-5" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
              <path strokeLinecap="round" strokeLinejoin="round" d="M6 18L18 6M6 6l12 12" />
            </svg>
          </button>
        </div>

        <div className={`grid grid-cols-1 gap-3 ${gridCols} items-stretch`}>
          {visiblePlans.map((plan) => {
            const isCurrent = plan.key === currentPlan
            const isNext = PLAN_RANK[plan.key] === nextRank
            const highlight = currentPlan ? isNext : plan.key === 'PRO'
            // Lower-ranked plans (below current) would never appear since we filter them out.
            // Among visible plans: current is grayed, higher plans have active buttons.
            const canUpgrade = plan.cta !== null && !isCurrent

            return (
              <div
                key={plan.key}
                className={`relative flex flex-col rounded-xl border p-4 transition-opacity ${
                  isCurrent
                    ? 'border-gray-300 bg-gray-100 dark:border-gray-600 dark:bg-gray-800/40 dark:opacity-50'
                    : highlight
                    ? 'border-indigo-500 bg-indigo-50 dark:bg-indigo-950/60'
                    : 'border-gray-200 bg-white dark:border-gray-700 dark:bg-gray-800/60'
                }`}
              >
                {isCurrent && (
                  <span className="absolute -top-2.5 left-1/2 -translate-x-1/2 rounded-full bg-gray-600 px-3 py-0.5 text-xs font-bold text-gray-200 whitespace-nowrap">
                    {t('plansModal.currentBadge')}
                  </span>
                )}
                {!isCurrent && highlight && (
                  <span className="absolute -top-2.5 left-1/2 -translate-x-1/2 rounded-full bg-indigo-600 px-3 py-0.5 text-xs font-bold text-white whitespace-nowrap">
                    {t('api.popular')}
                  </span>
                )}

                <p className={`font-bold ${isCurrent ? 'text-gray-600 dark:text-gray-400' : 'text-gray-900 dark:text-white'}`}>{plan.name}</p>
                <p className={`mt-1 text-2xl font-extrabold ${isCurrent ? 'text-gray-600 dark:text-gray-400' : 'text-gray-900 dark:text-white'}`}>
                  €{plan.price}
                  <span className="text-sm font-normal text-gray-600 dark:text-gray-400">{t('api.perMonth')}</span>
                </p>
                <ul className="mt-3 grow space-y-1.5">
                  {Array.isArray(plan.features) && plan.features.map((f, i) => (
                    <li key={i} className={`flex items-center gap-2 text-xs ${isCurrent ? 'text-gray-600 dark:text-gray-500' : 'text-gray-600 dark:text-gray-300'}`}>
                      <svg className={`h-3.5 w-3.5 shrink-0 ${isCurrent ? 'text-gray-500' : 'text-green-700 dark:text-green-400'}`} fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2.5}>
                        <path strokeLinecap="round" strokeLinejoin="round" d="M5 13l4 4L19 7" />
                      </svg>
                      {f}
                    </li>
                  ))}
                </ul>

                {/* Button area — always rendered so all cards have the same bottom padding */}
                <div className="mt-4">
                  {canUpgrade ? (
                    <button
                      onClick={() => isLoggedIn ? onCheckout(plan.cta!) : onLogin()}
                      disabled={checkoutLoading !== null}
                      className={`h-10 w-full rounded-xl px-3 text-sm font-semibold transition-colors disabled:opacity-60 ${
                        highlight
                          ? 'bg-indigo-600 text-white hover:bg-indigo-700'
                          : 'bg-gray-900 text-white hover:bg-gray-700 dark:bg-gray-700 dark:hover:bg-gray-600'
                      }`}
                    >
                      {checkoutLoading === plan.cta ? '…' : (isLoggedIn ? t('api.btnUpgrade') : t('auth.tabLogin'))}
                    </button>
                  ) : (
                    /* Placeholder keeps card height equal */
                    <div className="h-10 w-full rounded-xl border border-gray-300 dark:border-gray-600 flex items-center justify-center text-xs font-semibold text-gray-600 dark:text-gray-500 cursor-default">
                      {t('plansModal.currentBadge')}
                    </div>
                  )}
                </div>
              </div>
            )
          })}
        </div>

        {!isLoggedIn && (
          <p className="mt-4 text-center text-sm text-gray-600 dark:text-gray-400">
            {t('plansModal.loginHint')}{' '}
            <button onClick={onLogin} className="text-indigo-600 dark:text-indigo-400 hover:underline">
              {t('auth.tabLogin')}
            </button>
          </p>
        )}
      </div>
    </div>
  )
}
