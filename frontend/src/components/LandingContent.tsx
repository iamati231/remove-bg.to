import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { BeforeAfterSlider } from './BeforeAfterSlider'

// ── Demo image pairs ───────────────────────────────────────────────────────────
// Place your images in /public/demo/
//
//   person-before.jpg   – original portrait photo (with background)
//   person-after.png    – same photo, background removed (transparent PNG)
//   car-before.jpg      – original car photo (with background)
//   car-after.png       – background removed
//   animal-before.jpg   – original animal photo (with background)
//   animal-after.png    – background removed
//   product-before.jpg  – original product photo (with background)
//   product-after.png   – background removed
//
// Recommended free sources for "before" photos: unsplash.com
// Process them through the tool itself to generate the "after" PNG files.

const DEMO_CATEGORIES = [
  {
    key: 'person',
    labelKey: 'landing.catPerson',
    before: '/demo/person-before.jpg',
    after:  '/demo/person-after.png',
  },
  {
    key: 'car',
    labelKey: 'landing.catCar',
    before: '/demo/car-before.jpg',
    after:  '/demo/car-after.png',
  },
  {
    key: 'animal',
    labelKey: 'landing.catAnimal',
    before: '/demo/animal-before.jpg',
    after:  '/demo/animal-after.png',
  },
  {
    key: 'product',
    labelKey: 'landing.catProduct',
    before: '/demo/product-before.jpg',
    after:  '/demo/product-after.png',
  },
]

// ── Feature icons ─────────────────────────────────────────────────────────────

const IconBatch = () => (
  <svg className="h-6 w-6" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={1.8}>
    <path strokeLinecap="round" strokeLinejoin="round" d="M4 6h16M4 10h16M4 14h10" />
    <rect x="14" y="12" width="6" height="6" rx="1" strokeLinecap="round" strokeLinejoin="round"/>
  </svg>
)
const IconEditor = () => (
  <svg className="h-6 w-6" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={1.8}>
    <path strokeLinecap="round" strokeLinejoin="round" d="M15.232 5.232l3.536 3.536M9 13l6.586-6.586a2 2 0 012.828 0l.172.172a2 2 0 010 2.828L12 16H9v-3z"/>
  </svg>
)
const IconPalette = () => (
  <svg className="h-6 w-6" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={1.8}>
    <path strokeLinecap="round" strokeLinejoin="round" d="M7 21a4 4 0 01-4-4V5a2 2 0 012-2h4a2 2 0 012 2v1a2 2 0 002 2h4a2 2 0 012 2v3a4 4 0 01-4 4H7z"/>
  </svg>
)
const IconFormat = () => (
  <svg className="h-6 w-6" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={1.8}>
    <path strokeLinecap="round" strokeLinejoin="round" d="M4 16v2a2 2 0 002 2h12a2 2 0 002-2v-2M7 10l5 5 5-5M12 15V3"/>
  </svg>
)
const IconFree = () => (
  <svg className="h-6 w-6" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={1.8}>
    <path strokeLinecap="round" strokeLinejoin="round" d="M12 8c-1.657 0-3 .895-3 2s1.343 2 3 2 3 .895 3 2-1.343 2-3 2m0-8c1.11 0 2.08.402 2.599 1M12 8V7m0 1v8m0 0v1m0-1c-1.11 0-2.08-.402-2.599-1M21 12a9 9 0 11-18 0 9 9 0 0118 0z"/>
  </svg>
)
const IconPrivacy = () => (
  <svg className="h-6 w-6" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={1.8}>
    <path strokeLinecap="round" strokeLinejoin="round" d="M12 15v2m-6 4h12a2 2 0 002-2v-6a2 2 0 00-2-2H6a2 2 0 00-2 2v6a2 2 0 002 2zm10-10V7a4 4 0 00-8 0v4h8z"/>
  </svg>
)

// ── Component ─────────────────────────────────────────────────────────────────

