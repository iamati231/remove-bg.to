import { useCallback } from 'react'
import { useDropzone } from 'react-dropzone'
import { useTranslation } from 'react-i18next'

const ACCEPTED_TYPES = {
  'image/png': ['.png'],
  'image/jpeg': ['.jpg', '.jpeg'],
  'image/webp': ['.webp'],
  'image/heic': ['.heic'],
  'image/heif': ['.heif'],
}

const DEFAULT_MAX_FILES = 5
const DEFAULT_MAX_SIZE_MB = 5

interface Props {
  onFiles: (files: File[]) => void
  disabled?: boolean
  currentCount?: number
  maxFilesAllowed?: number
  maxSizeMb?: number
  onLimitReached?: () => void
  /** Picked files that passed the checks here but could not be converted afterwards. */
  unreadableFiles?: string[]
}

export function DropZone({ onFiles, disabled, currentCount = 0, maxFilesAllowed = DEFAULT_MAX_FILES, maxSizeMb = DEFAULT_MAX_SIZE_MB, onLimitReached, unreadableFiles = [] }: Props) {
  const { t } = useTranslation()
  const maxSizeBytes = maxSizeMb * 1024 * 1024
  const remaining = maxFilesAllowed - currentCount

  const onDrop = useCallback(
    (accepted: File[]) => onFiles(accepted.slice(0, remaining)),
    [onFiles, remaining],
  )

  const { getRootProps, getInputProps, isDragActive, fileRejections } = useDropzone({
    onDrop,
    accept: ACCEPTED_TYPES,
    maxFiles: remaining,
    // With one slot left, the phone's photo picker offers a single photo.
    multiple: remaining > 1,
    maxSize: maxSizeBytes,
    disabled: disabled || remaining <= 0,
  })

  // Too many files are rejected one by one with the same text, so show each line once.
  const rejected = new Set(fileRejections.flatMap((r) =>
    r.errors.map((e) => {
      if (e.code === 'file-too-large') return t('dropzone.errorTooLarge', { name: r.file.name, maxMb: maxSizeMb })
      if (e.code === 'file-invalid-type') return t('dropzone.errorInvalidType', { name: r.file.name })
      if (e.code === 'too-many-files') return t('dropzone.errorTooMany', { count: maxFilesAllowed })
      return e.message
    }),
  ))
  const errors = [...rejected, ...unreadableFiles.map((name) => t('dropzone.errorUnreadable', { name }))]

  return (
    <div className="flex flex-col gap-3">
      <div className="relative">
      <div
        {...getRootProps()}
        className={[
          'flex cursor-pointer flex-col items-center justify-center gap-4 rounded-2xl border-2 border-dashed p-10 text-center transition-colors',
          isDragActive
            ? 'border-indigo-500 bg-indigo-50 dark:bg-indigo-950/30'
            : disabled || remaining <= 0
            ? 'cursor-not-allowed border-gray-200 bg-gray-50 opacity-60 dark:border-gray-700 dark:bg-gray-800'
            : 'border-gray-300 bg-white hover:border-indigo-400 hover:bg-indigo-50/40 dark:border-gray-600 dark:bg-gray-800 dark:hover:border-indigo-500 dark:hover:bg-indigo-950/20',
        ].join(' ')}
        role="button"
        aria-label={t('dropzone.inactive')}
        tabIndex={disabled ? -1 : 0}
      >
        <input {...getInputProps()} />

        <div className="flex h-14 w-14 items-center justify-center rounded-full bg-indigo-100 dark:bg-indigo-900/50">
          <svg className="h-7 w-7 text-indigo-600 dark:text-indigo-400" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={1.5}>
            <path strokeLinecap="round" strokeLinejoin="round" d="M3 16.5v2.25A2.25 2.25 0 005.25 21h13.5A2.25 2.25 0 0021 18.75V16.5m-13.5-9L12 3m0 0l4.5 4.5M12 3v13.5" />
          </svg>
        </div>

        <div>
          {isDragActive ? (
            <p className="text-base font-semibold text-indigo-600 dark:text-indigo-400">{t('dropzone.dragActive')}</p>
          ) : (
            <>
              <p className="text-base font-semibold text-gray-700 dark:text-gray-200">
                {t('dropzone.inactive')}{' '}
                <span className="text-indigo-600 underline dark:text-indigo-400">{t('dropzone.select')}</span>
              </p>
              <p className="mt-1 text-sm text-gray-500 dark:text-gray-400">
                {t('dropzone.hint', { count: maxFilesAllowed, maxMb: maxSizeMb })}
              </p>
              <p className="mt-1 text-xs text-gray-500 dark:text-gray-400">
                {t('dropzone.paste')}
              </p>
            </>
          )}
        </div>
      </div>

      {remaining <= 0 && onLimitReached && (
        <div
          className="absolute inset-0 cursor-pointer rounded-2xl"
          onClick={onLimitReached}
          onDragEnter={(e) => { e.preventDefault(); onLimitReached(); }}
          onDragOver={(e) => e.preventDefault()}
          title="Upgrade to add more images"
        />
      )}
      </div>

      {errors.length > 0 && (
        <ul className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-700 dark:bg-red-900/20 dark:border-red-800 dark:text-red-300">
          {errors.map((e, i) => <li key={i}>{e}</li>)}
        </ul>
      )}
    </div>
  )
}
