import { useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import { useNavigate } from 'react-router-dom'

export function NotFoundPage({ lang }: { lang: string }) {
  const { t } = useTranslation()
  const navigate = useNavigate()

  useEffect(() => {
    document.title = `${t('notFound.title')} | remove-bg.to`
    let meta = document.querySelector<HTMLMetaElement>('meta[name="robots"]')
    if (!meta) {
      meta = document.createElement('meta')
      meta.name = 'robots'
      document.head.appendChild(meta)
    }
    const previous = meta.content
    meta.content = 'noindex, follow'
    return () => { meta!.content = previous }
  }, [t])

  return (
    <main className="mx-auto flex max-w-xl flex-col items-center px-4 py-24 text-center sm:px-6">
      <span className="font-display text-7xl font-bold text-indigo-600 dark:text-indigo-400">404</span>
      <h1 className="mt-4 text-2xl font-bold text-gray-900 dark:text-white">{t('notFound.title')}</h1>
      <p className="mt-2 text-gray-500 dark:text-gray-400">{t('notFound.message')}</p>
      <button
        onClick={() => navigate(`/${lang}`)}
        className="mt-8 rounded-xl bg-indigo-600 px-6 py-3 text-sm font-semibold text-white shadow-sm hover:bg-indigo-700 transition-colors"
      >
        {t('notFound.backHome')}
      </button>
    </main>
  )
}
