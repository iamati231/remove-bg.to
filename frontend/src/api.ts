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
  const { data } = await api.post<Job>(`${BASE}/jobs`, form, {
    onUploadProgress: (e) => {
      if (e.total && onUploadProgress) {
        onUploadProgress(Math.round((e.loaded * 100) / e.total))
      }
    },
  })
  return data
}

export async function createJobFromUrl(imageUrl: string): Promise<Job> {
  const { data } = await api.post<Job>(`${BASE}/jobs/from-url`, { url: imageUrl })
  return data
}

export async function getJob(jobId: string): Promise<Job> {
  const { data } = await api.get<Job>(`${BASE}/jobs/${jobId}`)
  return data
}

export function getFileDownloadUrl(jobId: string, fileId: string): string {
  return `${BASE}/jobs/${jobId}/files/${fileId}`
}

export function getFileInputUrl(jobId: string, fileId: string): string {
  return `${BASE}/jobs/${jobId}/files/${fileId}/input`
}

export function getArchiveUrl(jobId: string): string {
  return `${BASE}/jobs/${jobId}/archive`
}

export async function deleteJob(jobId: string): Promise<void> {
  await api.delete(`${BASE}/jobs/${jobId}`)
}

export async function hdDownloadFile(jobId: string, fileId: string): Promise<Blob> {
  const res = await fetch(`${BASE}/jobs/${jobId}/files/${fileId}/hd`, {
    method: 'POST',
    credentials: 'include',
  })
  if (res.status === 429) {
    // The rate limiter sends a code; the endpoint refuses a used-up HD credit without one.
    const body = await res.json().catch(() => null)
    throw new Error(body?.error === 'TOO_MANY_REQUESTS' ? 'too_many_requests' : 'hd_credit_exhausted')
  }
  if (!res.ok) throw new Error(`HD download failed: ${res.status}`)
  return res.blob()
}

/** A rejected call throws an Error that carries the server's code, e.g. SUBSCRIPTION_EXISTS. */
async function postUser<T>(path: string, body?: object): Promise<T> {
  const res = await fetch(`${BASE}/user/${path}`, {
    method: 'POST',
    credentials: 'include',
    headers: body ? { 'Content-Type': 'application/json' } : undefined,
    body: body ? JSON.stringify(body) : undefined,
  })
  const data = await res.json()
  if (!res.ok) throw new Error(data.error || 'Request failed')
  return data as T
}

export async function createCheckout(plan: 'STARTER' | 'PRO'): Promise<string> {
  return (await postUser<{ url: string }>('checkout', { plan })).url
}

/** Changes the running subscription. A paymentUrl means the payment still has to be completed there. */
export function upgradeSubscription(plan: 'PRO'): Promise<{ plan?: string; paymentUrl?: string }> {
  return postUser('upgrade', { plan })
}

export async function cancelSubscription(): Promise<void> {
  await postUser('cancel-subscription')
}

export async function resumeSubscription(): Promise<void> {
  await postUser('resume-subscription')
}

// ── Admin ─────────────────────────────────────────────────────────────────────

export interface AdminUser {
  id: string
  email: string
  firstName: string | null
  lastName: string | null
  registeredAt: string      // ISO timestamp
  lastLoginAt: string | null
  plan: 'FREE' | 'STARTER' | 'PRO'
  emailVerified: boolean
  admin: boolean
  monthlyUsageTotal: number
  monthlyUsageApi: number
  monthlyUsageUi: number
  monthlyLimit: number
  monthlyRemaining: number
  stripeCustomerId: string | null
  stripeSubscriptionId: string | null
  apiKeyToken: string | null
  apiKeyPlan: string | null
  apiKeyMonthlyUsage: number | null
  apiKeyMonthlyLimit: number | null
  apiKeyRemaining: number | null
  apiKeyResetMonth: string | null
  locked: boolean
  lockReason: string | null
  deletedAt: string | null
}

export async function fetchAdminUsers(): Promise<AdminUser[]> {
  const res = await fetch(`${BASE}/admin/users`, { credentials: 'include' })
  if (!res.ok) throw new Error(`Admin fetch failed: ${res.status}`)
  return res.json()
}

export async function fetchAdminUser(id: string): Promise<AdminUser> {
  const res = await fetch(`${BASE}/admin/users/${id}`, { credentials: 'include' })
  if (!res.ok) throw new Error(`Admin fetch failed: ${res.status}`)
  return res.json()
}

export async function adminChangePlan(id: string, plan: 'FREE' | 'STARTER' | 'PRO'): Promise<AdminUser> {
  const res = await fetch(`${BASE}/admin/users/${id}/plan`, {
    method: 'PATCH',
    credentials: 'include',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ plan }),
  })
  if (!res.ok) throw new Error(`Plan change failed: ${res.status}`)
  return res.json()
}

export async function adminSetLocked(id: string, locked: boolean, reason?: string): Promise<AdminUser> {
  const res = await fetch(`${BASE}/admin/users/${id}/lock`, {
    method: 'PATCH',
    credentials: 'include',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ locked, reason: reason ?? null }),
  })
  if (!res.ok) throw new Error(`Lock change failed: ${res.status}`)
  return res.json()
}

export async function adminDeleteUser(id: string): Promise<void> {
  const res = await fetch(`${BASE}/admin/users/${id}`, {
    method: 'DELETE',
    credentials: 'include',
  })
  if (!res.ok) throw new Error(`Delete failed: ${res.status}`)
}
