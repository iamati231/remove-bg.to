const GA_ID = 'G-G4XTS1WW7G'

// ── Consent status ────────────────────────────────────────────────────────────

export type ConsentStatus = 'accepted' | 'rejected' | null

export function getConsentStatus(): ConsentStatus {
  return localStorage.getItem('cookie_consent') as ConsentStatus
}

export function setConsentStatus(status: 'accepted' | 'rejected') {
  localStorage.setItem('cookie_consent', status)
}

// ── Consent Mode v2 – Basic Mode ──────────────────────────────────────────────
//
// Basic Mode: GA script is NEVER loaded without explicit consent.
// No cookieless pings, no behavioral modeling — zero data sent to Google
// until the user accepts. This is the legally safe choice under DSGVO/DSK.

function loadGA() {
  if (document.getElementById('ga-script')) return
  window.dataLayer = window.dataLayer || []
  function gtag(...args: unknown[]) { window.dataLayer.push(args) }
  window.gtag = gtag
  gtag('js', new Date())
  gtag('config', GA_ID, { send_page_view: false })
  const script = document.createElement('script')
  script.id    = 'ga-script'
  script.async = true
  script.src   = `https://www.googletagmanager.com/gtag/js?id=${GA_ID}`
  document.head.appendChild(script)
}

/**
 * Call once at app startup.
 * Only loads GA if the user has previously accepted cookies.
 * If no decision was made yet or cookies were rejected: nothing happens.
 */
export function initConsentMode() {
  if (getConsentStatus() === 'accepted') {
    loadGA()
  }
}

/** Called when user clicks "Akzeptieren" in the cookie banner. */
export function grantAnalyticsConsent() {
  loadGA()
}

/** Called when user clicks "Ablehnen" or revokes consent. */
export function denyAnalyticsConsent() {
  // GA was never loaded — nothing to do.
  // If the user revokes previously given consent, signal the denial.
  if (typeof window.gtag === 'function') {
    window.gtag('consent', 'update', { analytics_storage: 'denied' })
  }
}

// ── Event tracking ────────────────────────────────────────────────────────────

export function trackPageView(path: string) {
  if (typeof window.gtag === 'function') {
    window.gtag('event', 'page_view', { page_path: path })
  }
}

export function trackEvent(eventName: string, params?: Record<string, unknown>) {
  if (typeof window.gtag === 'function') {
    window.gtag('event', eventName, params ?? {})
  }
}

// ── TypeScript global declarations ────────────────────────────────────────────

declare global {
  interface Window {
    dataLayer: unknown[]
    gtag: (...args: unknown[]) => void
  }
}
