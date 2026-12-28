import { useState, useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import * as Sentry from '@sentry/react'
import { BeforeAfterSlider } from './BeforeAfterSlider'
import { BackgroundPicker } from './BackgroundPicker'
import { ImageEditor } from './ImageEditor'
import { compositeAndExport, getExtension } from '../utils/imageUtils'
import type { OutputFormat } from '../utils/imageUtils'

interface Props {
  originalSrc: string
  processedSrc: string
  /** filename without extension */
  filename: string
  onClose: () => void
  onSaveEdit: (dataUrl: string) => void
  initialBackground?: string
  onBackgroundChange?: (bg: string) => void
  outputFormat?: OutputFormat
  initialTab?: Tab
}

type Tab = 'compare' | 'edit'

export function ImageModal({
  originalSrc,
  processedSrc,
  filename,
  onClose,
  onSaveEdit,
  initialBackground,
  onBackgroundChange,
  outputFormat = 'png',
  initialTab = 'compare',
}: Props) {
  const { t } = useTranslation()
  const [tab, setTab] = useState<Tab>(initialTab)
  const [background, setBackground] = useState(initialBackground ?? 'transparent')
  const [downloading, setDownloading] = useState(false)

  const handleBackgroundChange = (bg: string) => {
    setBackground(bg)
    onBackgroundChange?.(bg)
  }

  useEffect(() => {
    const handler = (e: KeyboardEvent) => { if (e.key === 'Escape') onClose() }
    window.addEventListener('keydown', handler)
    return () => window.removeEventListener('keydown', handler)
  }, [onClose])

  const handleDownload = async () => {
    setDownloading(true)
    try {
      const blob = await compositeAndExport(processedSrc, background, outputFormat)
      const ext = getExtension(outputFormat)
      const url = URL.createObjectURL(blob)
      const a = document.createElement('a')
      a.href = url
      a.download = `${filename}.${ext}`
      a.click()
      URL.revokeObjectURL(url)
    } catch (e) {
      Sentry.captureException(e)
      alert(t('filePreview.downloadFailed'))
    } finally {
      setDownloading(false)
    }
  }

  const handleExport = (dataUrl: string) => {
    onSaveEdit(dataUrl)
    setTab('compare')
  }

  return (
    <div
      className="fixed inset-0 z-50 flex items-end justify-center bg-black/70 p-0 backdrop-blur-sm sm:items-center sm:p-4"
      onClick={(e) => { if (e.target === e.currentTarget) onClose() }}
    >
      <div
        className={`flex w-full flex-col gap-4 rounded-t-2xl bg-white p-4 shadow-2xl transition-all dark:bg-gray-800 sm:rounded-2xl sm:p-5 ${tab === 'edit' ? 'sm:max-w-2xl' : 'sm:max-w-lg'}`}
        style={{ maxHeight: '92dvh', overflowY: 'auto' }}
      >
        {/* Header */}
        <div className="flex items-center justify-between">
          {/* Tabs */}
          <div className="flex rounded-lg border border-gray-200 overflow-hidden text-sm dark:border-gray-600">
            <button
              onClick={() => setTab('compare')}
              className={`px-3 py-1.5 font-medium transition-colors ${tab === 'compare' ? 'bg-gray-900 text-white dark:bg-gray-100 dark:text-gray-900' : 'bg-white text-gray-600 hover:bg-gray-50 dark:bg-gray-700 dark:text-gray-300 dark:hover:bg-gray-600'}`}
            >
              {t('modal.tabCompare')}
            </button>
            <button
              onClick={() => setTab('edit')}
              className={`px-3 py-1.5 font-medium transition-colors border-l border-gray-200 dark:border-gray-600 ${tab === 'edit' ? 'bg-gray-900 text-white dark:bg-gray-100 dark:text-gray-900' : 'bg-white text-gray-600 hover:bg-gray-50 dark:bg-gray-700 dark:text-gray-300 dark:hover:bg-gray-600'}`}
            >
              {t('modal.tabEdit')}
            </button>
          </div>

          <button
            onClick={onClose}
            className="rounded-lg p-1 text-gray-500 hover:bg-gray-100 hover:text-gray-600 dark:text-gray-400 dark:hover:bg-gray-700 dark:hover:text-gray-300"
          >
            <svg className="h-5 w-5" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
              <path strokeLinecap="round" strokeLinejoin="round" d="M6 18L18 6M6 6l12 12" />
            </svg>
          </button>
        </div>

        {tab === 'compare' && (
          <>
            <BeforeAfterSlider
              originalSrc={originalSrc}
              processedSrc={processedSrc}
              background={background}
            />
            <BackgroundPicker value={background} onChange={handleBackgroundChange} />
            <button
              onClick={handleDownload}
              disabled={downloading}
              className="flex w-full items-center justify-center gap-2 rounded-xl bg-indigo-600 px-4 py-2.5 text-sm font-semibold text-white shadow-sm hover:bg-indigo-700 disabled:opacity-60 focus:outline-none focus:ring-2 focus:ring-indigo-500"
            >
              {downloading ? (
                <>
                  <svg className="h-4 w-4 animate-spin" viewBox="0 0 24 24" fill="none">
                    <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
                    <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8v8H4z" />
                  </svg>
                  {t('modal.downloading')}
                </>
              ) : (
                <>
                  <svg className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                    <path strokeLinecap="round" strokeLinejoin="round" d="M4 16v2a2 2 0 002 2h12a2 2 0 002-2v-2M7 10l5 5 5-5M12 15V3" />
                  </svg>
                  {t('modal.download')} ({getExtension(outputFormat).toUpperCase()})
                </>
              )}
            </button>
          </>
        )}

        {tab === 'edit' && (
          <ImageEditor
            resultUrl={processedSrc}
            originalSrc={originalSrc}
            onExport={handleExport}
          />
        )}
      </div>
    </div>
  )
}
