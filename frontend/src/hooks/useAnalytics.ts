const GA_ID = 'G-G4XTS1WW7G'

// ── Consent status ────────────────────────────────────────────────────────────

export type ConsentStatus = 'accepted' | 'rejected' | null

export function getConsentStatus(): ConsentStatus {
  return localStorage.getItem('cookie_consent') as ConsentStatus
}

export function setConsentStatus(status: 'accepted' | 'rejected') {
  localStorage.setItem('cookie_consent', status)
}

// ── Consent Mode v2 ───────────────────────────────────────────────────────────

/**
 * Initialize Google Consent Mode v2 and load the GA script.
 * Call once at app startup. Sets all consent types to 'denied' by default.
 * If the user already accepted previously, consent is immediately granted.
 */
export function initConsentMode() {
  window.dataLayer = window.dataLayer || []
  function gtag(...args: unknown[]) { window.dataLayer.push(args) }
  window.gtag = gtag

  // Default: all denied (required for DSGVO / Consent Mode v2)
  gtag('consent', 'default', {
    analytics_storage:    'denied',
    ad_storage:           'denied',
    ad_user_data:         'denied',
    ad_personalization:   'denied',
    wait_for_update:      500,
  })

  // Load GA script — it will respect the consent defaults above
  if (!document.getElementById('ga-script')) {
    const script = document.createElement('script')
    script.id    = 'ga-script'
    script.async = true
    script.src   = `https://www.googletagmanager.com/gtag/js?id=${GA_ID}`
    document.head.appendChild(script)
  }

  gtag('js', new Date())
  gtag('config', GA_ID, { send_page_view: false })

  // Restore previous consent decision
  if (getConsentStatus() === 'accepted') {
    grantAnalyticsConsent()
  }
}

/** Called when user clicks "Akzeptieren" in the cookie banner. */
export function grantAnalyticsConsent() {
  if (typeof window.gtag === 'function') {
    window.gtag('consent', 'update', {
      analytics_storage: 'granted',
    })
  }
}

/** Called when user clicks "Ablehnen" or revokes consent. */
export function denyAnalyticsConsent() {
  if (typeof window.gtag === 'function') {
    window.gtag('consent', 'update', {
      analytics_storage: 'denied',
    })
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
