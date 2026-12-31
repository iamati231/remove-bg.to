import { useState, useCallback, useEffect, useRef } from 'react'
import { useTranslation } from 'react-i18next'
import i18n from 'i18next'
import { useParams, useNavigate } from 'react-router-dom'
import JSZip from 'jszip'
import { DropZone } from './components/DropZone'
import { FilePreview } from './components/FilePreview'
import { LandingContent } from './components/LandingContent'
import { MobileMenu } from './components/MobileMenu'
import { AdminPage } from './pages/AdminPage'
import { ApiPage } from './pages/ApiPage'
import { DashboardPage } from './pages/DashboardPage'
import { PricingPage } from './pages/PricingPage'
import { VerifyPage } from './pages/VerifyPage'
import { ForgotPasswordPage } from './pages/ForgotPasswordPage'
import { ResetPasswordPage } from './pages/ResetPasswordPage'
import { AuthModal } from './components/AuthModal'
import { PlansModal } from './components/PlansModal'
import { UpgradeModal } from './components/UpgradeModal'
import { ChangePasswordModal } from './components/ChangePasswordModal'
import { useJobPolling } from './hooks/useJobPolling'
import { useDarkMode } from './hooks/useDarkMode'
import { useAuth } from './hooks/useAuth'
import { useSEO } from './hooks/useSEO'
import { CookieBanner } from './components/CookieBanner'
import { DatenschutzPage } from './pages/DatenschutzPage'
import { NutzungsbedingungenPage } from './pages/NutzungsbedingungenPage'
import { StatusPage } from './pages/StatusPage'
import { NotFoundPage } from './pages/NotFoundPage'
import { initConsentMode, trackEvent } from './hooks/useAnalytics'
import { createJob, createJobFromUrl, getFileDownloadUrl, getFileInputUrl, deleteJob, createCheckout, cancelSubscription, resumeSubscription } from './api'
import { compositeAndExport, getExtension } from './utils/imageUtils'
import type { OutputFormat } from './utils/imageUtils'
import type { Job, LocalFile } from './types'
import heic2any from 'heic2any'
import * as Sentry from '@sentry/react'

type AppState = 'idle' | 'submitting' | 'processing' | 'done'

async function normalizeFile(file: File): Promise<File> {
  const name = file.name.toLowerCase()
  if (file.type === 'image/heic' || file.type === 'image/heif' || name.endsWith('.heic') || name.endsWith('.heif')) {
    const blob = await heic2any({ blob: file, toType: 'image/jpeg', quality: 0.9 })
    const converted = Array.isArray(blob) ? blob[0] : blob
    return new File([converted], file.name.replace(/\.(heic|heif)$/i, '.jpg'), { type: 'image/jpeg' })
  }
  return file
}

const LANGUAGES = [
  { code: 'de', label: 'DE', name: 'Deutsch' },
  { code: 'en', label: 'EN', name: 'English' },
  { code: 'fr', label: 'FR', name: 'Français' },
  { code: 'es', label: 'ES', name: 'Español' },
  { code: 'tr', label: 'TR', name: 'Türkçe' },
]

const OUTPUT_FORMATS: OutputFormat[] = ['png', 'webp', 'jpeg']

