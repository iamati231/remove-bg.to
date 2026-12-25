import { useTranslation } from 'react-i18next'

interface MobileMenuProps {
  links: { label: string; active: boolean; onSelect: () => void }[]
  languages: { code: string; label: string; name: string }[]
  lang: string
  onLanguage: (code: string) => void
  dark: boolean
  onToggleDark: () => void
}

const row = 'flex h-12 w-full items-center rounded-xl px-4 text-base font-semibold transition-colors'
const idle = 'text-gray-800 hover:bg-gray-50 dark:text-gray-200 dark:hover:bg-gray-800'
const current = 'bg-indigo-50 text-indigo-700 dark:bg-indigo-900/40 dark:text-indigo-300'

// Site menu below the header on narrow screens; it must be rendered inside the sticky <header>.
export function MobileMenu({ links, languages, lang, onLanguage, dark, onToggleDark }: MobileMenuProps) {
  const { t } = useTranslation()

  return (
    <div
      id="mobile-menu"
      className="absolute inset-x-0 top-full max-h-[calc(100dvh-4rem-1px)] overflow-y-auto overscroll-contain border-y border-gray-100 bg-white shadow-xl dark:border-gray-700 dark:bg-gray-900 md:hidden"
    >
      <nav className="flex flex-col gap-1 p-3" aria-label={t('nav.menu')}>
        {links.map((link) => (
          <button
            key={link.label}
            type="button"
            onClick={link.onSelect}
            aria-current={link.active ? 'page' : undefined}
            className={`${row} ${link.active ? current : idle}`}
          >
            {link.label}
          </button>
        ))}
      </nav>

      <div className="border-t border-gray-100 p-3 dark:border-gray-700">
        <p id="mobile-menu-language" className="px-1 pb-2 text-xs font-medium text-gray-500 dark:text-gray-400">
          {t('nav.language')}
        </p>
        <div role="group" aria-labelledby="mobile-menu-language" className="grid grid-cols-5 gap-2">
          {languages.map((l) => (
            <button
              key={l.code}
              type="button"
              lang={l.code}
              onClick={() => onLanguage(l.code)}
              aria-label={`${l.label} – ${l.name}`}
              aria-current={lang === l.code ? 'true' : undefined}
              className={`h-11 rounded-lg border text-sm font-semibold transition-colors ${
                lang === l.code
                  ? 'border-indigo-600 bg-indigo-600 text-white'
                  : 'border-gray-200 text-gray-700 hover:bg-gray-50 dark:border-gray-700 dark:text-gray-300 dark:hover:bg-gray-800'
              }`}
            >
              {l.label}
            </button>
          ))}
        </div>
      </div>

      <div className="border-t border-gray-100 p-3 dark:border-gray-700">
        <button type="button" role="switch" aria-checked={dark} onClick={onToggleDark} className={`${row} ${idle} justify-between`}>
          {t('nav.darkMode')}
          <span aria-hidden="true" className={`relative h-6 w-11 shrink-0 rounded-full transition-colors ${dark ? 'bg-indigo-600' : 'bg-gray-500'}`}>
            <span className={`absolute left-0.5 top-0.5 h-5 w-5 rounded-full bg-white shadow transition-transform ${dark ? 'translate-x-5' : ''}`} />
          </span>
        </button>
      </div>
    </div>
  )
}
