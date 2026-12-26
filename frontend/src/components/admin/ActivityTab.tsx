import { useEffect, useState } from 'react'
import { adminApi, errorText } from '../../adminApi'
import type { Activity } from '../../adminApi'
import { button, card, errorBox, fmtFull, heading } from './shared'

const EVENTS: Record<string, string> = {
  ADMIN_PLAN: 'Plan geändert',
  ADMIN_LOCK: 'Konto gesperrt',
  ADMIN_UNLOCK: 'Konto entsperrt',
  ADMIN_DELETE: 'Konto gelöscht',
  ADMIN_RESTORE: 'Konto wiederhergestellt',
  ADMIN_PURGE: 'Konto endgültig entfernt',
  ADMIN_RESET_USAGE: 'Kontingent zurückgesetzt',
  ADMIN_RESET_HD: 'HD-Credit zurückgegeben',
  ADMIN_MAIL_VERIFY: 'Bestätigungsmail gesendet',
  ADMIN_MAIL_RESET: 'Passwort-Mail gesendet',
  ADMIN_KEY_REVOKE: 'API-Key widerrufen',
  ADMIN_STRIPE_APPLY: 'Stripe-Stand übernommen',
  'checkout.session.completed': 'Stripe: Kauf abgeschlossen',
  'customer.subscription.updated': 'Stripe: Abo geändert',
  'customer.subscription.deleted': 'Stripe: Abo beendet',
  'customer.subscription.pending_update_applied': 'Stripe: Planwechsel bezahlt',
  'customer.subscription.pending_update_expired': 'Stripe: Planwechsel verfallen',
}
const SOURCES: Record<string, string> = { web: 'Web-App', guest: 'Gäste', api: 'REST API' }

export function ActivityTab({ emailOf, onOpen }: { emailOf: (userId: string) => string | null; onOpen: (userId: string) => void }) {
  const [activity, setActivity] = useState<Activity | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    adminApi.activity().then(setActivity).catch(e => setError(errorText(e)))
  }, [])

  if (error) return <p role="alert" className={errorBox}>{error}</p>
  if (!activity) return <p className="text-sm text-gray-500 dark:text-gray-400">Lädt…</p>

  const days = [...new Set(activity.days.map(d => d.day))].sort().reverse()
  const images = (day: string, source: string) => activity.days.find(d => d.day === day && d.source === source)?.images ?? 0

  return (
    <div className="space-y-4">
      <section className={`${card} overflow-x-auto`}>
        <h2 className={heading}>Bilder pro Tag (30 Tage, UTC)</h2>
        {days.length === 0 ? (
          <p className="text-sm text-gray-500 dark:text-gray-400">Noch nichts gezählt.</p>
        ) : (
          <table className="w-full max-w-md text-xs text-gray-700 dark:text-gray-300">
            <thead>
              <tr className="text-gray-500 dark:text-gray-400">
                <th scope="col" className="py-1 text-left font-semibold">Tag</th>
                {Object.values(SOURCES).map(label => <th key={label} scope="col" className="py-1 text-right font-semibold">{label}</th>)}
              </tr>
            </thead>
            <tbody>
              {days.map(day => (
                <tr key={day} className="border-t border-gray-100 dark:border-gray-700">
                  <th scope="row" className="py-1 text-left font-normal">{new Date(`${day}T00:00:00Z`).toLocaleDateString('de-DE', { timeZone: 'UTC' })}</th>
                  {Object.keys(SOURCES).map(source => <td key={source} className="py-1 text-right tabular-nums">{images(day, source)}</td>)}
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>
      <section className={card}>
        <h2 className={heading}>Ereignisse (die letzten 200)</h2>
        {activity.events.length === 0 ? (
          <p className="text-sm text-gray-500 dark:text-gray-400">Noch keine.</p>
        ) : (
          <ul className="divide-y divide-gray-100 dark:divide-gray-700">
            {activity.events.map(event => (
              <li key={event.id} className="flex flex-wrap items-center gap-x-3 gap-y-1 py-2 text-xs">
                <span className="tabular-nums text-gray-500 dark:text-gray-400">{fmtFull(event.at)}</span>
                <span className="font-semibold text-gray-900 dark:text-white">{EVENTS[event.type] ?? event.type}</span>
                {event.outcome !== 'ok' && <span className="text-red-600 dark:text-red-400">{event.outcome === 'error' ? 'Fehler' : event.outcome}</span>}
                {event.userId && <span className="min-w-0 break-all text-gray-600 dark:text-gray-300">{emailOf(event.userId) ?? 'entferntes Konto'}</span>}
                {event.userId && emailOf(event.userId) && (
                  <button className={`ml-auto ${button}`} onClick={() => onOpen(event.userId!)}>Konto öffnen</button>
                )}
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  )
}