export function LandingContent() {
  const { t } = useTranslation()

  // Random category on every page load — user can switch freely via tabs
  const [activeCat, setActiveCat] = useState(
    () => Math.floor(Math.random() * DEMO_CATEGORIES.length),
  )

  const current = DEMO_CATEGORIES[activeCat]

  const features = [
    { icon: <IconBatch />,   title: t('landing.feat1Title'), desc: t('landing.feat1Desc'), color: 'bg-indigo-50 text-indigo-600 dark:bg-indigo-900/30 dark:text-indigo-400' },
    { icon: <IconEditor />,  title: t('landing.feat2Title'), desc: t('landing.feat2Desc'), color: 'bg-purple-50 text-purple-600 dark:bg-purple-900/30 dark:text-purple-400' },
    { icon: <IconPalette />, title: t('landing.feat3Title'), desc: t('landing.feat3Desc'), color: 'bg-pink-50 text-pink-600 dark:bg-pink-900/30 dark:text-pink-400' },
    { icon: <IconFormat />,  title: t('landing.feat4Title'), desc: t('landing.feat4Desc'), color: 'bg-blue-50 text-blue-600 dark:bg-blue-900/30 dark:text-blue-400' },
    { icon: <IconFree />,    title: t('landing.feat5Title'), desc: t('landing.feat5Desc'), color: 'bg-green-50 text-green-600 dark:bg-green-900/30 dark:text-green-400' },
    { icon: <IconPrivacy />, title: t('landing.feat6Title'), desc: t('landing.feat6Desc'), color: 'bg-orange-50 text-orange-600 dark:bg-orange-900/30 dark:text-orange-400' },
  ]

  const steps = [
    { num: '1', title: t('landing.step1Title'), desc: t('landing.step1Desc'), icon: (
      <svg className="h-7 w-7" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={1.8}>
        <path strokeLinecap="round" strokeLinejoin="round" d="M4 16v2a2 2 0 002 2h12a2 2 0 002-2v-2M12 3v13m0-13L8 7m4-4l4 4"/>
      </svg>
    )},
    { num: '2', title: t('landing.step2Title'), desc: t('landing.step2Desc'), icon: (
      <svg className="h-7 w-7" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={1.8}>
        <path strokeLinecap="round" strokeLinejoin="round" d="M9.75 17L9 20l-1 1h8l-1-1-.75-3M3 13h18M5 17H3a2 2 0 01-2-2V5a2 2 0 012-2h14a2 2 0 012 2v10a2 2 0 01-2 2h-2"/>
      </svg>
    )},
    { num: '3', title: t('landing.step3Title'), desc: t('landing.step3Desc'), icon: (
      <svg className="h-7 w-7" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={1.8}>
        <path strokeLinecap="round" strokeLinejoin="round" d="M4 16v2a2 2 0 002 2h12a2 2 0 002-2v-2M7 10l5 5 5-5M12 15V3"/>
      </svg>
    )},
  ]

  return (
    <div className="mx-auto max-w-6xl px-4 sm:px-6 mt-20 space-y-20">

      {/* ── Before / After Demo ── */}
      <section>
        <div className="mb-6 text-center">
          <h2 className="text-2xl font-extrabold text-gray-900 dark:text-white sm:text-3xl">
            {t('landing.demoTitle')}
          </h2>
          <p className="mt-2 text-gray-500 dark:text-gray-400">{t('landing.demoSubtitle')}</p>
        </div>

        {/* Category tabs — no emoji, plain text */}
        <div className="mb-6 flex justify-center gap-2 flex-wrap">
          {DEMO_CATEGORIES.map((cat, i) => (
            <button
              key={cat.key}
              onClick={() => setActiveCat(i)}
              className={`rounded-full border px-5 py-1.5 text-sm font-semibold transition-all ${
                activeCat === i
                  ? 'border-indigo-500 bg-indigo-600 text-white shadow-md shadow-indigo-200 dark:shadow-indigo-900/40'
                  : 'border-gray-200 bg-white text-gray-600 hover:border-indigo-300 hover:bg-indigo-50 dark:border-gray-600 dark:bg-gray-800 dark:text-gray-300 dark:hover:border-indigo-500 dark:hover:bg-indigo-900/20'
              }`}
            >
              {t(cat.labelKey)}
            </button>
          ))}
        </div>

        {/* Slider */}
        <div className="mx-auto max-w-sm">
          <BeforeAfterSlider
            key={current.key}
            originalSrc={current.before}
            processedSrc={current.after}
            background="transparent"
          />
          <p className="mt-3 text-center text-xs text-gray-400 dark:text-gray-500">
            {t('landing.demoHint')}
          </p>
        </div>
      </section>

      {/* ── How it works ── */}
      <section>
        <div className="mb-8 text-center">
          <h2 className="text-2xl font-extrabold text-gray-900 dark:text-white sm:text-3xl">
            {t('landing.stepsTitle')}
          </h2>
        </div>
        <div className="grid gap-6 sm:grid-cols-3">
          {steps.map((s, i) => (
            <div key={i} className="relative flex flex-col items-center rounded-2xl border border-gray-100 bg-white p-6 text-center shadow-sm dark:border-gray-700 dark:bg-gray-800">
              {i < 2 && (
                <div className="absolute right-0 top-10 hidden h-px w-6 translate-x-full bg-gray-200 dark:bg-gray-600 sm:block" />
              )}
              <div className="mb-4 flex h-14 w-14 items-center justify-center rounded-2xl bg-indigo-600 text-white shadow-md shadow-indigo-200 dark:shadow-indigo-900/30">
                {s.icon}
              </div>
              <div className="mb-1 flex items-center gap-2">
                <span className="rounded-full bg-indigo-100 px-2 py-0.5 text-xs font-bold text-indigo-600 dark:bg-indigo-900/40 dark:text-indigo-400">
                  {t('landing.stepLabel')} {s.num}
                </span>
              </div>
              <h3 className="mb-1 text-base font-bold text-gray-900 dark:text-white">{s.title}</h3>
              <p className="text-sm text-gray-500 dark:text-gray-400">{s.desc}</p>
            </div>
          ))}
        </div>
      </section>

      {/* ── Features ── */}
      <section>
        <div className="mb-8 text-center">
          <h2 className="text-2xl font-extrabold text-gray-900 dark:text-white sm:text-3xl">
            {t('landing.featuresTitle')}
          </h2>
        </div>
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {features.map((f, i) => (
            <div key={i} className="flex items-start gap-4 rounded-2xl border border-gray-100 bg-white p-5 shadow-sm dark:border-gray-700 dark:bg-gray-800">
              <div className={`flex h-10 w-10 flex-shrink-0 items-center justify-center rounded-xl ${f.color}`}>
                {f.icon}
              </div>
              <div>
                <h3 className="font-semibold text-gray-900 dark:text-white">{f.title}</h3>
                <p className="mt-0.5 text-sm text-gray-500 dark:text-gray-400">{f.desc}</p>
              </div>
            </div>
          ))}
        </div>
      </section>

    </div>
  )
}
