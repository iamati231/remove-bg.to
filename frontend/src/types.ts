export type FileStatus = 'queued' | 'uploading' | 'processing' | 'done' | 'error'

export interface JobFile {
  id: string
  originalName: string
  size: number
  status: FileStatus
  errorMessage?: string
}

export interface Job {
  id: string
  createdAt: string
  files: JobFile[]
}

export interface LocalFile {
  file: File
  preview: string
}
