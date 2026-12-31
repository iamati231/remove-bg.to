import { useState, useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import type { AuthUser } from '../hooks/useAuth'

const API_BASE = '/api/v1'

interface KeyInfo {
  key: string
  plan: string
  usage: number
  limit: number
  maxFilesPerJob: number
}

type Tab = 'usage' | 'apikey' | 'settings' | 'plan'

const PLAN_RANK: Record<string, number> = { FREE: 0, STARTER: 1, PRO: 2 }

interface Props {
  user: AuthUser | null
  lang: string
  onRefresh: () => Promise<void>
  onChangePassword: () => void
  onCheckout: (plan: 'STARTER' | 'PRO') => Promise<void>
  checkoutLoading: 'STARTER' | 'PRO' | null
  onResume: () => void
  resumeLoading: boolean
}

function UsageBar({ used, limit, className }: { used: number; limit: number; className?: string }) {
  const pct = limit > 0 ? Math.min(100, Math.round((used / limit) * 100)) : 0
  const color = pct >= 90 ? 'bg-red-500' : pct >= 70 ? 'bg-amber-400' : 'bg-green-500'
  return (
    <div className={className}>
      <div className="h-2 w-full rounded-full bg-gray-200 dark:bg-gray-700">
        <div className={`h-2 rounded-full transition-all ${color}`} style={{ width: `${pct}%` }} />
      </div>
    </div>
  )
}

export function DashboardPage({ user, lang: _lang, onRefresh, onChangePassword, onCheckout, checkoutLoading, onResume, resumeLoading }: Props) {
  const { t, i18n } = useTranslation()
  const [tab, setTab] = useState<Tab>('usage')
  const [keyInfo, setKeyInfo] = useState<KeyInfo | null>(null)
  const [keyVisible, setKeyVisible] = useState(false)
  const [firstName, setFirstName] = useState(user?.firstName ?? '')
  const [lastName, setLastName] = useState(user?.lastName ?? '')
  const [profileLoading, setProfileLoading] = useState(false)
  const [profileMsg, setProfileMsg] = useState<{ ok: boolean; text: string } | null>(null)
  const [copied, setCopied] = useState(false)

  // Sync name state when user changes
  useEffect(() => {
    setFirstName(user?.firstName ?? '')
    setLastName(user?.lastName ?? '')
  }, [user?.firstName, user?.lastName])

  useEffect(() => {
    if (tab !== 'apikey') return
    fetch(`${API_BASE}/keys/me`, { credentials: 'include' })
      .then(r => r.ok ? r.json() : null)
      .then(d => d && setKeyInfo(d as KeyInfo))
      .catch(() => {})
  }, [tab])

  if (!user) {
    return (
      <div className="mx-auto max-w-2xl px-4 py-16 text-center">
        <p className="text-gray-500 dark:text-gray-400">{t('dashboard.loginRequired')}</p>
      </div>
    )
  }

  const planLimit = user.monthlyJobLimit ?? (user.plan === 'PRO' ? 5000 : user.plan === 'STARTER' ? 500 : 50)
  const usedTotal = planLimit - (user.monthlyImagesRemaining ?? planLimit)
  const apiUsed = user.monthlyApiJobCount ?? 0
  const uiUsed = user.monthlyUiJobCount ?? 0
  const currentRank = PLAN_RANK[user.plan] ?? 0

  const handleSaveProfile = async () => {
    setProfileLoading(true)
    setProfileMsg(null)
    try {
      const res = await fetch(`${API_BASE}/auth/profile`, {
        method: 'PUT',
        credentials: 'include',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ firstName: firstName.trim(), lastName: lastName.trim() }),
      })
      if (res.status === 429) {
        setProfileMsg({ ok: false, text: t('dashboard.profileTooManyRequests') })
      } else if (res.ok) {
        setProfileMsg({ ok: true, text: t('dashboard.profileSaved') })
        await onRefresh()
      } else {
        const data = await res.json().catch(() => null)
        const key = data?.error === 'NAME_TOO_LONG' ? 'dashboard.profileNameTooLong' : 'dashboard.profileError'
        setProfileMsg({ ok: false, text: t(key) })
      }
    } catch {
      setProfileMsg({ ok: false, text: t('dashboard.profileError') })
    } finally {
      setProfileLoading(false)
    }
  }

  const handleCopy = () => {
    if (!keyInfo) return
    navigator.clipboard.writeText(keyInfo.key).then(() => {
      setCopied(true)
      setTimeout(() => setCopied(false), 2000)
    })
  }

  const tabs: Array<{ id: Tab; label: string; icon: string }> = [
    { id: 'usage',    label: t('dashboard.tabUsage'),    icon: 'M9 19v-6a2 2 0 00-2-2H5a2 2 0 00-2 2v6a2 2 0 002 2h2a2 2 0 002-2zm0 0V9a2 2 0 012-2h2a2 2 0 012 2v10m-6 0a2 2 0 002 2h2a2 2 0 002-2m0 0V5a2 2 0 012-2h2a2 2 0 012 2v14a2 2 0 01-2 2h-2a2 2 0 01-2-2z' },
    { id: 'apikey',   label: t('dashboard.tabApiKey'),   icon: 'M15 7a2 2 0 012 2m4 0a6 6 0 01-7.743 5.743L11 17H9v2H7v2H4a1 1 0 01-1-1v-2.586a1 1 0 01.293-.707l5.964-5.964A6 6 0 1121 9z' },
    { id: 'settings', label: t('dashboard.tabSettings'), icon: 'M10.325 4.317c.426-1.756 2.924-1.756 3.35 0a1.724 1.724 0 002.573 1.066c1.543-.94 3.31.826 2.37 2.37a1.724 1.724 0 001.065 2.572c1.756.426 1.756 2.924 0 3.35a1.724 1.724 0 00-1.066 2.573c.94 1.543-.826 3.31-2.37 2.37a1.724 1.724 0 00-2.572 1.065c-.426 1.756-2.924 1.756-3.35 0a1.724 1.724 0 00-2.573-1.066c-1.543.94-3.31-.826-2.37-2.37a1.724 1.724 0 00-1.065-2.572c-1.756-.426-1.756-2.924 0-3.35a1.724 1.724 0 001.066-2.573c-.94-1.543.826-3.31 2.37-2.37.996.608 2.296.07 2.572-1.065z M15 12a3 3 0 11-6 0 3 3 0 016 0z' },
    { id: 'plan',     label: t('dashboard.tabPlan'),     icon: 'M3 10h18M7 15h1m4 0h1m-7 4h12a3 3 0 003-3V8a3 3 0 00-3-3H6a3 3 0 00-3 3v8a3 3 0 003 3z' },
  ]

  return (
    <div className="mx-auto max-w-3xl px-4 py-10 sm:px-6">
      {/* Header */}
      <div className="mb-8">
        <h1 className="text-2xl font-extrabold text-gray-900 dark:text-white">{t('dashboard.title')}</h1>
        <p className="mt-1 text-sm text-gray-500 dark:text-gray-400">{user.email}</p>
      </div>

      {/* Tab bar */}
      <div className="mb-6 flex gap-1 rounded-xl border border-gray-200 bg-gray-50 p-1 dark:border-gray-700 dark:bg-gray-800">
        {tabs.map(tb => (
          <button
            key={tb.id}
            onClick={() => setTab(tb.id)}
            className={`flex flex-1 items-center justify-center gap-1.5 rounded-lg px-3 py-2 text-xs font-semibold transition-colors ${
              tab === tb.id
                ? 'bg-white text-indigo-600 shadow-sm dark:bg-gray-700 dark:text-indigo-300'
                : 'text-gray-500 hover:text-gray-700 dark:text-gray-400 dark:hover:text-gray-200'
            }`}
          >
            <svg className="h-3.5 w-3.5 shrink-0" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
              <path strokeLinecap="round" strokeLinejoin="round" d={tb.icon} />
            </svg>
            <span className="hidden sm:inline">{tb.label}</span>
          </button>
        ))}
      </div>

      {/* ── USAGE TAB ── */}
      {tab === 'usage' && (
        <div className="space-y-4">
          {/* Total */}
          <div className="rounded-2xl border border-gray-200 bg-white p-5 dark:border-gray-700 dark:bg-gray-800">
            <div className="flex items-center justify-between mb-3">
              <h2 className="text-sm font-semibold text-gray-900 dark:text-white">{t('dashboard.usageThisMonth')}</h2>
              <span className="rounded-full bg-indigo-50 px-2.5 py-0.5 text-xs font-semibold text-indigo-700 dark:bg-indigo-900/30 dark:text-indigo-300">
                {user.plan}
              </span>
            </div>
            <div className="flex items-end gap-2 mb-2">
              <span className="text-3xl font-extrabold text-gray-900 dark:text-white">{usedTotal}</span>
              <span className="mb-0.5 text-sm text-gray-500 dark:text-gray-400">/ {planLimit}</span>
            </div>
            <UsageBar used={usedTotal} limit={planLimit} className="mb-1" />
            <p className="text-xs text-gray-500 dark:text-gray-400">{user.monthlyImagesRemaining ?? 0} {t('api.remainingLabel').toLowerCase()}</p>
          </div>

          {/* Breakdown */}
          <div className="grid grid-cols-2 gap-4">
            <div className="rounded-2xl border border-gray-200 bg-white p-4 dark:border-gray-700 dark:bg-gray-800">
              <p className="mb-1 text-xs font-medium text-gray-500 dark:text-gray-400">{t('dashboard.usageViaApi')}</p>
              <p className="text-2xl font-bold text-gray-900 dark:text-white">{apiUsed}</p>
              <UsageBar used={apiUsed} limit={planLimit} className="mt-2" />
            </div>
            <div className="rounded-2xl border border-gray-200 bg-white p-4 dark:border-gray-700 dark:bg-gray-800">
              <p className="mb-1 text-xs font-medium text-gray-500 dark:text-gray-400">{t('dashboard.usageViaUi')}</p>
              <p className="text-2xl font-bold text-gray-900 dark:text-white">{uiUsed}</p>
              <UsageBar used={uiUsed} limit={planLimit} className="mt-2" />
            </div>
          </div>

          {/* Limits */}
          <div className="rounded-2xl border border-gray-200 bg-white p-4 dark:border-gray-700 dark:bg-gray-800">
            <h3 className="mb-3 text-xs font-semibold uppercase tracking-wide text-gray-500 dark:text-gray-400">{t('dashboard.planLimits')}</h3>
            <div className="grid grid-cols-3 gap-3 text-center">
              {[
                { label: t('dashboard.limitRequests'), value: planLimit.toLocaleString() },
                { label: t('dashboard.limitFilesPerJob'), value: user.maxFilesPerJob ?? 1 },
                { label: t('dashboard.limitFileSize'), value: `${user.maxFileSizeMb ?? 5} MB` },
              ].map(({ label, value }) => (
                <div key={label} className="rounded-xl bg-gray-50 px-3 py-3 dark:bg-gray-700/60">
                  <p className="text-lg font-bold text-gray-900 dark:text-white">{value}</p>
                  <p className="text-[10px] text-gray-500 dark:text-gray-400">{label}</p>
                </div>
              ))}
            </div>
          </div>
        </div>
      )}

      {/* ── API KEY TAB ── */}
      {tab === 'apikey' && (
        <div className="rounded-2xl border border-gray-200 bg-white p-5 dark:border-gray-700 dark:bg-gray-800 space-y-4">
          <h2 className="text-sm font-semibold text-gray-900 dark:text-white">{t('dashboard.apiKeyTitle')}</h2>
          {keyInfo ? (
            <>
              <div className="flex items-center gap-2">
                <code className="flex-1 truncate rounded-lg border border-gray-200 bg-gray-50 px-3 py-2 text-xs font-mono text-gray-800 dark:border-gray-600 dark:bg-gray-700/60 dark:text-gray-200">
                  {keyVisible ? keyInfo.key : keyInfo.key.slice(0, 8) + '••••••••••••••••••••••'}
                </code>
                <button
                  onClick={() => setKeyVisible(v => !v)}
                  className="rounded-lg border border-gray-200 p-2 text-gray-500 hover:bg-gray-50 dark:border-gray-600 dark:text-gray-400 dark:hover:bg-gray-700 transition-colors"
                  title={keyVisible ? t('api.hideKey') : t('api.showKey')}
                >
                  {keyVisible ? (
                    <svg className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                      <path strokeLinecap="round" strokeLinejoin="round" d="M13.875 18.825A10.05 10.05 0 0112 19c-4.478 0-8.268-2.943-9.543-7a9.97 9.97 0 011.563-3.029m5.858.908a3 3 0 114.243 4.243M9.878 9.878l4.242 4.242M9.88 9.88l-3.29-3.29m7.532 7.532l3.29 3.29M3 3l3.59 3.59m0 0A9.953 9.953 0 0112 5c4.478 0 8.268 2.943 9.543 7a10.025 10.025 0 01-4.132 5.411m0 0L21 21" />
                    </svg>
                  ) : (
                    <svg className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                      <path strokeLinecap="round" strokeLinejoin="round" d="M15 12a3 3 0 11-6 0 3 3 0 016 0z" />
                      <path strokeLinecap="round" strokeLinejoin="round" d="M2.458 12C3.732 7.943 7.523 5 12 5c4.478 0 8.268 2.943 9.542 7-1.274 4.057-5.064 7-9.542 7-4.477 0-8.268-2.943-9.542-7z" />
                    </svg>
                  )}
                </button>
                <button
                  onClick={handleCopy}
                  className="rounded-lg border border-gray-200 px-3 py-2 text-xs font-medium text-gray-600 hover:bg-gray-50 dark:border-gray-600 dark:text-gray-400 dark:hover:bg-gray-700 dark:hover:text-gray-200 transition-colors"
                >
                  {copied ? '✓' : t('api.copyKey')}
                </button>
              </div>

              <div className="grid grid-cols-3 gap-3 text-center">
                {[
                  { label: t('dashboard.apiUsageMonth'), value: keyInfo.usage },
                  { label: t('dashboard.apiLimit'), value: keyInfo.limit },
                  { label: t('dashboard.apiFilesPerJob'), value: keyInfo.maxFilesPerJob },
                ].map(({ label, value }) => (
                  <div key={label} className="rounded-xl bg-gray-50 px-3 py-3 dark:bg-gray-700/60">
                    <p className="text-lg font-bold text-gray-900 dark:text-white">{value}</p>
                    <p className="text-[10px] text-gray-500 dark:text-gray-400">{label}</p>
                  </div>
                ))}
              </div>
            </>
          ) : (
            <p className="text-sm text-gray-500 dark:text-gray-400">{t('api.keyLoading')}</p>
          )}
        </div>
      )}

      {/* ── SETTINGS TAB ── */}
      {tab === 'settings' && (
        <div className="space-y-4">
          {/* Profile */}
          <div className="rounded-2xl border border-gray-200 bg-white p-5 dark:border-gray-700 dark:bg-gray-800">
            <h2 className="mb-4 text-sm font-semibold text-gray-900 dark:text-white">{t('dashboard.profileTitle')}</h2>
            <div className="space-y-3">
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="mb-1 block text-xs font-medium text-gray-600 dark:text-gray-400">{t('dashboard.firstName')}</label>
                  <input
                    type="text"
                    autoComplete="given-name"
                    maxLength={100}
                    value={firstName}
                    onChange={e => setFirstName(e.target.value)}
                    placeholder={t('dashboard.firstNamePlaceholder')}
                    className="w-full rounded-lg border border-gray-300 bg-white px-3 py-2 text-sm text-gray-900 focus:border-indigo-500 focus:outline-none dark:border-gray-600 dark:bg-gray-700 dark:text-white"
                  />
                </div>
                <div>
                  <label className="mb-1 block text-xs font-medium text-gray-600 dark:text-gray-400">{t('dashboard.lastName')}</label>
                  <input
                    type="text"
                    autoComplete="family-name"
                    maxLength={100}
                    value={lastName}
                    onChange={e => setLastName(e.target.value)}
                    placeholder={t('dashboard.lastNamePlaceholder')}
                    className="w-full rounded-lg border border-gray-300 bg-white px-3 py-2 text-sm text-gray-900 focus:border-indigo-500 focus:outline-none dark:border-gray-600 dark:bg-gray-700 dark:text-white"
                  />
                </div>
              </div>
              {profileMsg && (
                <p className={`text-xs ${profileMsg.ok ? 'text-green-700 dark:text-green-400' : 'text-red-600 dark:text-red-400'}`}>
                  {profileMsg.text}
                </p>
              )}
              <button
                onClick={handleSaveProfile}
                disabled={profileLoading}
                className="rounded-xl bg-indigo-600 px-4 py-2 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-60 transition-colors"
              >
                {profileLoading ? '…' : t('dashboard.saveProfile')}
              </button>
            </div>
          </div>

          {/* Password */}
          <div className="rounded-2xl border border-gray-200 bg-white p-5 dark:border-gray-700 dark:bg-gray-800">
            <h2 className="mb-3 text-sm font-semibold text-gray-900 dark:text-white">{t('dashboard.securityTitle')}</h2>
            <button
              onClick={onChangePassword}
              className="flex items-center gap-2 rounded-xl border border-gray-200 px-4 py-2.5 text-sm font-medium text-gray-700 hover:bg-gray-50 dark:border-gray-600 dark:text-gray-300 dark:hover:bg-gray-700 transition-colors"
            >
              <svg className="h-4 w-4 text-gray-500 dark:text-gray-400" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                <path strokeLinecap="round" strokeLinejoin="round" d="M12 15v2m-6 4h12a2 2 0 002-2v-6a2 2 0 00-2-2H6a2 2 0 00-2 2v6a2 2 0 002 2zm10-10V7a4 4 0 00-8 0v4h8z" />
              </svg>
              {t('auth.changePasswordTitle')}
            </button>
          </div>
        </div>
      )}

      {/* ── PLAN TAB ── */}
      {tab === 'plan' && (
        <div className="space-y-4">
          {/* Current plan */}
          <div className="rounded-2xl border border-indigo-200 bg-indigo-50 p-5 dark:border-indigo-700/50 dark:bg-indigo-900/20">
            <p className="mb-1 text-xs font-semibold uppercase tracking-wide text-indigo-600 dark:text-indigo-400">{t('dashboard.currentPlan')}</p>
            <p className="text-2xl font-extrabold text-gray-900 dark:text-white">{user.plan}</p>
            {user.subscriptionCancelAt && (
              <>
                <p className="mt-2 text-sm text-gray-700 dark:text-gray-300">
                  {t('auth.subscriptionEnds', { date: new Date(user.subscriptionCancelAt).toLocaleDateString(i18n.language, { dateStyle: 'long' }) })}
                </p>
                <button
                  onClick={onResume}
                  disabled={resumeLoading}
                  className="mt-3 rounded-xl bg-indigo-600 px-4 py-2 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-60 transition-colors"
                >
                  {resumeLoading ? '…' : t('auth.resumeSubscription')}
                </button>
              </>
            )}
          </div>

          {/* Upgrade options */}
          {currentRank < 2 && (
            <div className="grid gap-4 sm:grid-cols-2">
              {currentRank < 1 && (
                <div className="rounded-2xl border border-gray-200 bg-white p-5 dark:border-gray-700 dark:bg-gray-800">
                  <p className="text-base font-bold text-gray-900 dark:text-white">{t('api.planStarter')}</p>
                  <p className="mt-1 text-2xl font-extrabold text-gray-900 dark:text-white">€9<span className="text-sm font-normal text-gray-600 dark:text-gray-400">{t('api.perMonth')}</span></p>
                  <button
                    onClick={() => onCheckout('STARTER')}
                    disabled={checkoutLoading !== null}
                    className="mt-4 w-full rounded-xl bg-gray-900 py-2 text-sm font-semibold text-white hover:bg-gray-700 disabled:opacity-60 transition-colors dark:bg-gray-700 dark:hover:bg-gray-600"
                  >
                    {checkoutLoading === 'STARTER' ? '…' : t('api.btnUpgrade')}
                  </button>
                </div>
              )}
              <div className={`rounded-2xl border border-indigo-500 bg-indigo-50 p-5 dark:bg-indigo-950/40 ${currentRank < 1 ? '' : 'sm:col-span-2'}`}>
                <p className="text-base font-bold text-gray-900 dark:text-white">{t('api.planPro')}</p>
                <p className="mt-1 text-2xl font-extrabold text-gray-900 dark:text-white">€29<span className="text-sm font-normal text-gray-600 dark:text-gray-400">{t('api.perMonth')}</span></p>
                <button
                  onClick={() => onCheckout('PRO')}
                  disabled={checkoutLoading !== null}
                  className="mt-4 w-full rounded-xl bg-indigo-600 py-2 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-60 transition-colors"
                >
                  {checkoutLoading === 'PRO' ? '…' : t('api.btnUpgrade')}
                </button>
              </div>
            </div>
          )}
          {currentRank >= 2 && (
            <p className="text-sm text-gray-500 dark:text-gray-400">{t('dashboard.alreadyOnHighestPlan')}</p>
          )}
        </div>
      )}
    </div>
  )
}
