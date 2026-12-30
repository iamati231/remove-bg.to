import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import * as Sentry from '@sentry/react'
import { StatusBadge } from './StatusBadge'
import { ImageModal } from './ImageModal'
import { ResultImage } from './ResultImage'
import { getFileDownloadUrl, hdDownloadFile } from '../api'
import { trackEvent } from '../hooks/useAnalytics'
import { compositeAndExport, getExtension } from '../utils/imageUtils'
import type { OutputFormat } from '../utils/imageUtils'
import type { JobFile, LocalFile } from '../types'

interface Props {
  localFiles: LocalFile[]
  jobFiles?: JobFile[]
  jobId?: string
  onRemove?: (index: number) => void
  editedImages?: Record<string, string>
  onSaveEdit?: (fileId: string, dataUrl: string) => void
  backgrounds?: Record<string, string>
  onSaveBackground?: (fileId: string, bg: string) => void
  outputFormat?: OutputFormat
  hdDownloadAvailable?: boolean
  onHdCreditUsed?: () => void
  /** Keeps its HD button even without a credit. */
  hdFileId?: string | null
  onHdFile?: (fileId: string | null) => void
}

const CHECKERBOARD: React.CSSProperties = {
  backgroundImage: 'linear-gradient(45deg,#ccc 25%,transparent 25%),linear-gradient(-45deg,#ccc 25%,transparent 25%),linear-gradient(45deg,transparent 75%,#ccc 75%),linear-gradient(-45deg,transparent 75%,#ccc 75%)',
  backgroundSize: '12px 12px',
  backgroundPosition: '0 0,0 6px,6px -6px,-6px 0',
  backgroundColor: '#f0f0f0',
}

function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}

function basename(name: string): string {
  const noExt = name.replace(/\.[^.]+$/, '')
  return noExt.length > 20 ? noExt.slice(0, 18) + '…' : noExt
}

