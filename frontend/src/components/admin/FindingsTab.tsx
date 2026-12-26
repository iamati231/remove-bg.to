import { useEffect, useState } from 'react'
import { adminApi, errorText } from '../../adminApi'
import type { Finding } from '../../adminApi'
import { button, card, errorBox, heading } from './shared'

const TITLES: Record<string, string> = {
  DOUBLE_SUBSCRIPTION: 'Doppeltes Abo',
  OVERDUE: 'Zahlung überfällig',
  BILLED_WHILE_DISABLED: 'Abbuchung trotz Sperre oder Löschung',
  PLAN_MISMATCH: 'Plan passt nicht zum Abo',
  NO_ACCOUNT: 'Abo ohne Konto',
  STALE_SUBSCRIPTION: 'Gespeichertes Abo läuft nicht mehr',
  DISABLED_WITH_SUBSCRIPTION: 'Gesperrt oder gelöscht, Abo nicht gekündigt',
  PAID_WITHOUT_SUBSCRIPTION: 'Bezahlplan ohne Abo',
  FREE_WITH_SUBSCRIPTION: 'FREE trotz Abo',
  KEY_PLAN_MISMATCH: 'API-Key hat einen anderen Plan',
}

function List({ findings, onOpen }: { findings: Finding[]; onOpen: (userId: string) => void }) {
  if (findings.length === 0) return <p className="text-sm text-gray-500 dark:text-gray-400">Nichts gefunden.</p>
  return (
    <ul className="divide-y divide-gray-100 dark:divide-gray-700">
      {findings.map((f, i) => (
        <li key={`${f.type}-${f.userId}-${f.subscriptionId}-${i}`} className="flex flex-wrap items-center gap-x-3 gap-y-1 py-2 text-xs">
          <span className="font-semibold text-gray-900 dark:text-white">{TITLES[f.type] ?? f.type}</span>
          <span className="min-w-0 break-all text-gray-600 dark:text-gray-300">{f.email ?? f.subscriptionId}</span>
          {f.detail && <span className="break-all text-gray-500 dark:text-gray-400">{f.detail}</span>}
          {f.userId && (
            <button className={`ml-auto ${button}`} onClick={() => onOpen(f.userId!)}>Konto öffnen</button>
          )}
        </li>
      ))}
    </ul>
  )
}

export function FindingsTab({ onOpen }: { onOpen: (userId: string) => void }) {
  const [local, setLocal] = useState<Finding[] | null>(null)
  const [stripe, setStripe] = useState<Finding[] | null>(null)
  const [busy, setBusy] = useState(false)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    adminApi.attention().then(setLocal).catch(e => setLoadError(errorText(e)))
  }, [])

  async function compare() {
    setBusy(true)
    setError(null)
    try {
      setStripe(await adminApi.compare())
    } catch (e) {
      setError(errorText(e))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="space-y-4">
      <section className={card}>
        <h2 className={heading}>Laut Datenbank</h2>
        {loadError ? <p role="alert" className={errorBox}>{loadError}</p>
          : local ? <List findings={local} onOpen={onOpen} /> : <p className="text-sm text-gray-500 dark:text-gray-400">Lädt…</p>}
      </section>
      <section className={card}>
        <h2 className={heading}>Abgleich mit Stripe</h2>
        <p className="mb-2 text-xs text-gray-500 dark:text-gray-400">
          Fragt alle nicht gekündigten Abos bei Stripe ab. Es wird nichts geändert.
        </p>
        <button className={button} disabled={busy} onClick={compare}>{busy ? 'Wird abgeglichen…' : 'Mit Stripe abgleichen'}</button>
        {error && <p role="alert" className={`mt-3 ${errorBox}`}>{error}</p>}
        {stripe && <div className="mt-3"><List findings={stripe} onOpen={onOpen} /></div>}
      </section>
    </div>
  )
}
