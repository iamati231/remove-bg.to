import axios from 'axios'
import type { Job } from './types'

const BASE = '/api/v1'

// Global axios instance — always sends HttpOnly cookie
const api = axios.create({ withCredentials: true })

export async function createJob(
  files: File[],
  onUploadProgress?: (percent: number) => void,
): Promise<Job> {
  const form = new FormData()
  files.forEach((f) => form.append('files', f))
  const headers: Record<string, string> = {}
  if (token) headers['Authorization'] = `Bearer ${token}`
  const { data } = await axios.post<Job>(`${BASE}/jobs`, form, {
    headers,
    withCredentials: true,
    onUploadProgress: (e) => {
      if (e.total && onUploadProgress) {
        onUploadProgress(Math.round((e.loaded * 100) / e.total))
      }
    },
  })
  return data
}

export async function getJob(jobId: string): Promise<Job> {
  const { data } = await api.get<Job>(`${BASE}/jobs/${jobId}`)
  return data
}

export function getFileDownloadUrl(jobId: string, fileId: string): string {
  return `${BASE}/jobs/${jobId}/files/${fileId}`
}

export function getArchiveUrl(jobId: string): string {
  return `${BASE}/jobs/${jobId}/archive`
}

export async function deleteJob(jobId: string): Promise<void> {
  await api.delete(`${BASE}/jobs/${jobId}`)
}

export async function hdDownloadFile(jobId: string, fileId: string, token?: string | null): Promise<Blob> {
  const headers: Record<string, string> = {}
  if (token) headers.Authorization = `Bearer ${token}`
  const res = await fetch(`${BASE}/jobs/${jobId}/files/${fileId}/hd`, {
    method: 'POST',
    credentials: 'include',
    headers,
  })
  if (res.status === 429) throw new Error('hd_credit_exhausted')
  if (!res.ok) throw new Error(`HD download failed: ${res.status}`)
  return res.blob()
}

export async function createCheckout(plan: 'STARTER' | 'PRO', token?: string | null): Promise<string> {
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
  }
  if (token) headers.Authorization = `Bearer ${token}`
  const res = await fetch(`${BASE}/user/checkout`, {
    method: 'POST',
    credentials: 'include',
    headers,
    body: JSON.stringify({ plan }),
  })
  const data = await res.json()
  if (!res.ok) throw new Error(data.error || 'Checkout failed')
  return data.url as string
}

export async function cancelSubscription(token?: string | null): Promise<void> {
  const headers: Record<string, string> = {}
  if (token) headers.Authorization = `Bearer ${token}`
  const res = await fetch(`${BASE}/user/cancel-subscription`, {
    method: 'POST',
    credentials: 'include',
    headers,
  })
  const data = await res.json()
  if (!res.ok) throw new Error(data.error || 'Cancellation failed')
}
