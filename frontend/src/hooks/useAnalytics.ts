const GA_ID = 'G-G4XTS1WW7G'

export function loadGoogleAnalytics() {
  if (document.getElementById('ga-script')) return // already loaded

  const script = document.createElement('script')
  script.id = 'ga-script'
  script.async = true
  script.src = `https://www.googletagmanager.com/gtag/js?id=${GA_ID}`
  document.head.appendChild(script)

  window.dataLayer = window.dataLayer || []
  function gtag(...args: unknown[]) { window.dataLayer.push(args) }
  window.gtag = gtag
  gtag('js', new Date())
  gtag('config', GA_ID)
}

export function trackPageView(path: string) {
  if (typeof window.gtag === 'function') {
    window.gtag('event', 'page_view', { page_path: path })
  }
}

// Consent-Status
export type ConsentStatus = 'accepted' | 'rejected' | null

export function getConsentStatus(): ConsentStatus {
  return localStorage.getItem('cookie_consent') as ConsentStatus
}

export function setConsentStatus(status: 'accepted' | 'rejected') {
  localStorage.setItem('cookie_consent', status)
}

// TypeScript global declarations
declare global {
  interface Window {
    dataLayer: unknown[]
    gtag: (...args: unknown[]) => void
  }
}
