import { useNavigate, useParams } from 'react-router-dom'
import { setConsentStatus, denyAnalyticsConsent } from '../hooks/useAnalytics'

export function DatenschutzPage() {
  const navigate = useNavigate()
  const { lang = 'de' } = useParams<{ lang: string }>()

  const revokeConsent = () => {
    setConsentStatus('rejected')
    denyAnalyticsConsent()
    alert(lang === 'de' ? 'Deine Zustimmung wurde widerrufen.' : 'Your consent has been revoked.')
  }

  if (lang !== 'de') {
    return (
      <div className="mx-auto max-w-3xl px-4 pt-10 sm:px-6">
        <button
          onClick={() => navigate(`/${lang}`)}
          className="mb-6 flex items-center gap-1.5 text-sm text-gray-500 hover:text-gray-700 dark:text-gray-400 dark:hover:text-gray-200"
        >
          <svg className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
            <path strokeLinecap="round" strokeLinejoin="round" d="M15 19l-7-7 7-7" />
          </svg>
          Back
        </button>

        <h1 className="text-3xl font-extrabold text-gray-900 dark:text-white mb-2">Privacy Policy</h1>
        <p className="text-sm text-gray-500 dark:text-gray-400 mb-10">Last updated: April 2025</p>

        <div className="prose prose-sm max-w-none dark:prose-invert space-y-8 text-gray-700 dark:text-gray-300">

          <section>
            <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">1. Controller</h2>
            <p>
              The controller responsible for data processing on this website is:<br />
              <strong>Atakan Isik</strong><br />
              Mülheim an der Ruhr<br />
              Email: <a href="mailto:info@remove-bg.to" className="text-indigo-600 dark:text-indigo-400 hover:underline">info@remove-bg.to</a>
            </p>
          </section>

          <section>
            <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">2. Data Collected & Purpose</h2>
            <p>
              We only process personal data to the extent necessary to provide our services:
            </p>
            <ul className="list-disc pl-5 space-y-1 mt-2">
              <li><strong>Uploaded images:</strong> Processed solely for background removal and automatically deleted from the server after 30 minutes. No permanent storage or sharing takes place.</li>
              <li><strong>Account data (email, password hash):</strong> For registered users for authentication and subscription management.</li>
              <li><strong>Payment data:</strong> Processed exclusively via Stripe. We do not store credit card data.</li>
            </ul>
          </section>

          <section>
            <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">3. Google Analytics</h2>
            <p>
              With your consent, we use <strong>Google Analytics 4</strong> (Google Ireland Limited, Gordon House, Barrow Street, Dublin 4, Ireland) to analyze user behavior on our website.
            </p>
            <p className="mt-2">
              Google Analytics uses cookies and collects data including:
            </p>
            <ul className="list-disc pl-5 space-y-1 mt-2">
              <li>Pages visited and time spent</li>
              <li>Device, browser and operating system</li>
              <li>Approximate location (country/city, no precise position)</li>
              <li>Traffic source (e.g. search engine, direct)</li>
            </ul>
            <p className="mt-2">
              Data is transmitted to Google servers in the US. Google is certified under the EU-US Data Privacy Framework.
            </p>
            <p className="mt-2">
              We use <strong>Consent Mode v2 (Basic)</strong>: Google Analytics is only loaded after you have given your consent. If you decline, no data whatsoever is sent to Google.
            </p>
            <p className="mt-2">
              Legal basis: Art. 6(1)(a) GDPR (consent).
            </p>
            <p className="mt-3">
              You can revoke your consent at any time:
            </p>
            <button
              onClick={revokeConsent}
              className="mt-2 rounded-lg border border-red-300 px-4 py-2 text-xs font-semibold text-red-600 hover:bg-red-50 hover:text-red-700 dark:border-red-700 dark:text-red-400 dark:hover:bg-red-900/20 transition-colors"
            >
              Revoke Consent
            </button>
          </section>

          <section>
            <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">4. Stripe (Payment Processing)</h2>
            <p>
              For subscription management we use <strong>Stripe</strong> (Stripe Payments Europe, Ltd., 1 Grand Canal Street Lower, Dublin 2, Ireland). Stripe processes payment data in accordance with its own privacy policy: <a href="https://stripe.com/privacy" target="_blank" rel="noopener noreferrer" className="text-indigo-600 dark:text-indigo-400 hover:underline">stripe.com/privacy</a>.
            </p>
          </section>

          <section>
            <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">5. Your Rights</h2>
            <p>Under the GDPR you have the following rights:</p>
            <ul className="list-disc pl-5 space-y-1 mt-2">
              <li><strong>Access</strong> to stored data (Art. 15 GDPR)</li>
              <li><strong>Rectification</strong> of inaccurate data (Art. 16 GDPR)</li>
              <li><strong>Erasure</strong> of your data (Art. 17 GDPR)</li>
              <li><strong>Objection</strong> to processing (Art. 21 GDPR)</li>
              <li><strong>Data portability</strong> (Art. 20 GDPR)</li>
              <li><strong>Withdrawal</strong> of consent (Art. 7(3) GDPR)</li>
            </ul>
            <p className="mt-2">
              For requests contact: <a href="mailto:info@remove-bg.to" className="text-indigo-600 dark:text-indigo-400 hover:underline">info@remove-bg.to</a>
            </p>
            <p className="mt-2">
              You also have the right to lodge a complaint with a data protection supervisory authority.
            </p>
          </section>

          <section>
            <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">6. Cookies</h2>
            <p>
              We use technically necessary cookies for authentication (JWT session) and — with your consent — cookies from Google Analytics. Technically necessary cookies cannot be rejected as they are required for the website to function.
            </p>
          </section>

          <section>
            <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">7. Hosting</h2>
            <p>
              This website is hosted on a server in Germany (Hetzner Online GmbH). Server logs are processed on the basis of Art. 6(1)(f) GDPR (legitimate interest in the security and stability of operations).
            </p>
          </section>

        </div>
      </div>
    )
  }

  return (
    <div className="mx-auto max-w-3xl px-4 pt-10 sm:px-6">
      <button
        onClick={() => navigate(`/${lang}`)}
        className="mb-6 flex items-center gap-1.5 text-sm text-gray-500 hover:text-gray-700 dark:text-gray-400 dark:hover:text-gray-200"
      >
        <svg className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
          <path strokeLinecap="round" strokeLinejoin="round" d="M15 19l-7-7 7-7" />
        </svg>
        Zurück
      </button>

      <h1 className="text-3xl font-extrabold text-gray-900 dark:text-white mb-2">Datenschutzerklärung</h1>
      <p className="text-sm text-gray-500 dark:text-gray-400 mb-10">Stand: April 2025</p>

      <div className="prose prose-sm max-w-none dark:prose-invert space-y-8 text-gray-700 dark:text-gray-300">

        <section>
          <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">1. Verantwortlicher</h2>
          <p>
            Verantwortlich für die Datenverarbeitung auf dieser Website ist:<br />
            <strong>Atakan Isik</strong><br />
            Mülheim an der Ruhr<br />
            E-Mail: <a href="mailto:info@remove-bg.to" className="text-indigo-600 dark:text-indigo-400 hover:underline">info@remove-bg.to</a>
          </p>
        </section>

        <section>
          <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">2. Erhobene Daten & Zweck</h2>
          <p>
            Wir verarbeiten personenbezogene Daten nur soweit dies für die Bereitstellung unserer Dienste erforderlich ist:
          </p>
          <ul className="list-disc pl-5 space-y-1 mt-2">
            <li><strong>Hochgeladene Bilder:</strong> Werden ausschließlich zur Hintergrundentfernung verarbeitet und automatisch nach 30 Minuten vom Server gelöscht. Es findet keine dauerhafte Speicherung oder Weitergabe statt.</li>
            <li><strong>Konto-Daten (E-Mail, Passwort-Hash):</strong> Für registrierte Nutzer zur Authentifizierung und Verwaltung des Abonnements.</li>
            <li><strong>Zahlungsdaten:</strong> Werden ausschließlich über Stripe verarbeitet. Wir speichern keine Kreditkartendaten.</li>
          </ul>
        </section>

        <section>
          <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">3. Google Analytics</h2>
          <p>
            Mit deiner Zustimmung nutzen wir <strong>Google Analytics 4</strong> (Google Ireland Limited, Gordon House, Barrow Street, Dublin 4, Irland) zur Analyse des Nutzerverhaltens auf unserer Website.
          </p>
          <p className="mt-2">
            Google Analytics verwendet Cookies und erhebt u. a. folgende Daten:
          </p>
          <ul className="list-disc pl-5 space-y-1 mt-2">
            <li>Aufgerufene Seiten und Verweildauer</li>
            <li>Gerät, Browser und Betriebssystem</li>
            <li>Ungefährer Standort (Land/Stadt, keine genaue Position)</li>
            <li>Herkunft des Besuchs (z. B. Suchmaschine, direkt)</li>
          </ul>
          <p className="mt-2">
            Die Daten werden an Server von Google in den USA übertragen. Google ist unter dem EU-US Data Privacy Framework zertifiziert.
          </p>
          <p className="mt-2">
            Wir verwenden <strong>Consent Mode v2 (Basic)</strong>: Google Analytics wird ausschließlich nach deiner ausdrücklichen Zustimmung geladen. Bei Ablehnung werden keinerlei Daten an Google übertragen.
          </p>
          <p className="mt-2">
            Rechtsgrundlage: Art. 6 Abs. 1 lit. a DSGVO (Einwilligung).
          </p>
          <p className="mt-3">
            Du kannst deine Einwilligung jederzeit widerrufen:
          </p>
          <button
            onClick={revokeConsent}
            className="mt-2 rounded-lg border border-red-300 px-4 py-2 text-xs font-semibold text-red-600 hover:bg-red-50 hover:text-red-700 dark:border-red-700 dark:text-red-400 dark:hover:bg-red-900/20 transition-colors"
          >
            Einwilligung widerrufen
          </button>
        </section>

        <section>
          <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">4. Stripe (Zahlungsabwicklung)</h2>
          <p>
            Für die Abonnement-Verwaltung nutzen wir <strong>Stripe</strong> (Stripe Payments Europe, Ltd., 1 Grand Canal Street Lower, Dublin 2, Irland). Stripe verarbeitet Zahlungsdaten gemäß seiner eigenen Datenschutzrichtlinie: <a href="https://stripe.com/de/privacy" target="_blank" rel="noopener noreferrer" className="text-indigo-600 dark:text-indigo-400 hover:underline">stripe.com/de/privacy</a>.
          </p>
        </section>

        <section>
          <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">5. Deine Rechte</h2>
          <p>Du hast gemäß DSGVO folgende Rechte:</p>
          <ul className="list-disc pl-5 space-y-1 mt-2">
            <li><strong>Auskunft</strong> über gespeicherte Daten (Art. 15 DSGVO)</li>
            <li><strong>Berichtigung</strong> unrichtiger Daten (Art. 16 DSGVO)</li>
            <li><strong>Löschung</strong> deiner Daten (Art. 17 DSGVO)</li>
            <li><strong>Widerspruch</strong> gegen die Verarbeitung (Art. 21 DSGVO)</li>
            <li><strong>Datenübertragbarkeit</strong> (Art. 20 DSGVO)</li>
            <li><strong>Widerruf</strong> erteilter Einwilligungen (Art. 7 Abs. 3 DSGVO)</li>
          </ul>
          <p className="mt-2">
            Für Anfragen wende dich an: <a href="mailto:info@remove-bg.to" className="text-indigo-600 dark:text-indigo-400 hover:underline">info@remove-bg.to</a>
          </p>
          <p className="mt-2">
            Du hast außerdem das Recht, dich bei einer Datenschutz-Aufsichtsbehörde zu beschweren.
          </p>
        </section>

        <section>
          <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">6. Cookies</h2>
          <p>
            Wir setzen technisch notwendige Cookies für die Authentifizierung (JWT-Session) sowie – nach deiner Einwilligung – Cookies von Google Analytics. Technisch notwendige Cookies können nicht abgelehnt werden, da sie für den Betrieb der Website erforderlich sind.
          </p>
        </section>

        <section>
          <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">7. Hosting</h2>
          <p>
            Diese Website wird auf einem Server in Deutschland (Hetzner Online GmbH) gehostet. Die Verarbeitung der Serverlogs erfolgt auf Basis von Art. 6 Abs. 1 lit. f DSGVO (berechtigtes Interesse an der Sicherheit und Stabilität des Betriebs).
          </p>
        </section>

      </div>
    </div>
  )
}
