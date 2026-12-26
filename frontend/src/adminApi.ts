// Calls of the admin panel. A refused call throws an Error that carries the server's code.
import type { AdminUser } from './api'

export interface AdminAccount extends AdminUser {
  subscriptionCancelAt: string | null
  /** A subscription the API key holds on its own, apart from the account's. */
  apiKeySubscriptionId: string | null
  /** This month's free HD download; only FREE accounts can use it. */
  hdCreditAvailable: boolean
}

export interface Finding {
  type: string
  userId: string | null
  email: string | null
  subscriptionId: string | null
  detail: string | null
}

export interface StripeSubscription {
  id: string
  status: string
  plan: string | null
  stored: boolean
  currentPeriodEnd: string | null
  cancelAtPeriodEnd: boolean
  url: string
}

export interface StripeView {
  customerId: string | null
  storedSubscriptionId: string | null
  subscriptions: StripeSubscription[]
}

export interface SystemStatus {
  components: Record<string, 'up' | 'down' | 'off'>
  storage: { freeBytes?: number; totalBytes?: number }
  queue: { running: number; waiting: number; threads: number }
  settings: Record<string, boolean>
  trustedProxies: string
  yourIp: string
  directIp: string
}

export interface Activity {
  events: { id: string; at: string; type: string; outcome: string; userId: string | null; actorId: string | null }[]
  days: { id: string; day: string; source: string; images: number }[]
}

async function call<T>(method: string, path: string, body?: object): Promise<T> {
  const res = await fetch(`/api/v1/admin/${path}`, {
    method,
    credentials: 'include',
    headers: body ? { 'Content-Type': 'application/json' } : undefined,
    body: body ? JSON.stringify(body) : undefined,
  })
  if (!res.ok) {
    const data = await res.json().catch(() => ({}))
    throw new Error(data.error || `HTTP_${res.status}`)
  }
  return (res.status === 204 ? undefined : await res.json()) as T
}

const user = (id: string) => `users/${id}`

export const adminApi = {
  users: () => call<AdminAccount[]>('GET', 'users'),
  user: (id: string) => call<AdminAccount>('GET', user(id)),
  changePlan: (id: string, plan: string) => call<AdminAccount>('PATCH', `${user(id)}/plan`, { plan }),
  setLocked: (id: string, locked: boolean, reason?: string) =>
    call<AdminAccount>('PATCH', `${user(id)}/lock`, { locked, reason: reason ?? null }),
  remove: (id: string) => call<void>('DELETE', user(id)),
  restore: (id: string) => call<AdminAccount>('POST', `${user(id)}/restore`),
  purge: (id: string, email: string) => call<void>('DELETE', `${user(id)}/permanent`, { email }),
  resetUsage: (id: string) => call<AdminAccount>('POST', `${user(id)}/reset-usage`),
  resetHd: (id: string) => call<AdminAccount>('POST', `${user(id)}/reset-hd`),
  resendVerification: (id: string) => call<AdminAccount>('POST', `${user(id)}/resend-verification`),
  passwordReset: (id: string) => call<AdminAccount>('POST', `${user(id)}/password-reset`),
  revokeKey: (id: string) => call<AdminAccount>('DELETE', `${user(id)}/api-key`),
  stripe: (id: string) => call<StripeView>('GET', `${user(id)}/stripe`),
  applyStripe: (id: string) => call<AdminAccount>('POST', `${user(id)}/stripe/apply`),
  attention: () => call<Finding[]>('GET', 'attention'),
  compare: () => call<Finding[]>('POST', 'stripe/compare'),
  system: () => call<SystemStatus>('GET', 'system'),
  activity: () => call<Activity>('GET', 'activity'),
}

const ERRORS: Record<string, string> = {
  HAS_SUBSCRIPTION: 'Das Konto hat ein Abo. Den Plan bestimmt Stripe.',
  ADMIN_ACCOUNT: 'Admin-Konten können weder gesperrt noch gelöscht werden.',
  STRIPE_ERROR: 'Stripe hat nicht geantwortet oder abgelehnt. Bitte den Stripe-Stand prüfen.',
  NOT_DELETED: 'Nur gelöschte Konten können endgültig entfernt werden.',
  EMAIL_MISMATCH: 'Die E-Mail-Adresse stimmt nicht.',
  ALREADY_VERIFIED: 'Die Adresse ist schon bestätigt.',
  MAIL_OFF: 'Der E-Mail-Versand ist nicht eingerichtet.',
  MAIL_FAILED: 'Die Mail ging nicht raus, der Mailversand meldet einen Fehler. Ein früher verschickter Link gilt nicht mehr.',
  DELETED: 'Das Konto ist gelöscht.',
  NO_KEY: 'Das Konto hat keinen API-Key.',
  KEY_SUBSCRIPTION: 'Der API-Key hat ein eigenes Abo. Das muss zuerst in Stripe geklärt werden.',
  UNKNOWN_PRICE: 'Stripe nennt einen Preis, den die Anwendung nicht kennt. Nichts wurde geändert.',
  NOT_FOUND: 'Das Konto gibt es nicht mehr.',
}

export function errorText(error: unknown): string {
  const code = error instanceof Error ? error.message : ''
  return ERRORS[code] ?? `Das hat nicht geklappt (${code || 'unbekannter Fehler'}).`
}
