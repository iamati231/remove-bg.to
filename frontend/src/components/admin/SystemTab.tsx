import { useCallback, useEffect, useState } from 'react'
import { adminApi, errorText } from '../../adminApi'
import type { SystemStatus } from '../../adminApi'
import { Row, button, card, errorBox, heading } from './shared'

const PARTS: Record<string, string> = { worker: 'Worker (Bildverarbeitung)', redis: 'Redis', database: 'Datenbank', mail: 'E-Mail-Versand' }
const STATES = { up: 'läuft', down: 'nicht erreichbar', off: 'nicht eingerichtet' }
const SETTINGS: Record<string, string> = {
  stripeSecretKey: 'Stripe: geheimer Schlüssel',
  stripeWebhookSecret: 'Stripe: Webhook-Secret',
  stripeStarterPrice: 'Stripe: Preis Starter',
  stripeProPrice: 'Stripe: Preis Pro',
  workerSecret: 'Worker-Secret',
  sentry: 'Sentry',
  secureCookie: 'Sicheres Cookie (nur HTTPS)',
  emailVerification: 'E-Mail-Bestätigung',
  swagger: 'Swagger-Oberfläche',
}

const gb = (bytes?: number) => (bytes === undefined ? '—' : `${(bytes / 1e9).toLocaleString('de-DE', { maximumFractionDigits: 1 })} GB`)

export function SystemTab() {
  const [status, setStatus] = useState<SystemStatus | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    setError(null)
    adminApi.system().then(setStatus).catch(e => setError(errorText(e)))
  }, [])
  useEffect(load, [load])

  if (error) return <p role="alert" className={errorBox}>{error}</p>
  if (!status) return <p className="text-sm text-gray-500 dark:text-gray-400">Lädt…</p>

  return (
    <div className="grid gap-4 md:grid-cols-2">
      <section className={card}>
        <h2 className={heading}>Dienste</h2>
        <dl className="space-y-1.5">
          {Object.entries(status.components).map(([part, state]) => (
            <Row key={part} label={PARTS[part] ?? part}>
              <span className={state === 'down' ? 'text-red-600 dark:text-red-400' : ''}>{part === 'mail' && state === 'up' ? 'eingerichtet' : STATES[state]}</span>
            </Row>
          ))}
          <Row label="Aufträge in Arbeit">{status.queue.running} von {status.queue.threads}</Row>
          <Row label="Wartend">{status.queue.waiting}</Row>
          <Row label="Speicher frei">{gb(status.storage.freeBytes)} von {gb(status.storage.totalBytes)}</Row>
        </dl>
        <button className={`mt-3 ${button}`} onClick={load}>Neu laden</button>
      </section>
      <section className={card}>
        <h2 className={heading}>Einstellungen</h2>
        <dl className="space-y-1.5">
          {Object.entries(status.settings).map(([key, on]) => (
            <Row key={key} label={SETTINGS[key] ?? key}>{on ? 'gesetzt' : 'nicht gesetzt'}</Row>
          ))}
        </dl>
      </section>
      <section className={card}>
        <h2 className={heading}>Erkannte IP-Adresse</h2>
        <dl className="space-y-1.5">
          <Row label="Deine Adresse">{status.yourIp}</Row>
          <Row label="Direkter Absender">{status.directIp}</Row>
          <Row label="Vertraute Proxys">{status.trustedProxies || '—'}</Row>
        </dl>
        <p className="mt-2 text-xs text-gray-500 dark:text-gray-400">
          Steht bei „Deine Adresse“ nicht deine eigene, sondern die des Proxys, fehlt er in APP_TRUSTED_PROXIES.
        </p>
      </section>
    </div>
  )
}
