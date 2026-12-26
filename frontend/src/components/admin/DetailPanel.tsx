import { useEffect, useRef, useState } from 'react'
import { adminApi, errorText } from '../../adminApi'
import type { AdminAccount, StripeView } from '../../adminApi'
import { Row, UsageBar, button, dangerButton, fmt, fmtFull, heading, planColor } from './shared'

interface Props {
  user: AdminAccount
  onClose: () => void
  onUpdate: (updated: AdminAccount) => void
  onRemoved: (id: string) => void
  onBusy: (busy: boolean) => void
}

/** One account with everything an admin may do to it. Mounted per account, so no state carries over. */
export function DetailPanel({ user, onClose, onUpdate, onRemoved, onBusy }: Props) {
  const used = user.monthlyLimit - user.monthlyRemaining
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [lockReason, setLockReason] = useState(user.lockReason ?? '')
  const [stripe, setStripe] = useState<StripeView | null>(null)
  const [purgeOpen, setPurgeOpen] = useState(false)
  const [typed, setTyped] = useState('')
  const panel = useRef<HTMLElement>(null)
  const message = useRef<HTMLParagraphElement>(null)
  const acted = useRef(false)

  // Below the desktop width the panel sits under the whole table: bring it into view.
  useEffect(() => {
    if (!window.matchMedia('(min-width: 1024px)').matches) panel.current?.scrollIntoView({ block: 'start' })
    panel.current?.focus({ preventScroll: true })
    // The row may be as old as the list. An answer that arrives after an action is out of date.
    adminApi.user(user.id).then(fresh => { if (!acted.current) onUpdate(fresh) }).catch(() => {})
  }, [])

  // The message sits at the top; the button that caused it may be far below.
  useEffect(() => { message.current?.scrollIntoView({ block: 'nearest' }) }, [error, notice])

  /** Runs one action; asks first if there is a question. */
  async function run(action: () => Promise<void>, question?: string, done?: string) {
    if (question && !window.confirm(question)) return
    acted.current = true
    setBusy(true)
    onBusy(true)
    setError(null)
    setNotice(null)
    setStripe(null)
    try {
      await action()
      if (done) setNotice(done)
    } catch (e) {
      setError(errorText(e))
    } finally {
      setBusy(false)
      onBusy(false)
    }
  }

  const update = (request: Promise<AdminAccount>) => request.then(onUpdate)
  const subscribed = Boolean(user.stripeSubscriptionId || user.apiKeySubscriptionId)
  const lockQuestion = !subscribed ? 'Konto sperren?'
    : user.subscriptionCancelAt ? `Konto sperren? Das Abo ist zum ${fmt(user.subscriptionCancelAt)} gekündigt und läuft bis dahin weiter.`
    : 'Konto sperren? Das Abo läuft weiter und wird weiter abgebucht.'
  const name = user.firstName && user.lastName ? `${user.firstName} ${user.lastName}` : user.firstName ?? user.email

  return (
    <aside ref={panel} tabIndex={-1} aria-label={`Konto ${user.email}`} className="flex w-full shrink-0 scroll-mt-20 flex-col overflow-hidden rounded-xl border border-gray-200 bg-white dark:border-gray-700 dark:bg-gray-800 lg:sticky lg:top-20 lg:max-h-[calc(100vh-6rem)] lg:w-96">
      <div className="flex items-start justify-between gap-2 border-b border-gray-100 px-4 py-3 dark:border-gray-700">
        <div className="min-w-0">
          <p className="truncate text-sm font-semibold text-gray-900 dark:text-white">{name}</p>
          <p className="truncate text-xs text-gray-500 dark:text-gray-400">{user.email}</p>
        </div>
        <button onClick={onClose} disabled={busy} aria-label="Schließen" className="shrink-0 rounded-lg p-1 text-gray-500 hover:bg-gray-100 disabled:opacity-50 dark:text-gray-400 dark:hover:bg-gray-700">
          <svg className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2} aria-hidden="true">
            <path strokeLinecap="round" strokeLinejoin="round" d="M6 18L18 6M6 6l12 12" />
          </svg>
        </button>
      </div>

      <div className="flex-1 space-y-4 overflow-y-auto px-4 py-3 text-sm">
        {error && <p ref={message} role="alert" className="rounded-lg bg-red-50 px-3 py-2 text-xs text-red-700 dark:bg-red-900/20 dark:text-red-300">{error}</p>}
        {notice && <p ref={message} role="status" className="rounded-lg bg-green-50 px-3 py-2 text-xs text-green-800 dark:bg-green-900/20 dark:text-green-300">{notice}</p>}

        {user.deletedAt && (
          <div className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-xs text-red-700 dark:border-red-800 dark:bg-red-900/20 dark:text-red-400">
            Konto gelöscht am {fmtFull(user.deletedAt)}
          </div>
        )}

        <section>
          <h3 className={heading}>Konto</h3>
          <dl className="space-y-1.5">
            <Row label="Plan">
              <span className={`rounded-full px-2 py-0.5 text-xs font-semibold ${planColor(user.plan)}`}>{user.plan}</span>
              {user.admin && <span className="ml-1 rounded-full bg-purple-100 px-2 py-0.5 text-xs font-semibold text-purple-700 dark:bg-purple-900/40 dark:text-purple-300">ADMIN</span>}
              {user.locked && <span className="ml-1 rounded-full bg-red-100 px-2 py-0.5 text-xs font-semibold text-red-700 dark:bg-red-900/40 dark:text-red-300">GESPERRT</span>}
            </Row>
            {user.lockReason && <Row label="Sperrgrund"><span className="text-red-600 dark:text-red-400">{user.lockReason}</span></Row>}
            <Row label="E-Mail bestätigt">{user.emailVerified ? 'Ja' : 'Nein'}</Row>
            <Row label="Registriert">{fmtFull(user.registeredAt)}</Row>
            <Row label="Letzter Login">{fmtFull(user.lastLoginAt)}</Row>
          </dl>
        </section>

        <section>
          <h3 className={heading}>Nutzung (aktueller Monat)</h3>
          <div className="mb-2"><UsageBar used={used} limit={user.monthlyLimit} /></div>
          <dl className="space-y-1.5">
            <Row label="Verbleibend">{user.monthlyRemaining}</Row>
            <Row label="davon REST API">{user.monthlyUsageApi}</Row>
            <Row label="davon Web-App">{user.monthlyUsageUi}</Row>
            <Row label="HD-Credit">
              {user.plan !== 'FREE' ? `nicht nötig, ${user.plan} lädt immer in HD` : user.hdCreditAvailable ? 'verfügbar' : 'verbraucht'}
            </Row>
          </dl>
          <div className="mt-2 flex flex-wrap gap-2">
            <button className={button} disabled={busy} onClick={() => run(() => update(adminApi.resetUsage(user.id)), 'Verbrauch dieses Monats auf 0 setzen?', 'Kontingent zurückgesetzt.')}>
              Kontingent zurücksetzen
            </button>
            {user.plan === 'FREE' && !user.hdCreditAvailable && (
              <button className={button} disabled={busy} onClick={() => run(() => update(adminApi.resetHd(user.id)), 'HD-Credit dieses Monats zurückgeben?', 'HD-Credit zurückgegeben.')}>
                HD-Credit zurückgeben
              </button>
            )}
          </div>
        </section>

        {!user.deletedAt && (
          <section>
            <h3 className={heading}>Plan ändern</h3>
            {subscribed ? (
              <p className="text-xs text-gray-500 dark:text-gray-400">Das Konto hat ein Abo: Den Plan bestimmt Stripe.</p>
            ) : (
              <div className="flex gap-1.5">
                {(['FREE', 'STARTER', 'PRO'] as const).map(plan => (
                  <button
                    key={plan}
                    disabled={busy || user.plan === plan}
                    aria-pressed={user.plan === plan}
                    onClick={() => run(() => update(adminApi.changePlan(user.id, plan)), `Plan von ${user.plan} auf ${plan} ändern?`)}
                    className={`flex-1 ${user.plan === plan ? 'rounded-lg bg-indigo-600 py-1.5 text-xs font-semibold text-white' : button}`}
                  >
                    {plan}
                  </button>
                ))}
              </div>
            )}
          </section>
        )}

        <section>
          <h3 className={heading}>Abo</h3>
          <dl className="space-y-1.5">
            <Row label="Gespeichert">
              {user.stripeSubscriptionId
                ? <code className="break-all text-[10px]">{user.stripeSubscriptionId}</code>
                : 'Kein Abo'}
            </Row>
            {user.apiKeySubscriptionId && (
              <Row label="Abo des API-Keys"><code className="break-all text-[10px]">{user.apiKeySubscriptionId}</code></Row>
            )}
            {user.subscriptionCancelAt && <Row label="Gekündigt zum">{fmt(user.subscriptionCancelAt)}</Row>}
            <Row label="Stripe-Kunde">
              {user.stripeCustomerId ? <code className="break-all text-[10px]">{user.stripeCustomerId}</code> : '—'}
            </Row>
          </dl>
          <button className={`mt-2 ${button}`} disabled={busy} onClick={() => run(() => adminApi.stripe(user.id).then(setStripe))}>
            Stripe-Stand abrufen
          </button>
          {stripe && (
            <div className="mt-2 space-y-2">
              {stripe.subscriptions.length === 0 && <p className="text-xs text-gray-500 dark:text-gray-400">Stripe kennt kein laufendes Abo.</p>}
              {stripe.subscriptions.map(sub => (
                <div key={sub.id} className="rounded-lg border border-gray-200 p-2 text-xs text-gray-700 dark:border-gray-700 dark:text-gray-300">
                  <p className="font-semibold">{sub.plan ?? 'unbekannter Preis'} · {sub.status}{sub.stored ? ' · gespeichert' : ''}</p>
                  <p>
                    {sub.status === 'canceled' || sub.status === 'incomplete_expired' ? 'Beendet'
                      : sub.status === 'incomplete' ? 'Noch nicht bezahlt'
                      : `${sub.cancelAtPeriodEnd ? 'Endet am' : 'Läuft bis'} ${fmt(sub.currentPeriodEnd)}`}
                  </p>
                  <a href={sub.url} target="_blank" rel="noopener noreferrer" className="text-indigo-600 underline dark:text-indigo-400">
                    In Stripe öffnen
                  </a>
                </div>
              ))}
              <button
                className={button}
                disabled={busy}
                onClick={() => run(
                  () => update(adminApi.applyStripe(user.id)),
                  'Plan und Abo auf den Stripe-Stand setzen? Ohne laufendes Abo wird das Konto FREE.',
                  'Stripe-Stand übernommen.')}
              >
                Stand übernehmen
              </button>
            </div>
          )}
        </section>

        {user.apiKeyToken && (
          <section>
            <h3 className={heading}>API-Key</h3>
            <dl className="space-y-1.5">
              <Row label="Key"><code className="text-[10px]">{user.apiKeyToken}</code></Row>
              <Row label="Plan">
                <span className={`rounded-full px-2 py-0.5 text-xs font-semibold ${planColor(user.apiKeyPlan ?? '')}`}>{user.apiKeyPlan ?? '—'}</span>
              </Row>
              <Row label="API-Aufrufe">{user.apiKeyMonthlyUsage}</Row>
            </dl>
            <button
              className={`mt-2 ${dangerButton}`}
              disabled={busy}
              onClick={() => run(
                () => update(adminApi.revokeKey(user.id)),
                'API-Key widerrufen? Er funktioniert sofort nicht mehr; auf der API-Seite entsteht ein neuer.',
                'Key widerrufen.')}
            >
              Key widerrufen
            </button>
          </section>
        )}

        {!user.deletedAt && (
          <section>
            <h3 className={heading}>E-Mails</h3>
            <div className="flex flex-wrap gap-2">
              {!user.emailVerified && (
                <button className={button} disabled={busy} onClick={() => run(() => update(adminApi.resendVerification(user.id)), `Bestätigungsmail an ${user.email} senden?`, 'Mail gesendet.')}>
                  Bestätigung senden
                </button>
              )}
              <button className={button} disabled={busy} onClick={() => run(() => update(adminApi.passwordReset(user.id)), `Mail zum Zurücksetzen des Passworts an ${user.email} senden?`, 'Mail gesendet.')}>
                Passwort-Link senden
              </button>
            </div>
          </section>
        )}

        {!user.deletedAt && (!user.admin || user.locked) && (
          <section>
            <h3 className={heading}>Sperren</h3>
            {user.locked ? (
              <button className={button} disabled={busy} onClick={() => run(() => update(adminApi.setLocked(user.id, false)))}>
                Entsperren
              </button>
            ) : (
              <div className="space-y-2">
                <input
                  type="text"
                  aria-label="Sperrgrund"
                  placeholder="Sperrgrund (optional)"
                  value={lockReason}
                  onChange={e => setLockReason(e.target.value)}
                  className="w-full rounded-lg border border-gray-300 px-2.5 py-1.5 text-xs placeholder-gray-500 focus:border-indigo-400 focus:outline-none dark:border-gray-600 dark:bg-gray-700 dark:text-gray-200 dark:placeholder-gray-300"
                />
                <button
                  className={dangerButton}
                  disabled={busy}
                  onClick={() => run(
                    () => update(adminApi.setLocked(user.id, true, lockReason)),
                    lockQuestion)}
                >
                  Sperren
                </button>
              </div>
            )}
          </section>
        )}

        <section className="border-t border-gray-100 pt-3 dark:border-gray-700">
          <h3 className={heading}>Löschen</h3>
          {user.admin && !user.deletedAt ? (
            <p className="text-xs text-gray-500 dark:text-gray-400">Admin-Konten können weder gesperrt noch gelöscht werden.</p>
          ) : !user.deletedAt ? (
            <button
              className={dangerButton}
              disabled={busy}
              onClick={() => run(
                async () => {
                  await adminApi.remove(user.id)
                  await update(adminApi.user(user.id))
                },
                'Konto löschen? Ein laufendes Abo endet zum Periodenende. Das Konto kann wiederhergestellt werden.',
                'Konto gelöscht.')}
            >
              Konto löschen
            </button>
          ) : (
            <div className="space-y-2">
              <div className="flex flex-wrap gap-2">
                <button className={button} disabled={busy} onClick={() => run(() => update(adminApi.restore(user.id)).then(() => { setPurgeOpen(false); setTyped('') }), undefined, 'Konto wiederhergestellt. Ein gekündigtes Abo bleibt gekündigt.')}>
                  Wiederherstellen
                </button>
                {!user.admin && (
                  <button className={dangerButton} disabled={busy} aria-expanded={purgeOpen} onClick={() => { setPurgeOpen(!purgeOpen); setTyped('') }}>
                    Endgültig löschen…
                  </button>
                )}
              </div>
              {purgeOpen && (
                <form
                  className="space-y-2"
                  onSubmit={e => {
                    e.preventDefault()
                    void run(() => adminApi.purge(user.id, typed.trim()).then(() => onRemoved(user.id)))
                  }}
                >
                  <p className="text-xs text-red-600 dark:text-red-400">
                    Abos enden sofort, Konto und API-Key werden entfernt. Rechnungen bleiben bei Stripe. Nicht rückgängig zu machen.
                  </p>
                  <label className="block text-xs text-gray-600 dark:text-gray-300">
                    Zum Bestätigen die E-Mail-Adresse eintippen
                    <input
                      type="text"
                      value={typed}
                      onChange={e => setTyped(e.target.value)}
                      autoComplete="off"
                      className="mt-1 w-full rounded-lg border border-gray-300 px-2.5 py-1.5 text-xs dark:border-gray-600 dark:bg-gray-700 dark:text-gray-200"
                    />
                  </label>
                  <button
                    type="submit"
                    disabled={busy || typed.trim().toLowerCase() !== user.email.toLowerCase()}
                    className="w-full rounded-lg bg-red-600 py-1.5 text-xs font-semibold text-white hover:bg-red-700 disabled:opacity-50"
                  >
                    Endgültig löschen
                  </button>
                </form>
              )}
            </div>
          )}
        </section>
      </div>
    </aside>
  )
}
