import { useState, useEffect, useMemo } from 'react'
import { adminApi, errorText } from '../adminApi'
import type { AdminAccount } from '../adminApi'
import type { AuthUser } from '../hooks/useAuth'
import { DetailPanel } from '../components/admin/DetailPanel'
import { FindingsTab } from '../components/admin/FindingsTab'
import { SystemTab } from '../components/admin/SystemTab'
import { ActivityTab } from '../components/admin/ActivityTab'
import { errorBox, fmt, planColor } from '../components/admin/shared'

// ── Stat Card ─────────────────────────────────────────────────────────────────

function StatCard({ label, value, sub, color }: { label: string; value: string | number; sub?: string; color?: string }) {
  return (
    <div className="rounded-xl border border-gray-200 bg-white p-4 dark:border-gray-700 dark:bg-gray-800">
      <p className="text-xs font-medium text-gray-500 dark:text-gray-400">{label}</p>
      <p className={`mt-1 text-2xl font-bold ${color ?? 'text-gray-900 dark:text-white'}`}>{value}</p>
      {sub && <p className="mt-0.5 text-xs text-gray-500 dark:text-gray-400">{sub}</p>}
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
        <span className={`text-[10px] ${active ? 'text-indigo-500' : 'text-gray-500'}`}>
          {active && dir === 'asc' ? '▲' : active && dir === 'desc' ? '▼' : '⇅'}
        </span>
      </span>
    </th>
  )
}

// ── Main Component ────────────────────────────────────────────────────────────

interface Props {
  user: AuthUser | null
}

const TABS = [
  ['accounts', 'Konten'],
  ['findings', 'Auffälligkeiten'],
  ['system', 'Betrieb'],
  ['activity', 'Protokoll'],
] as const