export function FilePreview({
  localFiles,
  jobFiles,
  jobId,
  onRemove,
  editedImages = {},
  onSaveEdit,
  backgrounds = {},
  onSaveBackground,
  outputFormat = 'png',
  hdDownloadAvailable,
  onHdCreditUsed,
  hdFileId,
  onHdFile,
}: Props) {
  const { t } = useTranslation()
  const [modalIndex, setModalIndex] = useState<number | null>(null)
  const [modalTab, setModalTab] = useState<'compare' | 'edit'>('compare')
  const [downloadingIndex, setDownloadingIndex] = useState<number | null>(null)
  const [hdDownloading, setHdDownloading] = useState<number | null>(null)

  const openModal = (index: number, tab: 'compare' | 'edit') => {
    setModalTab(tab)
    setModalIndex(index)
  }

  const modalFile = modalIndex !== null ? localFiles[modalIndex] : null
  const modalJobFile = modalIndex !== null ? jobFiles?.[modalIndex] : null

  const handleQuickDownload = async (i: number, lf: LocalFile, jf: JobFile) => {
    if (!jobId || downloadingIndex !== null) return
    setDownloadingIndex(i)
    try {
      const bg = backgrounds[jf.id] ?? 'transparent'
      const ext = getExtension(outputFormat)
      let blob: Blob

      // Simple case: no edits, transparent background, PNG → direct fetch (no canvas needed)
      if (!editedImages[jf.id] && bg === 'transparent' && outputFormat === 'png') {
        const res = await fetch(getFileDownloadUrl(jobId, jf.id))
        if (!res.ok) throw new Error(`Download failed: ${res.status}`)
        blob = await res.blob()
      } else {
        const src = editedImages[jf.id] ?? getFileDownloadUrl(jobId, jf.id)
        blob = await compositeAndExport(src, bg, outputFormat)
      }

      const url = URL.createObjectURL(blob)
      const a = document.createElement('a')
      a.href = url
      a.download = `${lf.file.name.replace(/\.[^.]+$/, '')}_no-bg.${ext}`
      a.click()
      URL.revokeObjectURL(url)
      trackEvent('image_download', { format: outputFormat, hd: false })
    } catch (e) {
      Sentry.captureException(e)
      alert(t('filePreview.downloadFailed'))
    } finally {
      setDownloadingIndex(null)
    }
  }

  const handleHdDownload = async (i: number, lf: LocalFile, jf: JobFile) => {
    if (!jobId || hdDownloading !== null) return
    setHdDownloading(i)
    try {
      const blob = await hdDownloadFile(jobId, jf.id)
      onHdFile?.(jf.id)
      const url = URL.createObjectURL(blob)
      const a = document.createElement('a')
      a.href = url
      a.download = `${lf.file.name.replace(/\.[^.]+$/, '')}_no-bg_hd.png`
      a.click()
      URL.revokeObjectURL(url)
      trackEvent('image_download', { format: 'png', hd: true })
      onHdCreditUsed?.()
    } catch (e) {
      const msg = e instanceof Error ? e.message : ''
      if (msg === 'too_many_requests') {
        alert(t('errors.TOO_MANY_REQUESTS'))
      } else if (msg === 'hd_credit_exhausted') {
        if (jf.id === hdFileId) onHdFile?.(null)
        alert(t('filePreview.hdCreditExhausted'))
      } else {
        // The server may have charged before the connection dropped.
        onHdFile?.(jf.id)
        Sentry.captureException(e)
        alert(t('filePreview.hdDownloadFailed'))
      }
    } finally {
      setHdDownloading(null)
    }
  }

  return (
    <>
      <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-4 xl:grid-cols-5">
        {localFiles.map((lf, i) => {
          const jf = jobFiles?.[i]
          const isDone = jf?.status === 'done'
          const isError = jf?.status === 'error'
          const isDownloading = downloadingIndex === i

          return (
            <div
              key={lf.file.name + i}
              className="group relative flex flex-col gap-2 rounded-xl border border-gray-200 bg-white p-2 shadow-sm dark:border-gray-700 dark:bg-gray-800 overflow-hidden"
            >
              {/* Per-card progress bar */}
              {jf && (
                <div className="absolute bottom-0 left-0 right-0 h-1 bg-gray-100 dark:bg-gray-700">
                  {jf.status === 'queued' && (
                    <div className="h-full w-1/4 bg-gray-300 dark:bg-gray-500 rounded-r-full" />
                  )}
                  {jf.status === 'processing' && (
                    <div className="h-full bg-indigo-500 rounded-r-full animate-[progress_1.6s_ease-in-out_infinite]"
                      style={{ animation: 'indeterminate 1.6s ease-in-out infinite' }}
                    />
                  )}
                  {jf.status === 'done' && (
                    <div className="h-full w-full bg-green-500 transition-all duration-500" />
                  )}
                  {jf.status === 'error' && (
                    <div className="h-full w-full bg-red-500" />
                  )}
                </div>
              )}
              {/* Thumbnail */}
              <div
                className="relative aspect-square overflow-hidden rounded-lg"
                style={isDone && jf ? CHECKERBOARD : { backgroundColor: '#f3f4f6' }}
              >
                {/* Show processed result when done, otherwise show original */}
                {isDone && jobId && jf ? (
                  <button
                    onClick={() => openModal(i, 'compare')}
                    className="absolute inset-0 w-full h-full"
                    title={t('filePreview.compare')}
                  >
                    <ResultImage
                      src={editedImages[jf.id] ?? getFileDownloadUrl(jobId, jf.id)}
                      alt={lf.file.name}
                      background={backgrounds[jf.id] ?? 'transparent'}
                    />
                    <span className="absolute inset-0 flex items-center justify-center opacity-0 hover:opacity-100 transition-opacity bg-black/20 rounded-lg">
                      <span className="text-xs font-semibold text-white drop-shadow bg-black/40 px-2 py-1 rounded-md">{t('filePreview.compare')}</span>
                    </span>
                  </button>
                ) : (
                  <>
                    <img
                      src={lf.preview}
                      alt={lf.file.name}
                      className={`h-full w-full object-cover transition-opacity duration-300 ${jf?.status === 'processing' ? 'opacity-50' : 'opacity-100'}`}
                    />
                    {jf?.status === 'processing' && (
                      <div className="absolute inset-0 flex items-center justify-center">
                        <svg className="h-8 w-8 text-indigo-600 drop-shadow animate-spin" viewBox="0 0 24 24" fill="none">
                          <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
                          <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8v8H4z" />
                        </svg>
                      </div>
                    )}
                  </>
                )}
              </div>

              {/* Info */}
              <div className="min-w-0">
                <p className="truncate text-xs font-medium text-gray-800 dark:text-gray-200" title={lf.file.name}>
                  {basename(lf.file.name)}
                </p>
                <p className="text-xs text-gray-500 dark:text-gray-400">{formatBytes(lf.file.size)}</p>
              </div>

              {/* Status */}
              {jf && <StatusBadge status={jf.status} />}
              {isError && jf?.errorMessage && (
                <p className="text-xs text-red-600 dark:text-red-400">{jf.errorMessage}</p>
              )}

              {/* Action buttons for done files */}
              {isDone && jobId && jf && (
                // Wraps in narrow cards: the pencil then gets its own line.
                <div className="mt-auto flex flex-wrap gap-1">
                  {/* Quick download button */}
                  <button
                    onClick={() => handleQuickDownload(i, lf, jf)}
                    disabled={isDownloading}
                    className="flex flex-[999_1_0%] items-center justify-center gap-1 rounded-lg bg-indigo-600 px-2 py-1.5 text-xs font-semibold text-white hover:bg-indigo-700 disabled:opacity-60 focus:outline-none focus:ring-2 focus:ring-indigo-500"
                    title={t('filePreview.quickDownload')}
                  >
                    {isDownloading ? (
                      <svg className="h-3 w-3 animate-spin" viewBox="0 0 24 24" fill="none">
                        <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
                        <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8v8H4z" />
                      </svg>
                    ) : (
                      <svg className="h-3 w-3" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                        <path strokeLinecap="round" strokeLinejoin="round" d="M4 16v2a2 2 0 002 2h12a2 2 0 002-2v-2M7 10l5 5 5-5M12 15V3" />
                      </svg>
                    )}
                    {t('filePreview.download')} ({getExtension(outputFormat).toUpperCase()})
                  </button>
                  {/* Edit / compare modal button */}
                  <button
                    onClick={() => openModal(i, 'edit')}
                    className="flex grow items-center justify-center rounded-lg border border-gray-200 bg-white px-2 py-1.5 text-gray-500 hover:bg-gray-50 dark:border-gray-600 dark:bg-gray-700 dark:text-gray-300 dark:hover:bg-gray-600 focus:outline-none focus:ring-2 focus:ring-gray-400"
                    title={t('modal.tabEdit')}
                  >
                    <svg className="h-3 w-3" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                      <path strokeLinecap="round" strokeLinejoin="round" d="M15.232 5.232l3.536 3.536M9 13l6.586-6.586a2 2 0 012.828 0l.172.172a2 2 0 010 2.828L12 16H9v-3z" />
                    </svg>
                  </button>
                </div>
              )}
              {isDone && jobId && jf && (hdDownloadAvailable || jf.id === hdFileId) && (
                <button
                  onClick={() => handleHdDownload(i, lf, jf)}
                  disabled={hdDownloading !== null}
                  className="flex items-center justify-center gap-1 rounded-lg border border-yellow-400 bg-yellow-50 px-2 py-1.5 text-xs font-semibold text-yellow-700 hover:bg-yellow-100 disabled:opacity-60 dark:bg-yellow-900/20 dark:border-yellow-600 dark:text-yellow-300 focus:outline-none"
                  title={t('filePreview.hdDownloadTitle')}
                >
                  {hdDownloading === i ? (
                    <svg className="h-3 w-3 animate-spin" viewBox="0 0 24 24" fill="none">
                      <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
                      <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8v8H4z" />
                    </svg>
                  ) : (
                    <svg className="h-3 w-3" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                      <path strokeLinecap="round" strokeLinejoin="round" d="M9 12l2 2 4-4m6 2a9 9 0 11-18 0 9 9 0 0118 0z" />
                    </svg>
                  )}
                  HD
                </button>
              )}

              {/* Remove button (only before submit) */}
              {!jf && onRemove && (
                <button
                  onClick={() => onRemove(i)}
                  aria-label="Datei entfernen"
                  className="absolute right-1 top-1 rounded-full bg-white/80 p-1 text-gray-500 shadow transition-opacity [@media(hover:hover)]:opacity-0 group-hover:opacity-100 hover:text-red-600 focus:opacity-100 dark:bg-gray-700/80 dark:text-gray-400"
                >
                  <svg className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                    <path strokeLinecap="round" strokeLinejoin="round" d="M6 18L18 6M6 6l12 12" />
                  </svg>
                </button>
              )}
            </div>
          )
        })}
      </div>

      {/* Vorher/Nachher Modal */}
      {modalFile && modalJobFile && jobId && (
        <ImageModal
          originalSrc={modalFile.preview}
          processedSrc={editedImages[modalJobFile.id] ?? getFileDownloadUrl(jobId, modalJobFile.id)}
          filename={`${basename(modalFile.file.name)}_no-bg`}
          onClose={() => setModalIndex(null)}
          initialTab={modalTab}
          onSaveEdit={(dataUrl) => onSaveEdit?.(modalJobFile.id, dataUrl)}
          initialBackground={backgrounds[modalJobFile.id]}
          onBackgroundChange={(bg) => onSaveBackground?.(modalJobFile.id, bg)}
          outputFormat={outputFormat}
        />
      )}
    </>
  )
}
