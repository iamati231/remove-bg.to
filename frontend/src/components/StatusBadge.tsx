import { useTranslation } from 'react-i18next'
import type { FileStatus } from '../types'

const STYLES: Record<FileStatus, string> = {
  queued:     'bg-gray-100 text-gray-600 dark:bg-gray-700 dark:text-gray-300',
  uploading:  'bg-blue-100 text-blue-700 dark:bg-blue-900/40 dark:text-blue-300',
  processing: 'bg-yellow-100 text-yellow-700 dark:bg-yellow-900/40 dark:text-yellow-300',
  done:       'bg-green-100 text-green-700 dark:bg-green-900/40 dark:text-green-300',
  error:      'bg-red-100 text-red-700 dark:bg-red-900/40 dark:text-red-300',
}

export function StatusBadge({ status }: { status: FileStatus }) {
  const { t } = useTranslation()
  return (
    <span className={`inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-xs font-medium ${STYLES[status]}`}>
      {status === 'processing' && (
        <svg className="h-3 w-3 animate-spin" viewBox="0 0 24 24" fill="none">
          <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
          <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8v8H4z" />
        </svg>
      )}
      {t(`status.${status}`)}
    </span>
  )
}
