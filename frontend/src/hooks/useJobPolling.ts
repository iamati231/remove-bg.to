import { useEffect, useRef, useCallback } from 'react'
import { getJob } from '../api'
import type { Job } from '../types'

const POLL_INTERVAL_MS = 2000

export function useJobPolling(
  jobId: string | null,
  onUpdate: (job: Job) => void,
) {
  const timerRef = useRef<ReturnType<typeof setTimeout> | null>(null)
  const activeRef = useRef(false)

  const stop = useCallback(() => {
    activeRef.current = false
    if (timerRef.current) {
      clearTimeout(timerRef.current)
      timerRef.current = null
    }
  }, [])

  useEffect(() => {
    if (!jobId) return

    activeRef.current = true

    const poll = async () => {
      if (!activeRef.current) return
      try {
        const job = await getJob(jobId)
        onUpdate(job)

        const allDone = job.files.every(
          (f) => f.status === 'done' || f.status === 'error',
        )
        if (!allDone && activeRef.current) {
          timerRef.current = setTimeout(poll, POLL_INTERVAL_MS)
        }
      } catch {
        // Retry on network errors
        if (activeRef.current) {
          timerRef.current = setTimeout(poll, POLL_INTERVAL_MS * 2)
        }
      }
    }

    poll()

    return stop
  }, [jobId, onUpdate, stop])

  return { stop }
}