export default function App() {
  const { t } = useTranslation()
  const [dark, setDark] = useDarkMode()
  const { lang = 'de', '*': rest } = useParams<{ lang: string; '*': string }>()
  const navigate = useNavigate()
  const [langOpen, setLangOpen] = useState(false)

  // Derive page from URL path
  const segments = (rest ?? '').split('/').filter(Boolean)
  const page = segments[0] ?? 'home'
  const verifyToken = page === 'verify' ? segments[1] : undefined
  const resetPasswordToken = page === 'reset-password' ? segments[1] : undefined

  const [upgraded, setUpgraded] = useState(() => {
    const params = new URLSearchParams(window.location.search)
    return params.get('upgraded') === 'true'
  })

  const { user, loading: authLoading, login, logout, refetch: refetchUser } = useAuth()
  const [showAuthModal, setShowAuthModal] = useState(false)
  const [showPlansModal, setShowPlansModal] = useState(false)
  const [authTab, setAuthTab] = useState<'login' | 'register'>('login')
  const [checkoutLoading, setCheckoutLoading] = useState<'STARTER' | 'PRO' | null>(null)
  const [hdCreditUsed, setHdCreditUsed] = useState(false)
  // The file the last HD download was for. The server gives it out again for free,
  // so its button stays although the credit is used.
  const [hdFileId, setHdFileId] = useState<string | null>(null)
  const [cancelLoading, setCancelLoading] = useState(false)
  const [showUpgradeModal, setShowUpgradeModal] = useState(false)
  const [userMenuOpen, setUserMenuOpen] = useState(false)
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false)
  const [showChangePasswordModal, setShowChangePasswordModal] = useState(false)
  const menuButtonRef = useRef<HTMLButtonElement>(null)
  const accountRef = useRef<HTMLDivElement>(null)

  // Header menus close on navigation, the browser's back button included
  useEffect(() => {
    setMobileMenuOpen(false)
    setUserMenuOpen(false)
  }, [lang, rest])

  // ... on Escape, and the account menu on a tap or click beside it (the mobile menu has a backdrop)
  useEffect(() => {
    if (!mobileMenuOpen && !userMenuOpen) return
    const handleKeyDown = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return
      const scope = mobileMenuOpen ? menuButtonRef.current?.closest('header') : accountRef.current
      const trigger = mobileMenuOpen ? menuButtonRef.current : accountRef.current?.querySelector('button')
      // Take focus back only from the menu itself, never from elsewhere on the page
      const refocus = document.activeElement === document.body || scope?.contains(document.activeElement)
      setMobileMenuOpen(false)
      setUserMenuOpen(false)
      if (refocus) trigger?.focus()
    }
    // pointerup, not pointerdown: a finger that starts a scroll must not close the menu
    const handlePointerUp = (e: PointerEvent) => {
      if (userMenuOpen && !accountRef.current?.contains(e.target as Node)) setUserMenuOpen(false)
    }
    // Tabbing out of the header closes the mobile menu, so it never covers the focused element
    const handleFocusIn = (e: FocusEvent) => {
      if (mobileMenuOpen && !menuButtonRef.current?.closest('header')?.contains(e.target as Node)) setMobileMenuOpen(false)
    }
    // Turning the phone must not leave the menu waiting to reappear
    const wide = window.matchMedia('(min-width: 768px)')
    const handleWide = () => { if (wide.matches) setMobileMenuOpen(false) }
    document.addEventListener('keydown', handleKeyDown)
    document.addEventListener('pointerup', handlePointerUp)
    document.addEventListener('focusin', handleFocusIn)
    wide.addEventListener('change', handleWide)
    return () => {
      document.removeEventListener('keydown', handleKeyDown)
      document.removeEventListener('pointerup', handlePointerUp)
      document.removeEventListener('focusin', handleFocusIn)
      wide.removeEventListener('change', handleWide)
    }
  }, [mobileMenuOpen, userMenuOpen])

  const maxFilesPerJob = user?.maxFilesPerJob ?? 1
  const maxSizeMb = user?.maxFileSizeMb ?? 5

  // SEO: dynamische Title, Description, OG, hreflang pro Seite & Sprache
  const seoPage = page === 'pricing' ? 'pricing' : page === 'api' ? 'api' : page === 'home' || page === '' ? 'home' : 'other'
  useSEO(lang ?? 'de', seoPage as 'home' | 'pricing' | 'api' | 'other')

  // Initialize Google Consent Mode v2 once on startup
  useEffect(() => { initConsentMode() }, [])

  // Sync lang with URL param
  useEffect(() => {
    if (lang && ['de', 'en', 'fr', 'es', 'tr'].includes(lang)) {
      i18n.changeLanguage(lang)
      localStorage.setItem('lang', lang)
    }
  }, [lang])

  const handleLangChange = (code: string) => {
    const currentSubPath = rest ? rest : ''
    navigate(`/${code}${currentSubPath ? '/' + currentSubPath : ''}`, { replace: true })
  }

  const handleUpgrade = useCallback(async (plan: 'STARTER' | 'PRO') => {
    if (!user) { setAuthTab('login'); setShowAuthModal(true); return }
    setCheckoutLoading(plan)
    try {
      const url = await createCheckout(plan)
      window.location.href = url
    } catch (e) {
      const code = e instanceof Error ? e.message : ''
      if (code === 'SUBSCRIPTION_EXISTS' || code === 'ALREADY_SUBSCRIBED') {
        // The server has just asked Stripe and stored the answer: show it.
        await refetchUser()
        if (code === 'SUBSCRIPTION_EXISTS' && plan === 'PRO') {
          // There is a subscription already: it is changed, after a confirmation.
          setShowPlansModal(false)
          setShowUpgradeModal(true)
        } else {
          alert(t('auth.alreadySubscribed'))
        }
      } else {
        alert(code === 'TOO_MANY_REQUESTS' ? t('errors.TOO_MANY_REQUESTS') : code || 'Checkout failed')
      }
    } finally {
      setCheckoutLoading(null)
    }
  }, [user, t, refetchUser])

  /** Cancels at the end of the period, or withdraws that cancellation. */
  const toggleSubscription = useCallback(async () => {
    const cancelled = Boolean(user?.subscriptionCancelAt)
    if (!cancelled && !confirm(t('auth.cancelSubscriptionConfirm'))) return
    setCancelLoading(true)
    try {
      await (cancelled ? resumeSubscription() : cancelSubscription())
      await refetchUser()
      alert(t(cancelled ? 'auth.resumeSubscriptionSuccess' : 'auth.cancelSubscriptionSuccess'))
    } catch {
      // The subscription may have ended or changed meanwhile: a retry needs the current state.
      await refetchUser()
      alert(t(cancelled ? 'auth.resumeSubscriptionError' : 'auth.cancelSubscriptionError'))
    } finally {
      setCancelLoading(false)
    }
  }, [user?.subscriptionCancelAt, t, refetchUser])

  const [localFiles, setLocalFiles] = useState<LocalFile[]>([])
  const [job, setJob] = useState<Job | null>(null)
  const [appState, setAppState] = useState<AppState>('idle')
  const [submitError, setSubmitError] = useState<string | null>(null)
  const [unreadableFiles, setUnreadableFiles] = useState<string[]>([])
  const [urlInput, setUrlInput] = useState('')
  const [editedImages, setEditedImages] = useState<Record<string, string>>({})
  const [backgrounds, setBackgrounds] = useState<Record<string, string>>({})
  const [zipLoading, setZipLoading] = useState(false)
  const [uploadProgress, setUploadProgress] = useState<number | null>(null)
  const [outputFormat, setOutputFormat] = useState<OutputFormat>('png')
  const dropzoneRef = useRef<HTMLDivElement>(null)

  const handleSaveEdit = useCallback((fileId: string, dataUrl: string) => {
    setEditedImages((prev) => ({ ...prev, [fileId]: dataUrl }))
  }, [])

  const handleSaveBackground = useCallback((fileId: string, bg: string) => {
    setBackgrounds((prev) => ({ ...prev, [fileId]: bg }))
  }, [])

  const handleDownloadZip = useCallback(async () => {
    if (!job) return
    setZipLoading(true)
    try {
      const zip = new JSZip()
      const ext = getExtension(outputFormat)
      for (const jf of job.files) {
        if (jf.status !== 'done') continue
        const src = editedImages[jf.id] ?? getFileDownloadUrl(job.id, jf.id)
        const bg = backgrounds[jf.id] ?? 'transparent'
        const blob = await compositeAndExport(src, bg, outputFormat)
        zip.file(jf.originalName.replace(/\.[^.]+$/, '') + '_no-bg.' + ext, blob)
      }
      const zipBlob = await zip.generateAsync({ type: 'blob' })
      const url = URL.createObjectURL(zipBlob)
      const a = document.createElement('a')
      a.href = url
      a.download = 'ergebnisse.zip'
      a.click()
      URL.revokeObjectURL(url)
    } catch (e) {
      Sentry.captureException(e)
      alert(t('filePreview.downloadFailed'))
    } finally {
      setZipLoading(false)
    }
  }, [job, editedImages, backgrounds, outputFormat, t])

  const handleFiles = useCallback(async (files: File[]) => {
    // Settled one by one, so a file that cannot be converted does not drop the others.
    const results = await Promise.allSettled(files.map(normalizeFile))
    const normalized: File[] = []
    const unreadable: string[] = []
    results.forEach((result, i) => {
      if (result.status === 'fulfilled') {
        normalized.push(result.value)
      } else {
        Sentry.captureException(result.reason)
        unreadable.push(files[i].name)
      }
    })
    setUnreadableFiles(unreadable)
    setLocalFiles((prev) => [
      ...prev,
      ...normalized.map((f) => ({ file: f, preview: URL.createObjectURL(f) })),
    ].slice(0, maxFilesPerJob))
  }, [maxFilesPerJob])

  // Ctrl+V paste support
  useEffect(() => {
    const handlePaste = (e: ClipboardEvent) => {
      if (appState !== 'idle') return
      const files = Array.from(e.clipboardData?.items ?? [])
        .filter((item) => item.type.startsWith('image/'))
        .map((item) => item.getAsFile())
        .filter(Boolean) as File[]
      if (files.length > 0) {
        e.preventDefault()
        handleFiles(files)
      }
    }
    window.addEventListener('paste', handlePaste)
    return () => window.removeEventListener('paste', handlePaste)
  }, [appState, handleFiles])

  const handleRemove = useCallback((index: number) => {
    setLocalFiles((prev) => {
      URL.revokeObjectURL(prev[index].preview)
      return prev.filter((_, i) => i !== index)
    })
  }, [])

  const handleJobUpdate = useCallback((updated: Job) => {
    setJob(updated)
    if (updated.files.every((f) => f.status === 'done' || f.status === 'error')) {
      setAppState('done')
      const doneCount = updated.files.filter((f) => f.status === 'done').length
      trackEvent('job_complete', { file_count: updated.files.length, done_count: doneCount })
    }
  }, [])

  useJobPolling(appState === 'processing' ? (job?.id ?? null) : null, handleJobUpdate)

  const handleSubmit = async () => {
    if (!localFiles.length) return
    setSubmitError(null)

    // Client-side total payload check (per-file limit is already enforced by DropZone)
    const totalBytes = localFiles.reduce((sum, lf) => sum + lf.file.size, 0)
    const maxTotalBytes = maxFilesPerJob * maxSizeMb * 1024 * 1024
    if (totalBytes > maxTotalBytes) {
      const totalMb = (totalBytes / 1024 / 1024).toFixed(1)
      const limitMb = (maxTotalBytes / 1024 / 1024).toFixed(0)
      setSubmitError(t('errors.totalSizeExceeded', { totalMb, limitMb }))
      return
    }

    setUploadProgress(0)
    setAppState('submitting')
    try {
      setJob(await createJob(localFiles.map((lf) => lf.file), setUploadProgress))
      setUploadProgress(null)
      setAppState('processing')
      trackEvent('remove_background', { method: 'file', file_count: localFiles.length })
    } catch (err: unknown) {
      setUploadProgress(null)
      setAppState('idle')
      // A plan limit opens the plans; too many requests from one address only gets a message.
      const axiosErr = err as { response?: { status?: number; data?: { error?: string } } }
      if (
        (axiosErr?.response?.status === 429 && axiosErr.response.data?.error !== 'TOO_MANY_REQUESTS') ||
        axiosErr?.response?.data?.error === 'MONTHLY_LIMIT_REACHED' ||
        axiosErr?.response?.data?.error === 'DAILY_LIMIT_REACHED'
      ) {
        setShowPlansModal(true)
      } else {
        const apiCode = (err as { response?: { data?: { error?: string } } })?.response?.data?.error
        const message = apiCode ? t(`errors.${apiCode}`, { defaultValue: err instanceof Error ? err.message : t('errors.unknown') }) : (err instanceof Error ? err.message : t('errors.unknown'))
        setSubmitError(message)
      }
    }
  }

  const handleUrlSubmit = async (e: React.FormEvent) => {
    e.preventDefault()
    const url = urlInput.trim()
    if (!url) return
    setUrlInput('')
    setSubmitError(null)
    setAppState('submitting')
    try {
      const job = await createJobFromUrl(url)
      // Build a synthetic LocalFile so FilePreview can show before/after + edit/download
      const filename = url.split('/').pop()?.split('?')[0] || 'image.jpg'
      const firstFile = job.files[0]
      const syntheticLocalFile: LocalFile = {
        file: new File([], filename),
        preview: getFileInputUrl(job.id, firstFile.id),
      }
      setLocalFiles([syntheticLocalFile])
      setJob(job)
      setAppState('processing')
      trackEvent('remove_background', { method: 'url' })
    } catch (err: unknown) {
      setAppState('idle')
      const axiosErr = err as { response?: { status?: number; data?: { error?: string } } }
      if (axiosErr?.response?.status === 429 && axiosErr.response.data?.error !== 'TOO_MANY_REQUESTS') {
        setShowPlansModal(true)
      } else {
        const apiCode = axiosErr?.response?.data?.error
        const message = apiCode
          ? t(`errors.${apiCode}`, { defaultValue: t('errors.unknown') })
          : (err instanceof Error ? err.message : t('errors.unknown'))
        setSubmitError(message)
      }
    }
  }

  const handleReset = () => {
    if (job) deleteJob(job.id).catch(() => {})
    localFiles.forEach((lf) => URL.revokeObjectURL(lf.preview))
    setLocalFiles([])
    setJob(null)
    setAppState('idle')
    setSubmitError(null)
    setUnreadableFiles([])
    setEditedImages({})
    setBackgrounds({})
    setUploadProgress(null)
    navigate(`/${lang}`)
  }

  const hasDoneFiles = job?.files.some((f) => f.status === 'done') ?? false

  const formatLabel = (fmt: OutputFormat) => {
    if (fmt === 'png') return t('actions.formatPng')
    if (fmt === 'webp') return t('actions.formatWebp')
    return t('actions.formatJpeg')
  }

  const isMainPage = page === 'home' || page === ''
  const showMobileBar = isMainPage && appState === 'idle'
  const isPricingPage = page === 'pricing'
  const isApiPage = page === 'api'
  const isAccountPage = page === 'account'
  const isAdminPage = page === 'admin'
  const isVerifyPage = page === 'verify'
  const isForgotPasswordPage = page === 'forgot-password'
  const isResetPasswordPage = page === 'reset-password'
  const isStatusPage = page === 'status'
  const isDatenschutzPage = page === 'datenschutz'
  const isTermsPage = page === 'nutzungsbedingungen'
  const isKnownPage = isMainPage || isPricingPage || isApiPage || isAccountPage || isAdminPage
    || isVerifyPage || isForgotPasswordPage || isResetPasswordPage || isStatusPage || isDatenschutzPage || isTermsPage

  // Display name helpers
  const userInitials = user
    ? (user.firstName && user.lastName
        ? `${user.firstName[0]}${user.lastName[0]}`.toUpperCase()
        : user.firstName
        ? user.firstName[0].toUpperCase()
        : user.email[0].toUpperCase())
    : ''
  const userDisplayName = user?.firstName
    ? `${user.firstName}${user.lastName ? ' ' + user.lastName : ''}`
    : user?.email ?? ''
  const planLabel = user?.plan === 'PRO' ? t('auth.proPlan') : user?.plan === 'STARTER' ? t('auth.starterPlan') : t('auth.freePlan')
  const planColors = user?.plan === 'PRO'
    ? 'bg-yellow-100 text-yellow-800 dark:bg-yellow-900/40 dark:text-yellow-300'
    : user?.plan === 'STARTER'
    ? 'bg-blue-100 text-blue-800 dark:bg-blue-900/40 dark:text-blue-300'
    : 'bg-gray-100 text-gray-700 dark:bg-gray-700 dark:text-gray-300'

  const openPage = (path: string) => {
    setMobileMenuOpen(false)
    navigate(`/${lang}${path}`)
  }

  return (
    <div className="min-h-screen flex flex-col bg-gray-50 dark:bg-gray-900 transition-colors pb-20 sm:pb-0">
      {/* Header */}
      {/* An open menu goes above the cookie banner (z-100), which covers its lower half on small phones */}
      <header className={`sticky top-0 z-[60] border-b border-gray-100 bg-white/80 backdrop-blur-sm dark:bg-gray-900/80 dark:border-gray-700 ${mobileMenuOpen || userMenuOpen ? 'max-md:z-[110]' : ''} ${mobileMenuOpen ? 'max-md:bg-white max-md:dark:bg-gray-900' : ''}`}>
        <div className="mx-auto flex max-w-6xl items-center justify-between gap-2 px-4 py-2.5 md:gap-0 sm:px-6 md:py-4">
          {/* Phones show the mark alone; its alt text names the button */}
          <button onClick={() => openPage('')} className="-ml-1 flex h-11 w-11 items-center justify-center gap-2 hover:opacity-80 transition-opacity md:ml-0 md:h-auto md:w-auto md:justify-start">
            <img src="/logo-animated.svg" alt="remove-bg.to" className="h-9 w-9 rounded-xl md:h-10 md:w-10" />
            <span className="hidden font-display text-lg font-bold text-gray-900 dark:text-white md:inline">remove-bg.to</span>
          </button>

          <div className="flex items-center gap-1 md:gap-3">
            {/* Navigation — desktop */}
            <nav className="hidden items-center gap-1 md:flex">
              <button
                onClick={() => navigate(`/${lang}`)}
                className={`rounded-lg px-3 py-1.5 text-xs font-semibold transition-colors ${
                  isMainPage ? 'bg-indigo-600 text-white' : 'text-gray-600 hover:bg-gray-100 dark:text-gray-400 dark:hover:bg-gray-700 dark:hover:text-gray-200'
                }`}
              >
                {t('nav.home')}
              </button>
              <button
                onClick={() => navigate(`/${lang}/pricing`)}
                className={`rounded-lg px-3 py-1.5 text-xs font-semibold transition-colors ${
                  isPricingPage ? 'bg-indigo-600 text-white' : 'text-gray-600 hover:bg-gray-100 dark:text-gray-400 dark:hover:bg-gray-700 dark:hover:text-gray-200'
                }`}
              >
                {t('nav.pricing')}
              </button>
              <button
                onClick={() => navigate(`/${lang}/api`)}
                className={`rounded-lg px-3 py-1.5 text-xs font-semibold transition-colors ${
                  isApiPage ? 'bg-indigo-600 text-white' : 'text-gray-600 hover:bg-gray-100 dark:text-gray-400 dark:hover:bg-gray-700 dark:hover:text-gray-200'
                }`}
              >
                {t('nav.api')}
              </button>
            </nav>

            {/* Auth section */}
            {!authLoading && (
              user ? (
                // Phones: the dropdown hangs from the header, so large text cannot push it off screen
                <div ref={accountRef} className="relative flex items-center gap-2 max-md:static">
                  {/* User menu trigger */}
                  <button
                    onClick={() => { setMobileMenuOpen(false); setUserMenuOpen(!userMenuOpen) }}
                    aria-expanded={userMenuOpen}
                    className="flex h-11 w-11 items-center justify-center gap-1.5 rounded-full border-gray-200 text-xs font-medium text-gray-600 hover:bg-gray-50 dark:border-gray-600 dark:text-gray-400 dark:hover:bg-gray-700 dark:hover:text-gray-200 transition-colors md:h-auto md:w-auto md:justify-start md:rounded-lg md:border md:px-2 md:py-1.5"
                  >
                    <span className="sr-only md:hidden">{t('nav.account')}: {userDisplayName}</span>
                    <span className={`hidden rounded-full px-2 py-0.5 text-xs font-semibold md:inline ${planColors}`}>
                      {planLabel}
                    </span>
                    {/* Phones show only the avatar; wider screens add it when the name is known */}
                    <span aria-hidden="true" className={`flex h-8 w-8 items-center justify-center rounded-full bg-indigo-600 text-xs font-bold text-white md:h-5 md:w-5 md:text-[10px] ${user.firstName ? '' : 'md:hidden'}`}>
                      {userInitials}
                    </span>
                    <span className="hidden max-w-[120px] truncate md:inline">
                      {user.firstName ? userDisplayName : user.email}
                    </span>
                    <svg className="hidden h-3 w-3 md:block" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                      <path strokeLinecap="round" strokeLinejoin="round" d="M19 9l-7 7-7-7" />
                    </svg>
                  </button>

                  {/* Dropdown menu */}
                  {userMenuOpen && (
                    <div
                      className="absolute right-0 top-full z-50 mt-1 w-52 rounded-xl border border-gray-200 bg-white shadow-lg dark:border-gray-700 dark:bg-gray-800 max-md:right-2 max-md:w-60 max-md:max-w-[calc(100%-1rem)] max-md:max-h-[calc(100dvh-4.5rem)] max-md:overflow-y-auto"
                      onMouseLeave={() => setUserMenuOpen(false)}
                    >
                      {/* Account info + dashboard link */}
                      <button
                        onClick={() => { setUserMenuOpen(false); navigate(`/${lang}/account`) }}
                        className="group flex w-full items-center gap-2 rounded-t-xl px-3 py-2.5 text-left hover:bg-gray-50 dark:hover:bg-gray-700 transition-colors border-b border-gray-100 dark:border-gray-700"
                      >
                        {user.firstName ? (
                          <span className="flex h-7 w-7 shrink-0 items-center justify-center rounded-full bg-indigo-600 text-xs font-bold text-white">
                            {userInitials}
                          </span>
                        ) : (
                          <span className="flex h-7 w-7 shrink-0 items-center justify-center rounded-full bg-gray-200 dark:bg-gray-600 text-xs font-bold text-gray-700 dark:text-gray-200">
                            {userInitials}
                          </span>
                        )}
                        <div className="min-w-0 flex-1">
                          {user.firstName && (
                            <p className="truncate text-xs max-md:text-sm font-semibold text-gray-900 dark:text-white">{userDisplayName}</p>
                          )}
                          <p className="truncate text-[10px] max-md:text-xs text-gray-500 dark:text-gray-400 dark:group-hover:text-gray-300">{user.email}</p>
                          <span className={`mt-1 inline-block rounded-full px-2 py-0.5 text-xs font-semibold md:hidden ${planColors}`}>{planLabel}</span>
                        </div>
                        <svg className="h-3 w-3 shrink-0 text-gray-500 dark:text-gray-400" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                          <path strokeLinecap="round" strokeLinejoin="round" d="M9 5l7 7-7 7" />
                        </svg>
                      </button>
                      <div className="px-3 py-2.5 border-b border-gray-100 dark:border-gray-700">
                        <p className="truncate text-xs font-medium text-gray-900 dark:text-white sr-only">{user.email}</p>
                        {user.monthlyImagesRemaining !== undefined && (() => {
                          const planLimit = user.plan === 'PRO' ? 5000 : user.plan === 'STARTER' ? 500 : 50
                          const used = planLimit - user.monthlyImagesRemaining
                          const pct = Math.round((used / planLimit) * 100)
                          const barColor = pct >= 90 ? 'bg-red-500' : pct >= 70 ? 'bg-amber-400' : 'bg-green-500'
                          return (
                            <div className="mt-1.5">
                              <div className="flex justify-between text-[10px] text-gray-500 dark:text-gray-400 mb-0.5 max-md:text-xs">
                                <span>{user.monthlyImagesRemaining} / {planLimit} {t('api.remainingLabel').toLowerCase()}</span>
                                <span>{pct}%</span>
                              </div>
                              <div className="h-1 w-full rounded-full bg-gray-200 dark:bg-gray-700">
                                <div className={`h-1 rounded-full transition-all ${barColor}`} style={{ width: `${pct}%` }} />
                              </div>
                            </div>
                          )
                        })()}
                      </div>
                      {/* Change password */}
                      <button
                        onClick={() => { setUserMenuOpen(false); setShowChangePasswordModal(true) }}
                        className="flex w-full items-center gap-2 px-3 py-3.5 md:py-2 text-xs max-md:text-sm text-gray-700 hover:bg-gray-50 dark:text-gray-300 dark:hover:bg-gray-700 transition-colors"
                      >
                        <svg className="h-3.5 w-3.5 text-gray-500 dark:text-gray-400" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                          <path strokeLinecap="round" strokeLinejoin="round" d="M12 15v2m-6 4h12a2 2 0 002-2v-6a2 2 0 00-2-2H6a2 2 0 00-2 2v6a2 2 0 002 2zm10-10V7a4 4 0 00-8 0v4h8z" />
                        </svg>
                        {t('auth.changePasswordTitle')}
                      </button>
                      {/* Reset password (fallback) */}
                      <button
                        onClick={() => { setUserMenuOpen(false); navigate(`/${lang}/forgot-password`) }}
                        className="flex w-full items-center gap-2 px-3 py-3.5 md:py-2 text-xs max-md:text-sm text-gray-500 hover:bg-gray-50 dark:text-gray-400 dark:hover:bg-gray-700 dark:hover:text-gray-200 transition-colors"
                      >
                        <svg className="h-3.5 w-3.5 text-gray-500 dark:text-gray-400" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                          <path strokeLinecap="round" strokeLinejoin="round" d="M15 7a2 2 0 012 2m4 0a6 6 0 01-7.743 5.743L11 17H9v2H7v2H4a1 1 0 01-1-1v-2.586a1 1 0 01.293-.707l5.964-5.964A6 6 0 1121 9z" />
                        </svg>
                        {t('auth.forgotPasswordTitle')}
                      </button>
                      {/* Admin panel link — only for admins */}
                      {user.admin && (
                        <button
                          onClick={() => { setUserMenuOpen(false); navigate(`/${lang}/admin`) }}
                          className="flex w-full items-center gap-2 px-3 py-3.5 md:py-2 text-xs max-md:text-sm text-purple-700 hover:bg-purple-50 dark:text-purple-400 dark:hover:bg-purple-900/20 transition-colors"
                        >
                          <svg className="h-3.5 w-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                            <path strokeLinecap="round" strokeLinejoin="round" d="M9 12l2 2 4-4m5.618-4.016A11.955 11.955 0 0112 2.944a11.955 11.955 0 01-8.618 3.04A12.02 12.02 0 003 9c0 5.591 3.824 10.29 9 11.622 5.176-1.332 9-6.03 9-11.622 0-1.042-.133-2.052-.382-3.016z" />
                          </svg>
                          Admin-Panel
                        </button>
                      )}
                      {/* Cancel subscription, or keep a cancelled one */}
                      {(user.plan !== 'FREE' || user.subscriptionCancelAt) && (
                        <button
                          onClick={() => { setUserMenuOpen(false); void toggleSubscription() }}
                          disabled={cancelLoading}
                          className={`flex w-full items-center gap-2 px-3 py-3.5 md:py-2 text-xs max-md:text-sm transition-colors ${user.subscriptionCancelAt
                            ? 'text-gray-700 hover:bg-gray-50 dark:text-gray-300 dark:hover:bg-gray-700'
                            : 'text-red-600 hover:bg-red-50 hover:text-red-700 dark:text-red-400 dark:hover:bg-red-900/20'}`}
                        >
                          <svg className="h-3.5 w-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                            <path strokeLinecap="round" strokeLinejoin="round" d="M18.364 18.364A9 9 0 005.636 5.636m12.728 12.728A9 9 0 015.636 5.636m12.728 12.728L5.636 5.636" />
                          </svg>
                          {cancelLoading ? '…' : t(user.subscriptionCancelAt ? 'auth.resumeSubscription' : 'auth.cancelSubscription')}
                        </button>
                      )}
                      {/* Logout */}
                      <button
                        onClick={() => { setUserMenuOpen(false); logout() }}
                        className="flex w-full items-center gap-2 rounded-b-xl border-t border-gray-100 px-3 py-3.5 md:py-2 text-xs max-md:text-sm text-gray-700 hover:bg-gray-50 dark:border-gray-700 dark:text-gray-300 dark:hover:bg-gray-700 transition-colors"
                      >
                        <svg className="h-3.5 w-3.5 text-gray-500 dark:text-gray-400" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                          <path strokeLinecap="round" strokeLinejoin="round" d="M17 16l4-4m0 0l-4-4m4 4H7m6 4v1a3 3 0 01-3 3H6a3 3 0 01-3-3V7a3 3 0 013-3h4a3 3 0 013 3v1" />
                        </svg>
                        {t('auth.logout')}
                      </button>
                    </div>
                  )}
                </div>
              ) : (
                <button
                  onClick={() => { setMobileMenuOpen(false); setAuthTab('login'); setShowAuthModal(true) }}
                  className="h-11 whitespace-nowrap rounded-xl border border-indigo-200 px-4 text-sm font-semibold text-indigo-600 hover:bg-indigo-50 dark:border-indigo-700 dark:text-indigo-400 dark:hover:bg-indigo-900/30 transition-colors md:h-auto md:whitespace-normal md:rounded-lg md:px-3 md:py-1.5 md:text-xs"
                >
                  {t('auth.tabLogin')}
                </button>
              )
            )}

            {/* Language dropdown — phones have it in the menu */}
            <div className="relative hidden md:block">
              <button
                onClick={() => setLangOpen(!langOpen)}
                className="flex items-center gap-1 rounded-lg border border-gray-200 px-2.5 py-1.5 text-xs font-semibold text-gray-600 hover:bg-gray-50 dark:border-gray-600 dark:text-gray-400 dark:hover:bg-gray-700 dark:hover:text-gray-200 transition-colors"
              >
                <svg className="h-3.5 w-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                  <path strokeLinecap="round" strokeLinejoin="round" d="M21 12a9 9 0 01-9 9m9-9a9 9 0 00-9-9m9 9H3m9 9a9 9 0 01-9-9m9 9c1.657 0 3-4.03 3-9s-1.343-9-3-9m0 18c-1.657 0-3-4.03-3-9s1.343-9 3-9m-9 9a9 9 0 019-9" />
                </svg>
                {lang.toUpperCase()}
                <svg className="h-3 w-3" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                  <path strokeLinecap="round" strokeLinejoin="round" d="M19 9l-7 7-7-7" />
                </svg>
              </button>
              {langOpen && (
                <div
                  className="absolute right-0 top-full z-50 mt-1 w-28 rounded-xl border border-gray-200 bg-white shadow-lg dark:border-gray-700 dark:bg-gray-800"
                  onMouseLeave={() => setLangOpen(false)}
                >
                  {LANGUAGES.map((l) => (
                    <button
                      key={l.code}
                      onClick={() => { handleLangChange(l.code); setLangOpen(false) }}
                      className={`flex w-full items-center gap-2 px-3 py-2 text-xs font-medium transition-colors first:rounded-t-xl last:rounded-b-xl ${
                        lang === l.code
                          ? 'bg-indigo-50 text-indigo-600 dark:bg-indigo-900/30 dark:text-indigo-400'
                          : 'text-gray-700 hover:bg-gray-50 dark:text-gray-300 dark:hover:bg-gray-700'
                      }`}
                    >
                      {l.label} — {l.name}
                    </button>
                  ))}
                </div>
              )}
            </div>

            {/* Dark mode toggle — phones have it in the menu */}
            <button
              onClick={() => setDark(!dark)}
              className="hidden rounded-lg p-1.5 text-gray-500 hover:bg-gray-100 dark:text-gray-400 dark:hover:bg-gray-700 transition-colors md:block"
              title={dark ? 'Light mode' : 'Dark mode'}
            >
              {dark ? (
                <svg className="h-5 w-5" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                  <path strokeLinecap="round" strokeLinejoin="round" d="M12 3v1m0 16v1m9-9h-1M4 12H3m15.364 6.364l-.707-.707M6.343 6.343l-.707-.707m12.728 0l-.707.707M6.343 17.657l-.707.707M16 12a4 4 0 11-8 0 4 4 0 018 0z" />
                </svg>
              ) : (
                <svg className="h-5 w-5" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                  <path strokeLinecap="round" strokeLinejoin="round" d="M20.354 15.354A9 9 0 018.646 3.646 9.003 9.003 0 0012 21a9.003 9.003 0 008.354-5.646z" />
                </svg>
              )}
            </button>

            {/* Menu — mobile only, outermost */}
            <button
              ref={menuButtonRef}
              onClick={() => { setUserMenuOpen(false); setMobileMenuOpen(!mobileMenuOpen) }}
              className="-mr-2 flex h-11 w-11 items-center justify-center rounded-xl text-gray-700 hover:bg-gray-100 dark:text-gray-200 dark:hover:bg-gray-800 transition-colors md:hidden"
              aria-label={t('nav.menu')}
              aria-expanded={mobileMenuOpen}
              aria-controls="mobile-menu"
            >
              <svg className="h-6 w-6" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2} aria-hidden="true">
                <path strokeLinecap="round" strokeLinejoin="round" d={mobileMenuOpen ? 'M6 18L18 6M6 6l12 12' : 'M4 6h16M4 12h16M4 18h16'} />
              </svg>
            </button>
          </div>
        </div>

        {mobileMenuOpen && (
          <MobileMenu
            links={[
              { label: t('nav.home'), active: isMainPage, onSelect: () => openPage('') },
              { label: t('nav.pricing'), active: isPricingPage, onSelect: () => openPage('/pricing') },
              { label: t('nav.api'), active: isApiPage, onSelect: () => openPage('/api') },
            ]}
            languages={LANGUAGES}
            lang={lang}
            onLanguage={(code) => { setMobileMenuOpen(false); handleLangChange(code) }}
            dark={dark}
            onToggleDark={() => setDark(!dark)}
          />
        )}
      </header>

      {/* A tap beside the mobile menu closes it */}
      {mobileMenuOpen && (
        <div aria-hidden="true" className="fixed inset-0 z-[105] bg-gray-900/40 dark:bg-black/60 md:hidden" onClick={() => setMobileMenuOpen(false)} />
      )}

      <div className="flex-1">
      {/* Email verification banner */}
      {user && !user.emailVerified && (
        <div className="mx-auto max-w-6xl px-4 pt-4 sm:px-6">
          <div className="flex items-center justify-between rounded-xl border border-yellow-300 bg-yellow-50 px-4 py-3 dark:bg-yellow-900/20 dark:border-yellow-600">
            <p className="text-sm font-medium text-yellow-800 dark:text-yellow-300">{t('auth.verifyEmailBanner')}</p>
            <button
              onClick={() => fetch('/api/v1/auth/resend-verification', {
                method: 'POST',
                credentials: 'include',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ lang }),
              })}
              className="ml-4 shrink-0 text-xs font-semibold text-yellow-700 hover:underline dark:text-yellow-400"
            >
              {t('auth.resendVerification')}
            </button>
          </div>
        </div>
      )}

      {upgraded && isApiPage && (
        <div className="mx-auto max-w-6xl px-4 pt-6 sm:px-6">
          <div className="flex items-center justify-between rounded-xl border border-green-200 bg-green-50 px-4 py-3 dark:bg-green-900/20 dark:border-green-700">
            <p className="text-sm font-medium text-green-800 dark:text-green-300">
              {t('auth.upgradeSuccess')}
            </p>
            <button onClick={() => setUpgraded(false)} className="ml-4 shrink-0 text-green-600 hover:text-green-800 dark:text-green-400">
              <svg className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                <path strokeLinecap="round" strokeLinejoin="round" d="M6 18L18 6M6 6l12 12" />
              </svg>
            </button>
          </div>
        </div>
      )}

      {/* Verify page */}
      {isVerifyPage && verifyToken && <VerifyPage token={verifyToken} lang={lang} />}

      {/* Forgot password page */}
      {isForgotPasswordPage && (
        <ForgotPasswordPage lang={lang} onBack={() => { setAuthTab('login'); setShowAuthModal(true); navigate(`/${lang}`) }} />
      )}

      {/* Reset password page */}
      {isResetPasswordPage && resetPasswordToken && (
        <ResetPasswordPage token={resetPasswordToken} onBack={() => navigate(`/${lang}`)} />
      )}

      {/* Account / Dashboard page */}
      {isAccountPage && (
        <DashboardPage
          user={user}
          lang={lang}
          onRefresh={refetchUser}
          onChangePassword={() => setShowChangePasswordModal(true)}
          onCheckout={handleUpgrade}
          checkoutLoading={checkoutLoading}
          onResume={toggleSubscription}
          resumeLoading={cancelLoading}
        />
      )}

      {/* Admin page */}
      {isAdminPage && !authLoading && <AdminPage user={user} />}

      {/* API page */}
      {isApiPage && <ApiPage />}

      {/* Datenschutz page */}
      {isDatenschutzPage && <DatenschutzPage />}

      {/* Terms of Service page */}
      {isTermsPage && <NutzungsbedingungenPage />}

      {/* Status page */}
      {isStatusPage && <StatusPage />}

      {/* 404 — unmatched route */}
      {!isKnownPage && <NotFoundPage lang={lang} />}

      {/* Pricing page */}
      {isPricingPage && (
        <PricingPage
          lang={lang}
          isLoggedIn={!!user}
          currentPlan={user?.plan as 'FREE' | 'STARTER' | 'PRO' | undefined}
          onLogin={() => { setAuthTab('login'); setShowAuthModal(true) }}
          onCheckout={handleUpgrade}
          checkoutLoading={checkoutLoading}
        />
      )}

      {/* Upgrade banner for FREE users with files */}
      {isMainPage && user && user.plan === 'FREE' && localFiles.length > 0 && (
        <div className="mx-auto max-w-6xl px-4 pt-4 sm:px-6">
          <div className="flex flex-col gap-3 rounded-xl border border-indigo-200 bg-indigo-50 px-4 py-3 dark:bg-indigo-900/20 dark:border-indigo-700 sm:flex-row sm:items-center sm:justify-between sm:gap-4">
            <div>
              <p className="text-sm font-medium text-indigo-800 dark:text-indigo-300">{t('auth.upgradeTitle')}</p>
              <p className="text-xs text-indigo-600 dark:text-indigo-400">{t('auth.upgradeSubtitle')}</p>
            </div>
            {/* On phones the buttons sit below the text and wrap if both do not fit in one row. */}
            <div className="flex flex-wrap gap-2 sm:shrink-0">
              <button
                onClick={() => handleUpgrade('STARTER')}
                disabled={checkoutLoading !== null}
                className="grow rounded-lg bg-indigo-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-indigo-700 disabled:opacity-60 transition-colors sm:grow-0"
              >
                {checkoutLoading === 'STARTER' ? '…' : t('auth.upgradeBtnStarter')}
              </button>
              <button
                onClick={() => handleUpgrade('PRO')}
                disabled={checkoutLoading !== null}
                className="grow rounded-lg bg-yellow-500 px-3 py-1.5 text-xs font-semibold text-gray-900 hover:bg-yellow-600 disabled:opacity-60 transition-colors sm:grow-0"
              >
                {checkoutLoading === 'PRO' ? '…' : t('auth.upgradeBtnPro')}
              </button>
            </div>
          </div>
        </div>
      )}

      {isMainPage && (
        <main className="relative mx-auto max-w-6xl px-4 py-10 sm:px-6">
          <div aria-hidden="true" className="pointer-events-none absolute inset-x-0 -top-24 -z-10 flex justify-center">
            <div className="h-72 w-72 rounded-full bg-indigo-400/20 blur-[100px] dark:bg-indigo-500/10 sm:h-96 sm:w-96" />
          </div>
          <div className="mb-10 text-center">
            <h1 className="text-3xl font-extrabold tracking-tight text-gray-900 dark:text-white sm:text-4xl">
              {t('hero.title')}
            </h1>
            <p className="mt-3 text-base text-gray-500 dark:text-gray-400 sm:text-lg">
              {t('hero.subtitle', { count: maxFilesPerJob })}
            </p>
          </div>

          {appState === 'idle' && (
            <div ref={dropzoneRef} className="mb-6">
              <DropZone
                onFiles={handleFiles}
                unreadableFiles={unreadableFiles}
                currentCount={localFiles.length}
                maxFilesAllowed={maxFilesPerJob}
                maxSizeMb={maxSizeMb}
                onLimitReached={user?.plan !== 'PRO' ? () => setShowPlansModal(true) : undefined}
              />
              {localFiles.length === 0 && (
                <div className="mt-3">
                  <div className="flex items-center gap-3">
                    <div className="h-px flex-1 bg-gray-200 dark:bg-gray-700" />
                    <span className="text-xs text-gray-500 dark:text-gray-400">{t('dropzone.urlOr')}</span>
                    <div className="h-px flex-1 bg-gray-200 dark:bg-gray-700" />
                  </div>
                  <form onSubmit={handleUrlSubmit} className="mt-3 flex gap-2">
                    <input
                      type="url"
                      value={urlInput}
                      onChange={(e) => setUrlInput(e.target.value)}
                      placeholder={t('dropzone.urlPlaceholder')}
                      className="min-w-0 flex-1 rounded-xl border border-gray-300 bg-white px-4 py-2.5 text-sm text-gray-900 [@media(pointer:coarse)]:text-base placeholder-gray-500 focus:outline-none focus:ring-2 focus:ring-indigo-500 dark:border-gray-600 dark:bg-gray-800 dark:text-white dark:placeholder-gray-400"
                    />
                    <button
                      type="submit"
                      disabled={!urlInput.trim()}
                      className="shrink-0 rounded-xl bg-indigo-600 px-4 py-2.5 text-sm font-semibold text-white transition-colors hover:bg-indigo-700 disabled:opacity-40"
                    >
                      {t('dropzone.urlSubmit')}
                    </button>
                  </form>
                </div>
              )}
            </div>
          )}

          {/* Upload progress bar */}
          {appState === 'submitting' && uploadProgress !== null && (
            <div className="mb-6">
              <div className="flex items-center justify-between mb-1.5">
                <span className="text-xs font-medium text-gray-500 dark:text-gray-400">{t('actions.uploading')}</span>
                <span className="text-xs font-medium text-indigo-600 dark:text-indigo-400">{uploadProgress}%</span>
              </div>
              <div className="w-full bg-gray-200 rounded-full h-2 dark:bg-gray-700">
                <div
                  className="bg-indigo-600 h-2 rounded-full transition-all duration-200"
                  style={{ width: `${uploadProgress}%` }}
                />
              </div>
            </div>
          )}

          {localFiles.length > 0 && (
            <div className="mb-6">
              <FilePreview
                localFiles={localFiles}
                jobFiles={job?.files}
                jobId={job?.id}
                onRemove={appState === 'idle' ? handleRemove : undefined}
                editedImages={editedImages}
                onSaveEdit={handleSaveEdit}
                backgrounds={backgrounds}
                onSaveBackground={handleSaveBackground}
                outputFormat={outputFormat}
                hdDownloadAvailable={!hdCreditUsed && (user?.hdDownloadAvailable ?? false)}
                onHdCreditUsed={() => setHdCreditUsed(true)}
                hdFileId={user?.plan === 'FREE' ? hdFileId : null}
                onHdFile={setHdFileId}
              />
            </div>
          )}

          {submitError && (
            <div className="mb-4 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700 dark:bg-red-900/20 dark:border-red-800 dark:text-red-300">
              {submitError}
            </div>
          )}

          <div className="flex flex-wrap items-center justify-center gap-3">
            {/* Format selector */}
            {(appState === 'idle' || appState === 'processing' || appState === 'done') && localFiles.length > 0 && (
              <div className="flex items-center gap-2">
                <span className="text-xs font-medium text-gray-500 dark:text-gray-400">{t('actions.formatLabel')}</span>
                <div className="flex rounded-lg border border-gray-200 dark:border-gray-600 overflow-hidden text-xs">
                  {OUTPUT_FORMATS.map((fmt) => (
                    <button
                      key={fmt}
                      onClick={() => setOutputFormat(fmt)}
                      className={`px-2.5 py-1 font-medium transition-colors ${
                        outputFormat === fmt
                          ? 'bg-indigo-600 text-white'
                          : 'bg-white text-gray-600 hover:bg-gray-50 dark:bg-gray-800 dark:text-gray-400 dark:hover:bg-gray-700 dark:hover:text-gray-200'
                      }`}
                    >
                      {formatLabel(fmt)}
                    </button>
                  ))}
                </div>
              </div>
            )}

            {appState === 'idle' && localFiles.length > 0 && (
              <button
                onClick={handleSubmit}
                className="inline-flex items-center gap-2 rounded-xl bg-indigo-600 px-6 py-3 text-sm font-semibold text-white shadow-sm hover:bg-indigo-700 focus:outline-none focus:ring-2 focus:ring-indigo-500 focus:ring-offset-2 dark:focus:ring-offset-gray-900"
              >
                <svg className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                  <path strokeLinecap="round" strokeLinejoin="round" d="M13 10V3L4 14h7v7l9-11h-7z" />
                </svg>
                {t('actions.submit')}
              </button>
            )}

            {appState === 'submitting' && (
              <button disabled className="inline-flex items-center gap-2 rounded-xl bg-indigo-400 px-6 py-3 text-sm font-semibold text-white">
                <svg className="h-4 w-4 animate-spin" viewBox="0 0 24 24" fill="none">
                  <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
                  <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8v8H4z" />
                </svg>
                {t('actions.uploading')}
              </button>
            )}

            {appState === 'processing' && (
              <div className="flex items-center gap-2 text-sm text-gray-500 dark:text-gray-400">
                <svg className="h-4 w-4 animate-spin text-indigo-600 dark:text-indigo-400" viewBox="0 0 24 24" fill="none">
                  <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
                  <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8v8H4z" />
                </svg>
                {t('actions.processing')}
              </div>
            )}

            {(appState === 'done' || appState === 'processing') && hasDoneFiles && job && (
              <button
                onClick={handleDownloadZip}
                disabled={zipLoading}
                className="inline-flex items-center gap-2 rounded-xl bg-green-700 px-6 py-3 text-sm font-semibold text-white shadow-sm hover:bg-green-800 disabled:opacity-60 focus:outline-none focus:ring-2 focus:ring-green-500 focus:ring-offset-2 dark:focus:ring-offset-gray-900"
              >
                {zipLoading ? (
                  <>
                    <svg className="h-4 w-4 animate-spin" viewBox="0 0 24 24" fill="none">
                      <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
                      <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8v8H4z" />
                    </svg>
                    {t('actions.zipLoading')}
                  </>
                ) : (
                  <>
                    <svg className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                      <path strokeLinecap="round" strokeLinejoin="round" d="M4 16v2a2 2 0 002 2h12a2 2 0 002-2v-2M7 10l5 5 5-5M12 15V3" />
                    </svg>
                    {t('actions.downloadZip')}{Object.keys(editedImages).length > 0 && ' ✓'}
                  </>
                )}
              </button>
            )}

            {(appState === 'done' || (appState === 'idle' && localFiles.length > 0)) && (
              <button
                onClick={handleReset}
                className="rounded-xl border border-gray-300 bg-white px-5 py-3 text-sm font-medium text-gray-600 hover:bg-gray-50 dark:border-gray-600 dark:bg-gray-800 dark:text-gray-300 dark:hover:bg-gray-700 focus:outline-none focus:ring-2 focus:ring-gray-400"
              >
                {t('actions.reset')}
              </button>
            )}
          </div>
        </main>
      )}

      {isMainPage && appState === 'idle' && localFiles.length === 0 && (
        <LandingContent />
      )}

      </div>{/* flex-1 end */}

      <footer className="mt-16 border-t border-gray-100 py-6 text-center text-xs text-gray-500 dark:border-gray-700 dark:text-gray-400">
        <p>{t('footer.notice')}</p>
        <p className="mt-2 flex items-center justify-center gap-3">
          <button onClick={() => navigate(`/${lang}/datenschutz`)} className="hover:text-gray-600 dark:hover:text-gray-300 hover:underline transition-colors">
            {t('footer.privacy')}
          </button>
          <span>·</span>
          <button onClick={() => navigate(`/${lang}/nutzungsbedingungen`)} className="hover:text-gray-600 dark:hover:text-gray-300 hover:underline transition-colors">
            {t('footer.terms')}
          </button>
          <span>·</span>
          <a href="mailto:info@remove-bg.to" className="hover:text-gray-600 dark:hover:text-gray-300 hover:underline transition-colors">
            {t('footer.contact')}
          </a>
        </p>
      </footer>

      {showMobileBar && (
        <div className="fixed inset-x-0 bottom-0 z-40 border-t border-gray-100 bg-white/95 p-3 backdrop-blur-sm dark:border-gray-700 dark:bg-gray-900/95 sm:hidden" style={{ paddingBottom: 'max(0.75rem, env(safe-area-inset-bottom))' }}>
          <button
            onClick={localFiles.length > 0
              ? handleSubmit
              : () => dropzoneRef.current?.querySelector<HTMLInputElement>('input[type="file"]')?.click()}
            className="flex w-full items-center justify-center gap-2 rounded-xl bg-indigo-600 px-4 py-3 text-sm font-semibold text-white shadow-sm hover:bg-indigo-700 transition-colors"
          >
            {localFiles.length > 0 ? t('actions.submit') : t('mobileCta.upload')}
          </button>
        </div>
      )}

      <CookieBanner aboveMobileBar={showMobileBar} />

      {showAuthModal && (
        <AuthModal
          initialTab={authTab}
          onClose={() => setShowAuthModal(false)}
          onSuccess={(userData) => { login(userData); setHdCreditUsed(false); window.location.reload() }}
          onForgotPassword={() => { setShowAuthModal(false); navigate(`/${lang}/forgot-password`) }}
        />
      )}

      {showChangePasswordModal && (
        <ChangePasswordModal onClose={() => setShowChangePasswordModal(false)} />
      )}

      {showUpgradeModal && (
        <UpgradeModal
          cancelled={Boolean(user?.subscriptionCancelAt)}
          onUpgraded={refetchUser}
          onClose={() => setShowUpgradeModal(false)}
        />
      )}
      {showPlansModal && (
        <PlansModal
          onClose={() => setShowPlansModal(false)}
          onLogin={() => { setShowPlansModal(false); setAuthTab('login'); setShowAuthModal(true) }}
          onCheckout={async (plan) => { await handleUpgrade(plan) }}
          checkoutLoading={checkoutLoading}
          isLoggedIn={!!user}
          currentPlan={user?.plan as 'FREE' | 'STARTER' | 'PRO' | undefined}
        />
      )}
    </div>
  )
}