export function AdminPage({ user }: Props) {
  const [users, setUsers]       = useState<AdminAccount[]>([])
  const [loading, setLoading]   = useState(true)
  const [error, setError]       = useState<string | null>(null)
  const [selected, setSelected] = useState<AdminAccount | null>(null)
  const [tab, setTab]           = useState<(typeof TABS)[number][0]>('accounts')
  const [search, setSearch]     = useState('')
  const [planFilter, setPlanFilter] = useState<'ALL' | 'FREE' | 'STARTER' | 'PRO'>('ALL')
  const [sortKey, setSortKey]   = useState<SortKey>('registeredAt')
  const [sortDir, setSortDir]   = useState<'asc' | 'desc'>('desc')
  // While an action runs, its account stays open: a failure would otherwise be shown nowhere.
  const [busy, setBusy]         = useState(false)

  // Read again with every change of tab: accounts register and subscribe while the panel is open.
  useEffect(() => {
    if (!user?.admin) return
    adminApi.users()
      .then(list => { setUsers(list); setError(null) })
      .catch(e => setError(errorText(e)))
      .finally(() => setLoading(false))
  }, [user?.admin, tab])

  function handleUserUpdate(updated: AdminAccount) {
    setUsers(prev => prev.map(u => u.id === updated.id ? updated : u))
    setSelected(prev => prev?.id === updated.id ? updated : prev)
  }

  function handleUserRemoved(id: string) {
    setUsers(prev => prev.filter(u => u.id !== id))
    setSelected(prev => prev?.id === id ? null : prev)
  }

  function openAccount(id: string) {
    const account = users.find(u => u.id === id)
    if (!account) return
    setSelected(account)
    setTab('accounts')
  }

  // Stats: deleted accounts are not customers any more
  const stats = useMemo(() => {
    const active = users.filter(u => !u.deletedAt)
    return {
      total:     active.length,
      free:      active.filter(u => u.plan === 'FREE').length,
      starter:   active.filter(u => u.plan === 'STARTER').length,
      pro:       active.filter(u => u.plan === 'PRO').length,
      usage:     active.reduce((s, u) => s + u.monthlyUsageTotal, 0),
      withSub:   active.filter(u => u.stripeSubscriptionId || u.apiKeySubscriptionId).length,
      nearLimit: active.filter(u => u.monthlyLimit > 0 && (u.monthlyUsageTotal / u.monthlyLimit) >= 0.9).length,
    }
  }, [users])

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

  // Access guard (secondary — primary is backend ROLE_ADMIN). After the hooks, so their order never changes.
  if (!user?.admin) {
    return (
      <div className="mx-auto max-w-2xl px-4 py-24 text-center">
        <p className="text-2xl font-bold text-gray-800 dark:text-white">Zugriff verweigert</p>
        <p className="mt-2 text-sm text-gray-500 dark:text-gray-400">Dieses Panel ist nur für Administratoren zugänglich.</p>
      </div>
    )
  }

  return (
    <div className="mx-auto max-w-7xl px-4 py-8 sm:px-6">

      {/* Page title */}
      <div className="mb-6">
        <h1 className="text-2xl font-bold text-gray-900 dark:text-white">Admin-Panel</h1>
        <p className="mt-1 text-sm text-gray-500 dark:text-gray-400">Benutzerverwaltung und Systemübersicht</p>
      </div>

      <nav aria-label="Bereiche" className="mb-6 flex flex-wrap gap-1 border-b border-gray-200 dark:border-gray-700">
        {TABS.map(([key, label]) => (
          <button
            key={key}
            aria-current={tab === key ? 'page' : undefined}
            disabled={busy}
            onClick={() => setTab(key)}
            className={`-mb-px border-b-2 px-2 py-2 text-sm font-medium sm:px-3 transition-colors disabled:cursor-wait ${tab === key
              ? 'border-indigo-600 text-indigo-700 dark:border-indigo-400 dark:text-indigo-300'
              : 'border-transparent text-gray-500 hover:text-gray-800 dark:text-gray-400 dark:hover:text-gray-200'}`}
          >
            {label}
          </button>
        ))}
      </nav>

      {error && <div className={`mb-4 ${errorBox}`}>Fehler beim Laden: {error}</div>}

      {tab === 'findings' && <FindingsTab onOpen={openAccount} />}
      {tab === 'system' && <SystemTab />}
      {tab === 'activity' && <ActivityTab emailOf={id => users.find(u => u.id === id)?.email ?? (loading ? '…' : null)} onOpen={openAccount} />}

      {tab === 'accounts' && (<>
      {/* Stats row */}
      <div className="mb-6 grid grid-cols-2 gap-3 sm:grid-cols-4 lg:grid-cols-7">
        <StatCard label="Nutzer gesamt"    value={stats.total} />
        <StatCard label="Free"             value={stats.free}    color="text-gray-700 dark:text-gray-300" />
        <StatCard label="Starter"          value={stats.starter} color="text-blue-600 dark:text-blue-400" />
        <StatCard label="Pro"              value={stats.pro}     color="text-yellow-700 dark:text-yellow-400" />
        <StatCard label="Monatliche Nutzung" value={stats.usage} sub="Bilder gesamt" />
        <StatCard label="Aktive Abos"      value={stats.withSub} color="text-green-600 dark:text-green-400" />
        <StatCard label="Fast am Limit"    value={stats.nearLimit} color={stats.nearLimit > 0 ? 'text-red-500' : 'text-gray-900 dark:text-white'} sub="≥ 90 %" />
      </div>

      {/* Toolbar */}
      <div className="mb-4 flex flex-wrap items-center gap-2">
        {/* Search */}
        <div className="relative flex-1 min-w-[200px]">
          <svg className="pointer-events-none absolute left-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-gray-500 dark:text-gray-400" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
            <path strokeLinecap="round" strokeLinejoin="round" d="M21 21l-6-6m2-5a7 7 0 11-14 0 7 7 0 0114 0z" />
          </svg>
          <input
            type="text"
            placeholder="E-Mail, Name suchen…"
            value={search}
            onChange={e => setSearch(e.target.value)}
            className="w-full rounded-lg border border-gray-200 bg-white py-2 pl-9 pr-3 text-xs text-gray-800 placeholder-gray-500 focus:border-indigo-400 focus:outline-none focus:ring-1 focus:ring-indigo-400 dark:border-gray-700 dark:bg-gray-800 dark:text-gray-200 dark:placeholder-gray-400"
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
                  : 'bg-white text-gray-600 hover:bg-gray-50 dark:bg-gray-800 dark:text-gray-400 dark:hover:bg-gray-700 dark:hover:text-gray-200'
              }`}
            >
              {p === 'ALL' ? 'Alle' : p}
            </button>
          ))}
        </div>

        <span className="ml-auto text-xs text-gray-500 dark:text-gray-400">{filtered.length} Nutzer</span>
      </div>

      {/* Main area: table + detail panel */}
      <div className="flex flex-col items-stretch gap-4 lg:flex-row lg:items-start">

        {/* Table */}
        <div className="min-w-0 flex-1 overflow-x-auto rounded-xl border border-gray-200 dark:border-gray-700 bg-white dark:bg-gray-800">
          {loading ? (
            <div className="flex items-center justify-center py-16">
              <svg className="h-6 w-6 animate-spin text-indigo-600 dark:text-indigo-400" viewBox="0 0 24 24" fill="none">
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
                    <td colSpan={8} className="py-12 text-center text-sm text-gray-500 dark:text-gray-400">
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
                      onClick={() => { if (!busy) setSelected(isSelected ? null : u) }}
                      className={`${busy ? 'cursor-wait' : 'cursor-pointer'} border-b border-gray-100 dark:border-gray-700/50 transition-colors last:border-0
                        ${isSelected
                          ? 'bg-indigo-50 dark:bg-indigo-900/20'
                          : 'hover:bg-gray-50 dark:hover:bg-gray-700/30'}`}
                    >
                      {/* Email */}
                      <td className="px-3 py-2.5">
                        <button type="button" data-account={u.id} aria-expanded={isSelected} className="block max-w-[180px] truncate text-left text-xs font-medium text-gray-800 dark:text-gray-200">{u.email}</button>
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
                        <span className="text-[10px] text-gray-600 dark:text-gray-400">{usedTotal} / {u.monthlyLimit}</span>
                      </td>
                      {/* Credits */}
                      <td className="px-3 py-2.5 text-xs text-gray-600 dark:text-gray-400">{u.monthlyRemaining}</td>
                      {/* Registriert */}
                      <td className="px-3 py-2.5 text-xs text-gray-600 dark:text-gray-400 whitespace-nowrap">{fmt(u.registeredAt)}</td>
                      {/* Letzter Login */}
                      <td className="px-3 py-2.5 text-xs text-gray-600 dark:text-gray-400 whitespace-nowrap">{fmt(u.lastLoginAt)}</td>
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
                          {(u.stripeSubscriptionId || u.apiKeySubscriptionId) &&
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
            key={selected.id}
            user={selected}
            onClose={() => {
              document.querySelector<HTMLButtonElement>(`[data-account="${selected.id}"]`)?.focus()
              setSelected(null)
            }}
            onUpdate={handleUserUpdate}
            onRemoved={handleUserRemoved}
            onBusy={setBusy}
          />
        )}
      </div>
      </>)}
    </div>
  )
}
