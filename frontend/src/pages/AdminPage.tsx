import { useState, useEffect, useMemo } from 'react'
import { fetchAdminUsers, adminChangePlan, adminSetLocked, adminDeleteUser } from '../api'
import type { AdminUser } from '../api'
import type { AuthUser } from '../hooks/useAuth'

// ── Helpers ───────────────────────────────────────────────────────────────────

function fmt(ts: string | null): string {
  if (!ts) return '—'
  return new Date(ts).toLocaleDateString('de-DE', { day: '2-digit', month: '2-digit', year: 'numeric' })
}

function fmtFull(ts: string | null): string {
  if (!ts) return '—'
  return new Date(ts).toLocaleString('de-DE', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' })
}

function planColor(plan: string) {
  if (plan === 'PRO')     return 'bg-yellow-100 text-yellow-800 dark:bg-yellow-900/40 dark:text-yellow-300'
  if (plan === 'STARTER') return 'bg-blue-100 text-blue-800 dark:bg-blue-900/40 dark:text-blue-300'
  return 'bg-gray-100 text-gray-600 dark:bg-gray-700 dark:text-gray-300'
}

function UsageBar({ used, limit }: { used: number; limit: number }) {
  const pct = limit > 0 ? Math.min(100, Math.round((used / limit) * 100)) : 0
  const color = pct >= 90 ? 'bg-red-500' : pct >= 70 ? 'bg-amber-400' : 'bg-green-500'
  return (
    <div className="w-full">
      <div className="flex justify-between text-[10px] text-gray-400 mb-0.5">
        <span>{used} / {limit}</span>
        <span>{pct}%</span>
      </div>
      <div className="h-1.5 w-full rounded-full bg-gray-200 dark:bg-gray-700">
        <div className={`h-1.5 rounded-full transition-all ${color}`} style={{ width: `${pct}%` }} />
      </div>
    </div>
  )
}

// ── Stat Card ─────────────────────────────────────────────────────────────────

function StatCard({ label, value, sub, color }: { label: string; value: string | number; sub?: string; color?: string }) {
  return (
    <div className="rounded-xl border border-gray-200 bg-white p-4 dark:border-gray-700 dark:bg-gray-800">
      <p className="text-xs font-medium text-gray-500 dark:text-gray-400">{label}</p>
      <p className={`mt-1 text-2xl font-bold ${color ?? 'text-gray-900 dark:text-white'}`}>{value}</p>
      {sub && <p className="mt-0.5 text-xs text-gray-400">{sub}</p>}
    </div>
  )
}

// ── Sort header ───────────────────────────────────────────────────────────────

type SortKey = 'email' | 'plan' | 'monthlyUsageTotal' | 'registeredAt' | 'lastLoginAt' | 'monthlyRemaining'

function SortTh({ label, sk, current, dir, onSort }: {
  label: string
  sk: SortKey
  current: SortKey
  dir: 'asc' | 'desc'
  onSort: (k: SortKey) => void
}) {
  const active = current === sk
  return (
    <th
      className="cursor-pointer select-none whitespace-nowrap px-3 py-2.5 text-left text-xs font-semibold text-gray-500 dark:text-gray-400 hover:text-gray-800 dark:hover:text-gray-200 transition-colors"
      onClick={() => onSort(sk)}
    >
      <span className="flex items-center gap-1">
        {label}
        <span className={`text-[10px] ${active ? 'text-indigo-500' : 'text-gray-300 dark:text-gray-600'}`}>
          {active && dir === 'asc' ? '▲' : active && dir === 'desc' ? '▼' : '⇅'}
        </span>
      </span>
    </th>
  )
}

// ── Detail Panel ──────────────────────────────────────────────────────────────

function DetailPanel({
  user,
  onClose,
  onUpdate,
  onDelete,
}: {
  user: AdminUser
  onClose: () => void
  onUpdate: (updated: AdminUser) => void
  onDelete: (id: string) => void
}) {
  const usedTotal = user.monthlyLimit - user.monthlyRemaining

  // Plan change state
  const [planLoading, setPlanLoading] = useState(false)
  const [planError, setPlanError] = useState<string | null>(null)

  // Lock state
  const [lockLoading, setLockLoading] = useState(false)
  const [lockError, setLockError] = useState<string | null>(null)
  const [lockReason, setLockReason] = useState(user.lockReason ?? '')
  const [showLockReason, setShowLockReason] = useState(false)

  // Delete confirmation state
  const [confirmDelete, setConfirmDelete] = useState(false)
  const [deleteLoading, setDeleteLoading] = useState(false)
  const [deleteError, setDeleteError] = useState<string | null>(null)

  async function handlePlanChange(plan: 'FREE' | 'STARTER' | 'PRO') {
    if (plan === user.plan) return
    setPlanLoading(true)
    setPlanError(null)
    try {
      const updated = await adminChangePlan(user.id, plan)
      onUpdate(updated)
    } catch (e: unknown) {
      setPlanError(e instanceof Error ? e.message : 'Fehler')
    } finally {
      setPlanLoading(false)
    }
  }

  async function handleLock(locked: boolean) {
    setLockLoading(true)
    setLockError(null)
    try {
      const updated = await adminSetLocked(user.id, locked, locked ? lockReason : undefined)
      onUpdate(updated)
      setShowLockReason(false)
    } catch (e: unknown) {
      setLockError(e instanceof Error ? e.message : 'Fehler')
    } finally {
      setLockLoading(false)
    }
  }

  async function handleDelete() {
    setDeleteLoading(true)
    setDeleteError(null)
    try {
      await adminDeleteUser(user.id)
      onDelete(user.id)
    } catch (e: unknown) {
      setDeleteError(e instanceof Error ? e.message : 'Fehler')
      setDeleteLoading(false)
    }
  }

  return (
    <aside className="w-full lg:w-96 shrink-0 rounded-xl border border-gray-200 bg-white dark:border-gray-700 dark:bg-gray-800 overflow-hidden flex flex-col">
      {/* Header */}
      <div className="flex items-start justify-between gap-2 border-b border-gray-100 dark:border-gray-700 px-4 py-3">
        <div className="min-w-0">
          <p className="truncate text-sm font-semibold text-gray-900 dark:text-white">
            {user.firstName && user.lastName ? `${user.firstName} ${user.lastName}` : user.firstName ?? user.email}
          </p>
          <p className="truncate text-xs text-gray-500 dark:text-gray-400">{user.email}</p>
        </div>
        <button onClick={onClose} className="shrink-0 rounded-lg p-1 text-gray-400 hover:bg-gray-100 dark:hover:bg-gray-700">
          <svg className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
            <path strokeLinecap="round" strokeLinejoin="round" d="M6 18L18 6M6 6l12 12" />
          </svg>
        </button>
      </div>

      <div className="flex-1 overflow-y-auto px-4 py-3 space-y-4 text-sm">

        {/* Deleted banner */}
        {user.deletedAt && (
          <div className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-xs text-red-700 dark:border-red-800 dark:bg-red-900/20 dark:text-red-400">
            Konto gelöscht am {fmtFull(user.deletedAt)}
          </div>
        )}

        {/* Account */}
        <section>
          <h3 className="mb-2 text-xs font-semibold uppercase tracking-wider text-gray-400">Account</h3>
          <dl className="space-y-1.5">
            <Row label="Plan">
              <span className={`rounded-full px-2 py-0.5 text-xs font-semibold ${planColor(user.plan)}`}>{user.plan}</span>
              {user.admin && <span className="ml-1 rounded-full bg-purple-100 px-2 py-0.5 text-xs font-semibold text-purple-700 dark:bg-purple-900/40 dark:text-purple-300">ADMIN</span>}
              {user.locked && <span className="ml-1 rounded-full bg-red-100 px-2 py-0.5 text-xs font-semibold text-red-700 dark:bg-red-900/40 dark:text-red-300">GESPERRT</span>}
            </Row>
            {user.lockReason && (
              <Row label="Sperrgrund"><span className="text-xs text-red-500">{user.lockReason}</span></Row>
            )}
            <Row label="E-Mail verifiziert">
              {user.emailVerified
                ? <span className="text-green-600 dark:text-green-400">✓ Ja</span>
                : <span className="text-red-500">✗ Nein</span>}
            </Row>
            <Row label="Registriert">{fmtFull(user.registeredAt)}</Row>
            <Row label="Letzter Login">{fmtFull(user.lastLoginAt)}</Row>
          </dl>
        </section>

        {/* ── Plan ändern ─────────────────────────────────────────────────── */}
        {!user.deletedAt && (
          <section>
            <h3 className="mb-2 text-xs font-semibold uppercase tracking-wider text-gray-400">Plan ändern</h3>
            <div className="flex gap-1.5">
              {(['FREE', 'STARTER', 'PRO'] as const).map(p => (
                <button
                  key={p}
                  disabled={planLoading || user.plan === p}
                  onClick={() => handlePlanChange(p)}
                  className={`flex-1 rounded-lg py-1.5 text-xs font-semibold transition-colors disabled:opacity-50
                    ${user.plan === p
                      ? 'bg-indigo-600 text-white cursor-default'
                      : 'border border-gray-300 text-gray-600 hover:bg-gray-50 dark:border-gray-600 dark:text-gray-300 dark:hover:bg-gray-700'}`}
                >
                  {p}
                </button>
              ))}
            </div>
            {planError && <p className="mt-1 text-xs text-red-500">{planError}</p>}
          </section>
        )}

        {/* ── Account sperren / entsperren ────────────────────────────────── */}
        {!user.deletedAt && (
          <section>
            <h3 className="mb-2 text-xs font-semibold uppercase tracking-wider text-gray-400">Account sperren</h3>
            {user.locked ? (
              <button
                disabled={lockLoading}
                onClick={() => handleLock(false)}
                className="w-full rounded-lg border border-green-300 py-1.5 text-xs font-semibold text-green-700 hover:bg-green-50 disabled:opacity-50 dark:border-green-700 dark:text-green-400 dark:hover:bg-green-900/20 transition-colors"
              >
                {lockLoading ? '…' : 'Entsperren'}
              </button>
            ) : (
              <>
                {showLockReason ? (
                  <div className="space-y-2">
                    <input
                      type="text"
                      placeholder="Sperrgrund (optional)"
                      value={lockReason}
                      onChange={e => setLockReason(e.target.value)}
                      className="w-full rounded-lg border border-gray-300 px-2.5 py-1.5 text-xs dark:border-gray-600 dark:bg-gray-700 dark:text-gray-200 focus:outline-none focus:border-indigo-400"
                    />
                    <div className="flex gap-2">
                      <button
                        disabled={lockLoading}
                        onClick={() => handleLock(true)}
                        className="flex-1 rounded-lg bg-red-600 py-1.5 text-xs font-semibold text-white hover:bg-red-700 disabled:opacity-50 transition-colors"
                      >
                        {lockLoading ? '…' : 'Sperren'}
                      </button>
                      <button
                        onClick={() => setShowLockReason(false)}
                        className="flex-1 rounded-lg border border-gray-300 py-1.5 text-xs text-gray-600 hover:bg-gray-50 dark:border-gray-600 dark:text-gray-300 dark:hover:bg-gray-700 transition-colors"
                      >
                        Abbrechen
                      </button>
                    </div>
                  </div>
                ) : (
                  <button
                    onClick={() => setShowLockReason(true)}
                    className="w-full rounded-lg border border-red-300 py-1.5 text-xs font-semibold text-red-600 hover:bg-red-50 dark:border-red-700 dark:text-red-400 dark:hover:bg-red-900/20 transition-colors"
                  >
                    Sperren…
                  </button>
                )}
              </>
            )}
            {lockError && <p className="mt-1 text-xs text-red-500">{lockError}</p>}
          </section>
        )}

        {/* Usage */}
        <section>
          <h3 className="mb-2 text-xs font-semibold uppercase tracking-wider text-gray-400">Nutzung (aktueller Monat)</h3>
          <div className="mb-2">
            <UsageBar used={usedTotal} limit={user.monthlyLimit} />
          </div>
          <dl className="space-y-1.5">
            <Row label="Gesamt">{usedTotal} von {user.monthlyLimit}</Row>
            <Row label="Verbleibend">{user.monthlyRemaining}</Row>
            <Row label="davon REST API">{user.monthlyUsageApi}</Row>
            <Row label="davon Web-App">{user.monthlyUsageUi}</Row>
          </dl>
        </section>

        {/* Payment */}
        <section>
          <h3 className="mb-2 text-xs font-semibold uppercase tracking-wider text-gray-400">Zahlung / Abo</h3>
          <dl className="space-y-1.5">
            <Row label="Status">
              {user.stripeSubscriptionId
                ? <span className="text-green-600 dark:text-green-400">Aktiv</span>
                : <span className="text-gray-400">Kein Abo</span>}
            </Row>
            <Row label="Stripe Subscription">
              {user.stripeSubscriptionId
                ? <code className="break-all text-[10px] text-gray-500 dark:text-gray-400">{user.stripeSubscriptionId}</code>
                : <span className="text-gray-400">—</span>}
            </Row>
            <Row label="Stripe Customer">
              {user.stripeCustomerId
                ? <code className="break-all text-[10px] text-gray-500 dark:text-gray-400">{user.stripeCustomerId}</code>
                : <span className="text-gray-400">—</span>}
            </Row>
          </dl>
        </section>

        {/* API Key */}
        {user.apiKeyToken && (
          <section>
            <h3 className="mb-2 text-xs font-semibold uppercase tracking-wider text-gray-400">API-Key</h3>
            <dl className="space-y-1.5">
              <Row label="Plan">
                <span className={`rounded-full px-2 py-0.5 text-xs font-semibold ${planColor(user.apiKeyPlan ?? '')}`}>{user.apiKeyPlan ?? '—'}</span>
              </Row>
              <Row label="Nutzung">{user.apiKeyMonthlyUsage} / {user.apiKeyMonthlyLimit}</Row>
              <Row label="Verbleibend">{user.apiKeyRemaining}</Row>
              <Row label="Reset-Monat">{user.apiKeyResetMonth}</Row>
              <Row label="Token">
                <code className="break-all text-[10px] text-gray-400 select-all">{user.apiKeyToken}</code>
              </Row>
            </dl>
          </section>
        )}

        {/* ── Account löschen ─────────────────────────────────────────────── */}
        {!user.deletedAt && (
          <section className="pt-2 border-t border-gray-100 dark:border-gray-700">
            <h3 className="mb-2 text-xs font-semibold uppercase tracking-wider text-gray-400">Konto löschen</h3>
            {confirmDelete ? (
              <div className="space-y-2">
                <p className="text-xs text-red-600 dark:text-red-400">
                  Wirklich löschen? Diese Aktion kann nicht rückgängig gemacht werden (Soft-Delete).
                </p>
                <div className="flex gap-2">
                  <button
                    disabled={deleteLoading}
                    onClick={handleDelete}
                    className="flex-1 rounded-lg bg-red-600 py-1.5 text-xs font-semibold text-white hover:bg-red-700 disabled:opacity-50 transition-colors"
                  >
                    {deleteLoading ? '…' : 'Ja, löschen'}
                  </button>
                  <button
                    onClick={() => setConfirmDelete(false)}
                    className="flex-1 rounded-lg border border-gray-300 py-1.5 text-xs text-gray-600 hover:bg-gray-50 dark:border-gray-600 dark:text-gray-300 dark:hover:bg-gray-700 transition-colors"
                  >
                    Abbrechen
                  </button>
                </div>
                {deleteError && <p className="text-xs text-red-500">{deleteError}</p>}
              </div>
            ) : (
              <button
                onClick={() => setConfirmDelete(true)}
                className="w-full rounded-lg border border-red-200 py-1.5 text-xs font-semibold text-red-500 hover:bg-red-50 dark:border-red-800 dark:text-red-400 dark:hover:bg-red-900/20 transition-colors"
              >
                Konto löschen…
              </button>
            )}
          </section>
        )}
      </div>
    </aside>
  )
}

function Row({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="flex items-start justify-between gap-2">
      <dt className="shrink-0 text-xs text-gray-500 dark:text-gray-400">{label}</dt>
      <dd className="text-right text-xs font-medium text-gray-800 dark:text-gray-200">{children}</dd>
    </div>
  )
}

// ── Main Component ────────────────────────────────────────────────────────────

interface Props {
  user: AuthUser | null
}

export function AdminPage({ user }: Props) {
  const [users, setUsers]       = useState<AdminUser[]>([])
  const [loading, setLoading]   = useState(true)
  const [error, setError]       = useState<string | null>(null)
  const [selected, setSelected] = useState<AdminUser | null>(null)
  const [search, setSearch]     = useState('')
  const [planFilter, setPlanFilter] = useState<'ALL' | 'FREE' | 'STARTER' | 'PRO'>('ALL')
  const [sortKey, setSortKey]   = useState<SortKey>('registeredAt')
  const [sortDir, setSortDir]   = useState<'asc' | 'desc'>('desc')

  useEffect(() => {
    if (!user?.admin) return
    setLoading(true)
    fetchAdminUsers()
      .then(setUsers)
      .catch(e => setError(e.message))
      .finally(() => setLoading(false))
  }, [user?.admin])

  function handleUserUpdate(updated: AdminUser) {
    setUsers(prev => prev.map(u => u.id === updated.id ? updated : u))
    setSelected(updated)
  }

  function handleUserDelete(id: string) {
    setUsers(prev => prev.map(u => u.id === id ? { ...u, deletedAt: new Date().toISOString() } : u))
    setSelected(prev => prev?.id === id ? { ...prev, deletedAt: new Date().toISOString() } : prev)
  }

  // Access guard (secondary — primary is backend ROLE_ADMIN)
  if (!user?.admin) {
    return (
      <div className="mx-auto max-w-2xl px-4 py-24 text-center">
        <p className="text-2xl font-bold text-gray-800 dark:text-white">Zugriff verweigert</p>
        <p className="mt-2 text-sm text-gray-500 dark:text-gray-400">Dieses Panel ist nur für Administratoren zugänglich.</p>
      </div>
    )
  }

  // Stats
  const stats = useMemo(() => ({
    total:    users.length,
    free:     users.filter(u => u.plan === 'FREE').length,
    starter:  users.filter(u => u.plan === 'STARTER').length,
    pro:      users.filter(u => u.plan === 'PRO').length,
    usage:    users.reduce((s, u) => s + u.monthlyUsageTotal, 0),
    withSub:  users.filter(u => u.stripeSubscriptionId).length,
    nearLimit: users.filter(u => u.monthlyLimit > 0 && (u.monthlyUsageTotal / u.monthlyLimit) >= 0.9).length,
  }), [users])

  // Filter + sort
  const filtered = useMemo(() => {
    let list = users
    if (search.trim()) {
      const q = search.toLowerCase()
      list = list.filter(u =>
        u.email.toLowerCase().includes(q) ||
        (u.firstName ?? '').toLowerCase().includes(q) ||
        (u.lastName ?? '').toLowerCase().includes(q)
      )
    }
    if (planFilter !== 'ALL') list = list.filter(u => u.plan === planFilter)
    return [...list].sort((a, b) => {
      const d = sortDir === 'asc' ? 1 : -1
      switch (sortKey) {
        case 'email':             return d * a.email.localeCompare(b.email)
        case 'plan':              return d * a.plan.localeCompare(b.plan)
        case 'monthlyUsageTotal': return d * (a.monthlyUsageTotal - b.monthlyUsageTotal)
        case 'monthlyRemaining':  return d * (a.monthlyRemaining - b.monthlyRemaining)
        case 'lastLoginAt':
          return d * ((a.lastLoginAt ?? '').localeCompare(b.lastLoginAt ?? ''))
        default: // registeredAt
          return d * a.registeredAt.localeCompare(b.registeredAt)
      }
    })
  }, [users, search, planFilter, sortKey, sortDir])

  function handleSort(k: SortKey) {
    if (k === sortKey) setSortDir(d => d === 'asc' ? 'desc' : 'asc')
    else { setSortKey(k); setSortDir('desc') }
  }

  return (
    <div className="mx-auto max-w-7xl px-4 py-8 sm:px-6">

      {/* Page title */}
      <div className="mb-6">
        <h1 className="text-2xl font-bold text-gray-900 dark:text-white">Admin-Panel</h1>
        <p className="mt-1 text-sm text-gray-500 dark:text-gray-400">Benutzerverwaltung und Systemübersicht</p>
      </div>

      {/* Stats row */}
      <div className="mb-6 grid grid-cols-2 gap-3 sm:grid-cols-4 lg:grid-cols-7">
        <StatCard label="Nutzer gesamt"    value={stats.total} />
        <StatCard label="Free"             value={stats.free}    color="text-gray-700 dark:text-gray-300" />
        <StatCard label="Starter"          value={stats.starter} color="text-blue-600 dark:text-blue-400" />
        <StatCard label="Pro"              value={stats.pro}     color="text-yellow-600 dark:text-yellow-400" />
        <StatCard label="Monatliche Nutzung" value={stats.usage} sub="Bilder gesamt" />
        <StatCard label="Aktive Abos"      value={stats.withSub} color="text-green-600 dark:text-green-400" />
        <StatCard label="Fast am Limit"    value={stats.nearLimit} color={stats.nearLimit > 0 ? 'text-red-500' : 'text-gray-900 dark:text-white'} sub="≥ 90 %" />
      </div>

      {/* Toolbar */}
      <div className="mb-4 flex flex-wrap items-center gap-2">
        {/* Search */}
        <div className="relative flex-1 min-w-[200px]">
          <svg className="pointer-events-none absolute left-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-gray-400" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
            <path strokeLinecap="round" strokeLinejoin="round" d="M21 21l-6-6m2-5a7 7 0 11-14 0 7 7 0 0114 0z" />
          </svg>
          <input
            type="text"
            placeholder="E-Mail, Name suchen…"
            value={search}
            onChange={e => setSearch(e.target.value)}
            className="w-full rounded-lg border border-gray-200 bg-white py-2 pl-9 pr-3 text-xs text-gray-800 placeholder-gray-400 focus:border-indigo-400 focus:outline-none focus:ring-1 focus:ring-indigo-400 dark:border-gray-700 dark:bg-gray-800 dark:text-gray-200 dark:placeholder-gray-500"
          />
        </div>

        {/* Plan filter */}
        <div className="flex rounded-lg border border-gray-200 dark:border-gray-700 overflow-hidden text-xs">
          {(['ALL', 'FREE', 'STARTER', 'PRO'] as const).map(p => (
            <button
              key={p}
              onClick={() => setPlanFilter(p)}
              className={`px-3 py-2 font-medium transition-colors ${
                planFilter === p
                  ? 'bg-indigo-600 text-white'
                  : 'bg-white text-gray-600 hover:bg-gray-50 dark:bg-gray-800 dark:text-gray-400 dark:hover:bg-gray-700'
              }`}
            >
              {p === 'ALL' ? 'Alle' : p}
            </button>
          ))}
        </div>

        <span className="ml-auto text-xs text-gray-400">{filtered.length} Nutzer</span>
      </div>

      {/* Error */}
      {error && (
        <div className="mb-4 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700 dark:bg-red-900/20 dark:border-red-800 dark:text-red-300">
          Fehler beim Laden: {error}
        </div>
      )}

      {/* Main area: table + detail panel */}
      <div className="flex gap-4 items-start">

        {/* Table */}
        <div className="min-w-0 flex-1 overflow-x-auto rounded-xl border border-gray-200 dark:border-gray-700 bg-white dark:bg-gray-800">
          {loading ? (
            <div className="flex items-center justify-center py-16">
              <svg className="h-6 w-6 animate-spin text-indigo-500" viewBox="0 0 24 24" fill="none">
                <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
                <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8v8H4z" />
              </svg>
            </div>
          ) : (
            <table className="w-full border-collapse">
              <thead>
                <tr className="border-b border-gray-100 dark:border-gray-700 bg-gray-50 dark:bg-gray-900/40">
                  <SortTh label="E-Mail"         sk="email"             current={sortKey} dir={sortDir} onSort={handleSort} />
                  <th className="px-3 py-2.5 text-left text-xs font-semibold text-gray-500 dark:text-gray-400">Name</th>
                  <SortTh label="Plan"           sk="plan"              current={sortKey} dir={sortDir} onSort={handleSort} />
                  <SortTh label="Nutzung"        sk="monthlyUsageTotal" current={sortKey} dir={sortDir} onSort={handleSort} />
                  <SortTh label="Credits"        sk="monthlyRemaining"  current={sortKey} dir={sortDir} onSort={handleSort} />
                  <SortTh label="Registriert"    sk="registeredAt"      current={sortKey} dir={sortDir} onSort={handleSort} />
                  <SortTh label="Letzter Login"  sk="lastLoginAt"       current={sortKey} dir={sortDir} onSort={handleSort} />
                  <th className="px-3 py-2.5 text-left text-xs font-semibold text-gray-500 dark:text-gray-400">Status</th>
                </tr>
              </thead>
              <tbody>
                {filtered.length === 0 && (
                  <tr>
                    <td colSpan={8} className="py-12 text-center text-sm text-gray-400">
                      Keine Nutzer gefunden.
                    </td>
                  </tr>
                )}
                {filtered.map(u => {
                  const isSelected = selected?.id === u.id
                  const usedTotal  = u.monthlyLimit - u.monthlyRemaining
                  const pct        = u.monthlyLimit > 0 ? Math.round((usedTotal / u.monthlyLimit) * 100) : 0
                  const barColor   = pct >= 90 ? 'bg-red-500' : pct >= 70 ? 'bg-amber-400' : 'bg-green-500'

                  return (
                    <tr
                      key={u.id}
                      onClick={() => setSelected(isSelected ? null : u)}
                      className={`cursor-pointer border-b border-gray-100 dark:border-gray-700/50 transition-colors last:border-0
                        ${isSelected
                          ? 'bg-indigo-50 dark:bg-indigo-900/20'
                          : 'hover:bg-gray-50 dark:hover:bg-gray-700/30'}`}
                    >
                      {/* Email */}
                      <td className="px-3 py-2.5">
                        <span className="max-w-[180px] block truncate text-xs font-medium text-gray-800 dark:text-gray-200">{u.email}</span>
                      </td>
                      {/* Name */}
                      <td className="px-3 py-2.5">
                        <span className="text-xs text-gray-600 dark:text-gray-400">
                          {u.firstName || u.lastName ? `${u.firstName ?? ''} ${u.lastName ?? ''}`.trim() : '—'}
                        </span>
                      </td>
                      {/* Plan */}
                      <td className="px-3 py-2.5">
                        <span className={`rounded-full px-2 py-0.5 text-[10px] font-semibold ${planColor(u.plan)}`}>{u.plan}</span>
                      </td>
                      {/* Nutzung */}
                      <td className="px-3 py-2.5 min-w-[100px]">
                        <div className="h-1.5 w-full rounded-full bg-gray-200 dark:bg-gray-700">
                          <div className={`h-1.5 rounded-full ${barColor}`} style={{ width: `${pct}%` }} />
                        </div>
                        <span className="text-[10px] text-gray-400">{usedTotal} / {u.monthlyLimit}</span>
                      </td>
                      {/* Credits */}
                      <td className="px-3 py-2.5 text-xs text-gray-600 dark:text-gray-400">{u.monthlyRemaining}</td>
                      {/* Registriert */}
                      <td className="px-3 py-2.5 text-xs text-gray-500 dark:text-gray-400 whitespace-nowrap">{fmt(u.registeredAt)}</td>
                      {/* Letzter Login */}
                      <td className="px-3 py-2.5 text-xs text-gray-500 dark:text-gray-400 whitespace-nowrap">{fmt(u.lastLoginAt)}</td>
                      {/* Status */}
                      <td className="px-3 py-2.5">
                        <div className="flex flex-wrap gap-1">
                          {u.deletedAt
                            ? <span className="rounded-full bg-red-100 px-1.5 py-0.5 text-[9px] font-medium text-red-700 dark:bg-red-900/30 dark:text-red-400">gelöscht</span>
                            : u.locked
                              ? <span className="rounded-full bg-red-100 px-1.5 py-0.5 text-[9px] font-medium text-red-700 dark:bg-red-900/30 dark:text-red-400">gesperrt</span>
                              : u.emailVerified
                                ? <span className="rounded-full bg-green-100 px-1.5 py-0.5 text-[9px] font-medium text-green-700 dark:bg-green-900/30 dark:text-green-400">verifiziert</span>
                                : <span className="rounded-full bg-yellow-100 px-1.5 py-0.5 text-[9px] font-medium text-yellow-700 dark:bg-yellow-900/30 dark:text-yellow-400">unbestätigt</span>}
                          {u.stripeSubscriptionId &&
                            <span className="rounded-full bg-blue-100 px-1.5 py-0.5 text-[9px] font-medium text-blue-700 dark:bg-blue-900/30 dark:text-blue-400">abo aktiv</span>}
                          {u.admin &&
                            <span className="rounded-full bg-purple-100 px-1.5 py-0.5 text-[9px] font-medium text-purple-700 dark:bg-purple-900/30 dark:text-purple-400">admin</span>}
                        </div>
                      </td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          )}
        </div>

        {/* Detail panel */}
        {selected && (
          <DetailPanel
            user={selected}
            onClose={() => setSelected(null)}
            onUpdate={handleUserUpdate}
            onDelete={handleUserDelete}
          />
        )}
      </div>
    </div>
  )
}
