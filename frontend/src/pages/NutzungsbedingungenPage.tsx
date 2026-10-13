import { useNavigate, useParams } from 'react-router-dom'

export function NutzungsbedingungenPage() {
  const navigate = useNavigate()
  const { lang = 'de' } = useParams<{ lang: string }>()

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

        <h1 className="text-3xl font-extrabold text-gray-900 dark:text-white mb-2">Terms of Service</h1>
        <p className="text-sm text-gray-500 dark:text-gray-400 mb-10">Last updated: October 2026</p>

        <div className="prose prose-sm max-w-none dark:prose-invert space-y-8 text-gray-700 dark:text-gray-300">

          <section>
            <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">1. Scope</h2>
            <p>
              These Terms of Service govern the use of remove-bg.to (website and API), operated by:<br />
              <strong>Atakan Isik</strong><br />
              Mülheim an der Ruhr<br />
              Email: <a href="mailto:info@remove-bg.to" className="text-indigo-600 dark:text-indigo-400 hover:underline">info@remove-bg.to</a>
            </p>
            <p className="mt-2">By using the service, you agree to these terms.</p>
          </section>

          <section>
            <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">2. The Service</h2>
            <p>
              remove-bg.to provides automated, AI-based background removal from images via a web interface and a REST API, under the Free, Starter and Pro plans described on our pricing page.
            </p>
          </section>

          <section>
            <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">3. Accounts</h2>
            <p>
              Some features require an account. You must provide accurate information, keep your credentials confidential, and are responsible for activity under your account.
            </p>
          </section>

          <section>
            <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">4. Pricing & Payment</h2>
            <p>
              Paid plans are billed via Stripe and renew automatically until cancelled. Current prices are shown on our pricing page. You can cancel a subscription at any time from your account; it remains active until the end of the paid period.
            </p>
          </section>

          <section>
            <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">5. Your Content & Acceptable Use</h2>
            <p>
              You retain all rights to the images you upload. You may only upload images you have the right to use, and must not upload content that is illegal, infringes third-party rights, or is abusive. Automated bulk scraping or circumventing usage limits is not permitted.
            </p>
          </section>

          <section>
            <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">6. Availability</h2>
            <p>
              We aim for high availability but do not guarantee uninterrupted service; maintenance windows may occur. Free-plan limits may change going forward.
            </p>
          </section>

          <section>
            <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">7. Liability</h2>
            <p>
              Liability for intent and gross negligence is unlimited. Otherwise, liability is limited to breaches of material contractual obligations and to foreseeable damage. We do not warrant that the AI's output will meet every expectation of accuracy or quality.
            </p>
          </section>

          <section>
            <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">8. Termination</h2>
            <p>
              You may delete your account at any time. We may suspend access for violations of these terms.
            </p>
          </section>

          <section>
            <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">9. Changes to These Terms</h2>
            <p>
              We may update these terms from time to time; changes are published on this page. Continued use of the service after a change constitutes acceptance.
            </p>
          </section>

          <section>
            <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">10. Governing Law</h2>
            <p>German law applies.</p>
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

      <h1 className="text-3xl font-extrabold text-gray-900 dark:text-white mb-2">Nutzungsbedingungen</h1>
      <p className="text-sm text-gray-500 dark:text-gray-400 mb-10">Stand: Oktober 2026</p>

      <div className="prose prose-sm max-w-none dark:prose-invert space-y-8 text-gray-700 dark:text-gray-300">

        <section>
          <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">1. Geltungsbereich</h2>
          <p>
            Diese Nutzungsbedingungen regeln die Nutzung von remove-bg.to (Website und API), betrieben von:<br />
            <strong>Atakan Isik</strong><br />
            Mülheim an der Ruhr<br />
            E-Mail: <a href="mailto:info@remove-bg.to" className="text-indigo-600 dark:text-indigo-400 hover:underline">info@remove-bg.to</a>
          </p>
          <p className="mt-2">Mit der Nutzung des Dienstes erklärst du dich mit diesen Bedingungen einverstanden.</p>
        </section>

        <section>
          <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">2. Der Dienst</h2>
          <p>
            remove-bg.to bietet automatisierte, KI-gestützte Hintergrundentfernung aus Bildern über eine Weboberfläche und eine REST-API, in den auf unserer Preisseite beschriebenen Plänen Free, Starter und Pro.
          </p>
        </section>

        <section>
          <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">3. Konto</h2>
          <p>
            Für einige Funktionen ist ein Konto erforderlich. Du bist verpflichtet, wahrheitsgemäße Angaben zu machen, deine Zugangsdaten geheim zu halten, und haftest für Aktivitäten unter deinem Konto.
          </p>
        </section>

        <section>
          <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">4. Preise & Zahlung</h2>
          <p>
            Kostenpflichtige Pläne werden über Stripe abgerechnet und verlängern sich automatisch bis zur Kündigung. Aktuelle Preise findest du auf unserer Preisseite. Du kannst ein Abo jederzeit über dein Konto kündigen; es bleibt bis zum Ende des bezahlten Zeitraums aktiv.
          </p>
        </section>

        <section>
          <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">5. Deine Inhalte & zulässige Nutzung</h2>
          <p>
            Du behältst alle Rechte an den von dir hochgeladenen Bildern. Du darfst nur Bilder hochladen, an denen du die erforderlichen Rechte besitzt, und keine rechtswidrigen, Rechte Dritter verletzenden oder missbräuchlichen Inhalte hochladen. Automatisiertes Massen-Scraping oder das Umgehen von Nutzungslimits ist nicht gestattet.
          </p>
        </section>

        <section>
          <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">6. Verfügbarkeit</h2>
          <p>
            Wir streben eine hohe Verfügbarkeit an, garantieren jedoch keinen unterbrechungsfreien Betrieb; Wartungsfenster sind möglich. Die Limits des Free-Plans können sich zukünftig ändern.
          </p>
        </section>

        <section>
          <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">7. Haftung</h2>
          <p>
            Die Haftung für Vorsatz und grobe Fahrlässigkeit ist unbeschränkt. Im Übrigen ist die Haftung auf die Verletzung wesentlicher Vertragspflichten und auf den vorhersehbaren Schaden begrenzt. Wir garantieren nicht, dass die KI-Ergebnisse jeder Erwartung an Genauigkeit oder Qualität entsprechen.
          </p>
        </section>

        <section>
          <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">8. Kündigung</h2>
          <p>
            Du kannst dein Konto jederzeit löschen. Wir können den Zugang bei Verstößen gegen diese Bedingungen sperren.
          </p>
        </section>

        <section>
          <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">9. Änderungen dieser Bedingungen</h2>
          <p>
            Wir können diese Bedingungen von Zeit zu Zeit aktualisieren; Änderungen werden auf dieser Seite veröffentlicht. Die fortgesetzte Nutzung des Dienstes nach einer Änderung gilt als Zustimmung.
          </p>
        </section>

        <section>
          <h2 className="text-lg font-bold text-gray-900 dark:text-white mb-2">10. Anwendbares Recht</h2>
          <p>Es gilt deutsches Recht.</p>
        </section>

      </div>
    </div>
  )
}
