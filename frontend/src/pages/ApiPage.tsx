// Documentation sections are in English (industry standard for API docs).
import { useState, useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import { useAuth } from '../hooks/useAuth'
import { AuthModal } from '../components/AuthModal'
import type { AuthUser } from '../hooks/useAuth'

const API_BASE = '/api'

interface KeyInfo {
  key: string
  email: string
  plan: string
  usage: number
  limit: number
  remaining: number
  resetMonth: string
  maxFilesPerJob: number
}

// ── Swagger-style endpoint component ──────────────────────────────────────────

interface TryResult {
  status: number
  curl: string
  imageUrl?: string
  errorBody?: string
}

function SwaggerEndpoint({ t }: { t: (k: string) => string }) {
  const [open, setOpen] = useState(true)       // "Background Removal" accordion
  const [detailsOpen, setDetailsOpen] = useState(true) // POST endpoint details
  const [tryOpen, setTryOpen] = useState(false)
  const [apiKeyInput, setApiKeyInput] = useState('')
  const [inputMode, setInputMode] = useState<'file' | 'url'>('file')
  const [fileInput, setFileInput] = useState<File | null>(null)
  const [urlInput, setUrlInput] = useState('')
  const [format, setFormat] = useState<'png' | 'jpeg' | 'webp'>('png')
  const [loading, setLoading] = useState(false)
  const [result, setResult] = useState<TryResult | null>(null)

  const responses = [
    { code: '200', color: 'bg-green-100 text-green-800 dark:bg-green-900/40 dark:text-green-300', desc: t('api.resp200') },
    { code: '400', color: 'bg-yellow-100 text-yellow-800 dark:bg-yellow-900/40 dark:text-yellow-300', desc: t('api.resp400') },
    { code: '401', color: 'bg-red-100 text-red-800 dark:bg-red-900/40 dark:text-red-300', desc: t('api.resp401') },
    { code: '403', color: 'bg-red-100 text-red-800 dark:bg-red-900/40 dark:text-red-300', desc: t('api.resp403') },
    { code: '429', color: 'bg-orange-100 text-orange-800 dark:bg-orange-900/40 dark:text-orange-300', desc: t('api.resp429') },
    { code: '500', color: 'bg-red-100 text-red-800 dark:bg-red-900/40 dark:text-red-300', desc: t('api.resp500') },
  ]

  const ext = format === 'jpeg' ? 'jpg' : format

  const execute = async () => {
    setLoading(true)
    setResult(null)
    const form = new FormData()
    let curlInput = ''
    if (inputMode === 'file' && fileInput) {
      form.append('file', fileInput)
      curlInput = `-F "file=@${fileInput.name}"`
    } else if (inputMode === 'url' && urlInput.trim()) {
      form.append('image_url', urlInput.trim())
      curlInput = `-F "image_url=${urlInput.trim()}"`
    }
    form.append('output_format', format)
    const formatFlag = format !== 'png' ? ` \\\n  -F "output_format=${format}"` : ''
    const curl = `curl -X POST https://remove-bg.to/api/v2/remove-background \\\n  -H "Authorization: Bearer ${apiKeyInput || 'YOUR_KEY'}" \\\n  ${curlInput}${formatFlag} \\\n  --output result.${ext}`
    try {
      const res = await fetch('/api/v2/remove-background', {
        method: 'POST',
        headers: { Authorization: `Bearer ${apiKeyInput}` },
        body: form,
      })
      if (res.ok) {
        const blob = await res.blob()
        setResult({ status: res.status, curl, imageUrl: URL.createObjectURL(blob) })
      } else {
        const text = await res.text()
        setResult({ status: res.status, curl, errorBody: text })
      }
    } catch {
      setResult({ status: 0, curl, errorBody: 'Network error' })
    } finally {
      setLoading(false)
    }
  }

  const statusColor = (s: number) =>
    s === 200 ? 'bg-green-100 text-green-800 dark:bg-green-900/40 dark:text-green-300'
    : s >= 400 ? 'bg-red-100 text-red-800 dark:bg-red-900/40 dark:text-red-300'
    : 'bg-gray-100 text-gray-700 dark:bg-gray-700 dark:text-gray-300'

  return (
    <div className="rounded-lg border border-gray-300 dark:border-gray-600 overflow-hidden text-sm">
      {/* ── Level 1: "Background Removal" accordion header ── */}
      <button
        className="w-full flex items-center justify-between px-4 py-2.5 bg-gray-50 dark:bg-gray-900/30 hover:bg-gray-100 dark:hover:bg-gray-800/50 transition-colors text-left border-b border-gray-300 dark:border-gray-600"
        onClick={() => setOpen(v => !v)}
      >
        <span className="font-bold text-gray-800 dark:text-gray-100">Background Removal</span>
        <svg className={`h-4 w-4 text-gray-500 dark:text-gray-400 transition-transform ${open ? 'rotate-180' : ''}`} fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
          <path strokeLinecap="round" strokeLinejoin="round" d="M19 9l-7 7-7-7" />
        </svg>
      </button>

      {open && (
        <>
          {/* ── Level 2: POST endpoint row ── */}
          <button
            className="w-full flex items-center gap-3 px-4 py-3 bg-green-50 dark:bg-green-900/10 border-b border-green-200 dark:border-green-800 hover:bg-green-100 dark:hover:bg-green-900/20 transition-colors text-left"
            onClick={() => setDetailsOpen(v => !v)}
          >
            <span className="shrink-0 rounded bg-green-700 px-2.5 py-0.5 text-xs font-bold text-white tracking-wide">POST</span>
            <span className="font-mono text-sm text-gray-800 dark:text-gray-200 flex-1">/api/v2/remove-background</span>
            <span className="text-xs text-gray-600 dark:text-gray-400 hidden sm:block">Remove the background of an image</span>
            <svg className={`h-4 w-4 text-gray-500 dark:text-gray-400 transition-transform ${detailsOpen ? 'rotate-180' : ''}`} fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
              <path strokeLinecap="round" strokeLinejoin="round" d="M19 9l-7 7-7-7" />
            </svg>
          </button>

          {detailsOpen && (
            <div className="bg-green-50/30 dark:bg-green-900/5 border-b border-green-200 dark:border-green-800">
          {/* Description + Try it out button */}
          <div className="px-5 pt-4 pb-3 flex items-start justify-between gap-4">
            <div className="text-gray-600 dark:text-gray-400">
              <p>{t('api.endpointDesc')}</p>
              <p className="mt-1 text-xs">{t('api.authSectionDesc')} <code className="font-mono bg-gray-100 dark:bg-gray-800 px-1 rounded">Authorization</code></p>
            </div>
            <button
              onClick={() => { setTryOpen(v => !v); setResult(null) }}
              className={`shrink-0 rounded border px-3 py-1 text-xs font-semibold transition-colors ${
                tryOpen
                  ? 'border-red-400 text-red-600 hover:bg-red-50 hover:text-red-700 dark:border-red-500 dark:text-red-400 dark:hover:bg-red-900/20'
                  : 'border-gray-400 text-gray-700 hover:bg-gray-100 dark:border-gray-500 dark:text-gray-300 dark:hover:bg-gray-800'
              }`}
            >
              {tryOpen ? t('api.tryCancel') : t('api.tryBtn')}
            </button>
          </div>

          {/* Try it out panel */}
          {tryOpen && (
            <div className="mx-5 mb-4 rounded border border-gray-200 dark:border-gray-700 bg-white dark:bg-gray-800 p-4 space-y-3">
              {/* API Key */}
              <div>
                <label className="block text-xs font-semibold text-gray-600 dark:text-gray-400 mb-1">Authorization <span className="text-red-600 dark:text-red-400">*</span></label>
                <input
                  type="text"
                  placeholder="Bearer rmbg_YOUR_KEY"
                  value={apiKeyInput}
                  onChange={e => setApiKeyInput(e.target.value)}
                  className="w-full rounded border border-gray-300 dark:border-gray-600 bg-white dark:bg-gray-900 px-3 py-1.5 text-xs font-mono placeholder-gray-500 focus:border-green-500 focus:outline-none dark:text-gray-200 dark:placeholder-gray-400"
                />
              </div>

              {/* Input mode toggle */}
              <div>
                <label className="block text-xs font-semibold text-gray-600 dark:text-gray-400 mb-1">Request body <span className="text-red-600 dark:text-red-400">*</span></label>
                <div className="flex gap-1 mb-2">
                  {(['file', 'url'] as const).map(m => (
                    <button key={m} onClick={() => setInputMode(m)}
                      className={`rounded px-3 py-1 text-xs font-semibold ${inputMode === m ? 'bg-green-700 text-white' : 'bg-gray-100 text-gray-600 dark:bg-gray-700 dark:text-gray-300'}`}>
                      {m === 'file' ? t('api.fileUploadTab') : t('api.imageUrlTab')}
                    </button>
                  ))}
                </div>
                {inputMode === 'file' ? (
                  <input type="file" accept="image/png,image/jpeg,image/webp"
                    onChange={e => setFileInput(e.target.files?.[0] ?? null)}
                    className="text-xs text-gray-600 dark:text-gray-400 file:mr-3 file:rounded file:border-0 file:bg-green-700 file:px-3 file:py-1 file:text-xs file:font-semibold file:text-white hover:file:bg-green-800" />
                ) : (
                  <input type="url" placeholder="https://example.com/photo.jpg"
                    value={urlInput} onChange={e => setUrlInput(e.target.value)}
                    className="w-full rounded border border-gray-300 dark:border-gray-600 bg-white dark:bg-gray-900 px-3 py-1.5 text-xs font-mono placeholder-gray-500 focus:border-green-500 focus:outline-none dark:text-gray-200 dark:placeholder-gray-400" />
                )}
              </div>

              {/* Output format */}
              <div>
                <label className="block text-xs font-semibold text-gray-600 dark:text-gray-400 mb-1">{t('api.tryOutputFormat')}</label>
                <div className="flex gap-1">
                  {(['png', 'jpeg', 'webp'] as const).map(f => (
                    <button key={f} onClick={() => setFormat(f)}
                      className={`rounded px-3 py-1 text-xs font-semibold uppercase ${format === f ? 'bg-green-700 text-white' : 'bg-gray-100 text-gray-600 dark:bg-gray-700 dark:text-gray-300'}`}>
                      {f === 'jpeg' ? 'JPG' : f.toUpperCase()}
                    </button>
                  ))}
                </div>
              </div>

              {/* Execute */}
              <button
                onClick={execute}
                disabled={loading || !apiKeyInput.trim() || (inputMode === 'file' ? !fileInput : !urlInput.trim())}
                className="rounded bg-green-700 px-4 py-1.5 text-xs font-bold text-white hover:bg-green-800 disabled:opacity-40 transition-colors"
              >
                {loading ? t('api.tryExecuting') : t('api.tryExecute')}
              </button>

              {/* Result */}
              {result && (
                <div className="space-y-3 pt-1 border-t border-gray-100 dark:border-gray-700">
                  {/* Curl */}
                  <div>
                    <p className="text-xs font-semibold text-gray-500 dark:text-gray-400 mb-1">curl</p>
                    <pre className="rounded bg-gray-900 text-green-300 text-xs p-3 overflow-x-auto whitespace-pre-wrap">{result.curl}</pre>
                  </div>
                  {/* Response */}
                  <div>
                    <p className="text-xs font-semibold text-gray-500 dark:text-gray-400 mb-1">{t('api.responseTitle')}</p>
                    <div className="flex items-center gap-2 mb-2">
                      <span className={`rounded px-2 py-0.5 text-xs font-bold font-mono ${statusColor(result.status)}`}>{result.status || 'ERR'}</span>
                    </div>
                    {result.imageUrl && (
                      <div className="space-y-2">
                        <img src={result.imageUrl} alt="result" className="max-h-48 rounded border border-gray-200 dark:border-gray-700 object-contain bg-[url('data:image/svg+xml;base64,PHN2ZyB4bWxucz0iaHR0cDovL3d3dy53My5vcmcvMjAwMC9zdmciIHdpZHRoPSIxNiIgaGVpZ2h0PSIxNiI+PHJlY3Qgd2lkdGg9IjgiIGhlaWdodD0iOCIgZmlsbD0iI2NjYyIvPjxyZWN0IHg9IjgiIHk9IjgiIHdpZHRoPSI4IiBoZWlnaHQ9IjgiIGZpbGw9IiNjY2MiLz48cmVjdCB5PSI4IiB3aWR0aD0iOCIgaGVpZ2h0PSI4IiBmaWxsPSIjZmZmIi8+PHJlY3QgeD0iOCIgd2lkdGg9IjgiIGhlaWdodD0iOCIgZmlsbD0iI2ZmZiIvPjwvc3ZnPg==')]" />
                        <a href={result.imageUrl} download={`result.${ext}`}
                          className="inline-flex items-center gap-1.5 rounded border border-green-500 px-3 py-1 text-xs font-semibold text-green-700 dark:text-green-400 hover:bg-green-50 dark:hover:bg-green-900/20">
                          ↓ {t('api.tryDownload')} ({ext.toUpperCase()})
                        </a>
                      </div>
                    )}
                    {result.errorBody && (
                      <pre className="rounded bg-red-50 dark:bg-red-900/20 border border-red-200 dark:border-red-800 text-red-700 dark:text-red-300 text-xs p-3 overflow-x-auto whitespace-pre-wrap">{result.errorBody}</pre>
                    )}
                  </div>
                </div>
              )}
            </div>
          )}

          {/* Request body spec */}
          <div className="px-5 py-3">
            <div className="flex items-center gap-2 mb-3">
              <span className="font-semibold text-gray-700 dark:text-gray-300">Request body</span>
              <span className="text-xs text-red-600 dark:text-red-400">required</span>
              <span className="ml-auto rounded border border-gray-300 dark:border-gray-600 px-2 py-0.5 text-xs text-gray-600 dark:text-gray-400 font-mono">multipart/form-data</span>
            </div>
            <div className="rounded border border-gray-200 dark:border-gray-700 overflow-hidden">
              {[
                { name: 'file', type: 'binary', desc: t('api.paramFileDesc') },
                { name: 'image_url', type: 'string', desc: t('api.paramUrlDesc') },
                { name: 'output_format', type: 'string', desc: t('api.paramFormatDesc') },
              ].map((p, i) => (
                <div key={p.name} className={`grid grid-cols-[180px_1fr] gap-4 px-4 py-3 ${i > 0 ? 'border-t border-gray-200 dark:border-gray-700' : ''} bg-white dark:bg-gray-800`}>
                  <div>
                    <div className="font-mono text-sm font-semibold text-gray-800 dark:text-gray-200">{p.name}</div>
                    <div className="font-mono text-xs text-gray-500 dark:text-gray-400">string({p.type})</div>
                  </div>
                  <div className="text-xs text-gray-600 dark:text-gray-400 self-center">{p.desc}</div>
                </div>
              ))}
            </div>
            <p className="mt-2 text-xs text-gray-500 dark:text-gray-400">{t('api.paramEither')}</p>
          </div>

          {/* Responses */}
          <div className="px-5 pb-4">
            <p className="font-semibold text-gray-700 dark:text-gray-300 mb-3">{t('api.responseTitle')}</p>
            <div className="rounded border border-gray-200 dark:border-gray-700 overflow-hidden">
              {responses.map((r, i) => (
                <div key={r.code} className={`flex items-start gap-4 px-4 py-3 ${i > 0 ? 'border-t border-gray-200 dark:border-gray-700' : ''} bg-white dark:bg-gray-800`}>
                  <span className={`shrink-0 rounded px-2 py-0.5 text-xs font-bold font-mono ${r.color}`}>{r.code}</span>
                  <span className="text-xs text-gray-600 dark:text-gray-400 self-center">{r.desc}</span>
                </div>
              ))}
            </div>
          </div>
            </div>
          )}
        </>
      )}
    </div>
  )
}

// ── Code examples ─────────────────────────────────────────────────────────────

const EXAMPLES: Record<string, { file: string; url: string }> = {
  cURL: {
    file: `curl -X POST https://remove-bg.to/api/v2/remove-background \\
  -H "Authorization: Bearer rmbg_YOUR_KEY" \\
  -F "file=@image.jpg" \\
  --output result.png`,
    url: `curl -X POST https://remove-bg.to/api/v2/remove-background \\
  -H "Authorization: Bearer rmbg_YOUR_KEY" \\
  -F "image_url=https://example.com/photo.jpg" \\
  --output result.png`,
  },
  Python: {
    file: `import requests

with open("image.jpg", "rb") as f:
    response = requests.post(
        "https://remove-bg.to/api/v2/remove-background",
        headers={"Authorization": "Bearer rmbg_YOUR_KEY"},
        files={"file": f},
    )

with open("result.png", "wb") as out:
    out.write(response.content)`,
    url: `import requests

response = requests.post(
    "https://remove-bg.to/api/v2/remove-background",
    headers={"Authorization": "Bearer rmbg_YOUR_KEY"},
    data={"image_url": "https://example.com/photo.jpg"},
)

with open("result.png", "wb") as out:
    out.write(response.content)`,
  },
  'Node.js': {
    file: `import FormData from "form-data";
import fetch from "node-fetch";
import fs from "fs";

const form = new FormData();
form.append("file", fs.createReadStream("image.jpg"));

const response = await fetch("https://remove-bg.to/api/v2/remove-background", {
  method: "POST",
  headers: {
    Authorization: "Bearer rmbg_YOUR_KEY",
    ...form.getHeaders(),
  },
  body: form,
});

fs.writeFileSync("result.png", Buffer.from(await response.arrayBuffer()));`,
    url: `import FormData from "form-data";
import fetch from "node-fetch";
import fs from "fs";

const form = new FormData();
form.append("image_url", "https://example.com/photo.jpg");

const response = await fetch("https://remove-bg.to/api/v2/remove-background", {
  method: "POST",
  headers: {
    Authorization: "Bearer rmbg_YOUR_KEY",
    ...form.getHeaders(),
  },
  body: form,
});

fs.writeFileSync("result.png", Buffer.from(await response.arrayBuffer()));`,
  },
  PHP: {
    file: `<?php
$ch = curl_init();
curl_setopt_array($ch, [
    CURLOPT_URL => 'https://remove-bg.to/api/v2/remove-background',
    CURLOPT_POST => true,
    CURLOPT_RETURNTRANSFER => true,
    CURLOPT_HTTPHEADER => ['Authorization: Bearer rmbg_YOUR_KEY'],
    CURLOPT_POSTFIELDS => ['file' => new CURLFile('image.jpg')],
]);
file_put_contents('result.png', curl_exec($ch));
curl_close($ch);`,
    url: `<?php
$ch = curl_init();
curl_setopt_array($ch, [
    CURLOPT_URL => 'https://remove-bg.to/api/v2/remove-background',
    CURLOPT_POST => true,
    CURLOPT_RETURNTRANSFER => true,
    CURLOPT_HTTPHEADER => ['Authorization: Bearer rmbg_YOUR_KEY'],
    CURLOPT_POSTFIELDS => ['image_url' => 'https://example.com/photo.jpg'],
]);
file_put_contents('result.png', curl_exec($ch));
curl_close($ch);`,
  },
  Ruby: {
    file: `require 'net/http'

uri = URI('https://remove-bg.to/api/v2/remove-background')
request = Net::HTTP::Post.new(uri)
request['Authorization'] = 'Bearer rmbg_YOUR_KEY'

form_data = [['file', File.open('image.jpg')]]
request.set_form(form_data, 'multipart/form-data')

response = Net::HTTP.start(uri.hostname, uri.port, use_ssl: true) { |http| http.request(request) }
File.write('result.png', response.body, mode: 'wb')`,
    url: `require 'net/http'

uri = URI('https://remove-bg.to/api/v2/remove-background')
request = Net::HTTP::Post.new(uri)
request['Authorization'] = 'Bearer rmbg_YOUR_KEY'

form_data = [['image_url', 'https://example.com/photo.jpg']]
request.set_form(form_data, 'multipart/form-data')

response = Net::HTTP.start(uri.hostname, uri.port, use_ssl: true) { |http| http.request(request) }
File.write('result.png', response.body, mode: 'wb')`,
  },
  Java: {
    file: `import java.net.http.*;
import java.net.URI;
import java.nio.file.*;
import java.util.List;

var boundary = "---boundary";
var body = "--" + boundary + "\\r\\n"
    + "Content-Disposition: form-data; name=\\"file\\"; filename=\\"image.jpg\\"\\r\\n"
    + "Content-Type: image/jpeg\\r\\n\\r\\n";

var request = HttpRequest.newBuilder()
    .uri(URI.create("https://remove-bg.to/api/v2/remove-background"))
    .header("Authorization", "Bearer rmbg_YOUR_KEY")
    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
    .POST(HttpRequest.BodyPublishers.ofByteArrays(List.of(
        body.getBytes(), Files.readAllBytes(Path.of("image.jpg")),
        ("\\r\\n--" + boundary + "--\\r\\n").getBytes()
    )))
    .build();

var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofFile(Path.of("result.png")));`,
    url: `import java.net.http.*;
import java.net.URI;
import java.nio.file.*;
import java.util.List;

var boundary = "---boundary";
var body = "--" + boundary + "\\r\\n"
    + "Content-Disposition: form-data; name=\\"image_url\\"\\r\\n\\r\\n"
    + "https://example.com/photo.jpg\\r\\n"
    + "--" + boundary + "--\\r\\n";

var request = HttpRequest.newBuilder()
    .uri(URI.create("https://remove-bg.to/api/v2/remove-background"))
    .header("Authorization", "Bearer rmbg_YOUR_KEY")
    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
    .POST(HttpRequest.BodyPublishers.ofString(body))
    .build();

var response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofFile(Path.of("result.png")));`,
  },
  Swift: {
    file: `import Foundation

var request = URLRequest(url: URL(string: "https://remove-bg.to/api/v2/remove-background")!)
request.httpMethod = "POST"
request.setValue("Bearer rmbg_YOUR_KEY", forHTTPHeaderField: "Authorization")

let boundary = UUID().uuidString
request.setValue("multipart/form-data; boundary=\\(boundary)", forHTTPHeaderField: "Content-Type")

let imageData = try! Data(contentsOf: URL(fileURLWithPath: "image.jpg"))
var body = Data()
body.append("--\\(boundary)\\r\\nContent-Disposition: form-data; name=\\"file\\"; filename=\\"image.jpg\\"\\r\\nContent-Type: image/jpeg\\r\\n\\r\\n".data(using: .utf8)!)
body.append(imageData)
body.append("\\r\\n--\\(boundary)--\\r\\n".data(using: .utf8)!)
request.httpBody = body

URLSession.shared.dataTask(with: request) { data, _, _ in
    try? data?.write(to: URL(fileURLWithPath: "result.png"))
}.resume()`,
    url: `import Foundation

var request = URLRequest(url: URL(string: "https://remove-bg.to/api/v2/remove-background")!)
request.httpMethod = "POST"
request.setValue("Bearer rmbg_YOUR_KEY", forHTTPHeaderField: "Authorization")

let boundary = UUID().uuidString
request.setValue("multipart/form-data; boundary=\\(boundary)", forHTTPHeaderField: "Content-Type")

var body = Data()
body.append("--\\(boundary)\\r\\nContent-Disposition: form-data; name=\\"image_url\\"\\r\\n\\r\\nhttps://example.com/photo.jpg\\r\\n--\\(boundary)--\\r\\n".data(using: .utf8)!)
request.httpBody = body

URLSession.shared.dataTask(with: request) { data, _, _ in
    try? data?.write(to: URL(fileURLWithPath: "result.png"))
}.resume()`,
  },
}

const LANGS = Object.keys(EXAMPLES)
const OUTPUT_FORMATS = [
  { format: 'PNG', transparency: 'api.formatYes', fileSize: 'api.formatSizeLarge', bestFor: 'api.formatPngBest' },
  { format: 'WebP', transparency: 'api.formatYes', fileSize: 'api.formatSizeSmall', bestFor: 'api.formatWebpBest' },
  { format: 'JPG', transparency: 'api.formatNo', fileSize: 'api.formatSizeSmallest', bestFor: 'api.formatJpgBest' },
  { format: 'ZIP', transparency: 'api.formatNo', fileSize: 'api.formatSizeVaries', bestFor: 'api.formatZipBest' },
]

// ── Component ──────────────────────────────────────────────────────────────────

export function ApiPage() {
  const { t } = useTranslation()
  const { user, login } = useAuth()

  const [keyInfo, setKeyInfo] = useState<KeyInfo | null>(null)
  const [keyLoading, setKeyLoading] = useState(false)
  const [keyVisible, setKeyVisible] = useState(false)
  const [showAuthModal, setShowAuthModal] = useState(false)
  const [authTab, setAuthTab] = useState<'login' | 'register'>('login')
  const [copiedBlock, setCopiedBlock] = useState<string | null>(null)

  // Code examples tab state
  const [activeLang, setActiveLang] = useState('cURL')
  const [activeSubTab, setActiveSubTab] = useState<'file' | 'url'>('file')

  // Auto-fetch API key when user is logged in
  useEffect(() => {
    if (!user) { setKeyInfo(null); return }
    setKeyLoading(true)
    fetch(`${API_BASE}/v1/keys/me`, { credentials: 'include' })
      .then(r => r.ok ? r.json() : Promise.reject())
      .then(data => setKeyInfo(data as KeyInfo))
      .catch(() => setKeyInfo(null))
      .finally(() => setKeyLoading(false))
  }, [user])

  const handleAuthSuccess = (userData: AuthUser) => {
    login(userData)
    setShowAuthModal(false)
  }

  const copyToClipboard = (text: string, id: string) => {
    navigator.clipboard.writeText(text).then(() => {
      setCopiedBlock(id)
      setTimeout(() => setCopiedBlock(null), 2000)
    })
  }

  const planColor = (plan: string) => {
    if (plan === 'PRO') return 'bg-purple-100 text-purple-800 dark:bg-purple-900/40 dark:text-purple-300'
    if (plan === 'STARTER') return 'bg-blue-100 text-blue-800 dark:bg-blue-900/40 dark:text-blue-300'
    return 'bg-gray-100 text-gray-700 dark:bg-gray-800 dark:text-gray-300'
  }

  return (
    <div className="mx-auto max-w-5xl px-4 sm:px-6 pt-10">

      {showAuthModal && (
        <AuthModal
          initialTab={authTab}
          onSuccess={handleAuthSuccess}
          onClose={() => setShowAuthModal(false)}
        />
      )}

      {/* ── 1. Hero ── */}
      <div className="mb-14 text-center">
        <h1 className="text-3xl font-extrabold tracking-tight text-gray-900 dark:text-white sm:text-4xl">
          {t('api.heroTitle')}
        </h1>
        <p className="mt-3 text-base text-gray-500 dark:text-gray-400 sm:text-lg">
          {t('api.heroSubtitle')}
        </p>
        {!user && (
          <div className="mt-6 flex items-center justify-center gap-3">
            <button
              onClick={() => { setAuthTab('register'); setShowAuthModal(true) }}
              className="inline-flex items-center gap-1.5 rounded-lg bg-indigo-600 px-4 py-2 text-sm font-semibold text-white hover:bg-indigo-700 transition-colors"
            >
              {t('api.btnRegisterFree')}
            </button>
            <button
              onClick={() => { setAuthTab('login'); setShowAuthModal(true) }}
              className="inline-flex items-center gap-1.5 rounded-lg border border-gray-300 dark:border-gray-600 px-4 py-2 text-sm font-semibold text-gray-700 dark:text-gray-300 hover:bg-gray-50 dark:hover:bg-gray-800 transition-colors"
            >
              {t('api.btnSignIn')}
            </button>
          </div>
        )}
      </div>

      {/* ── 2. API Key Dashboard ── */}
      <section id="api-key-section" className="mb-14">
        {!user ? (
          /* Not logged in — CTA */
          <div className="rounded-2xl border-2 border-dashed border-indigo-300 dark:border-indigo-700 bg-indigo-50/50 dark:bg-indigo-900/10 p-8 text-center">
            <div className="mx-auto mb-4 flex h-14 w-14 items-center justify-center rounded-full bg-indigo-100 dark:bg-indigo-900/40">
              <svg className="h-7 w-7 text-indigo-600 dark:text-indigo-400" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={1.5}>
                <path strokeLinecap="round" strokeLinejoin="round" d="M15.75 5.25a3 3 0 013 3m3 0a6 6 0 01-7.029 5.912c-.563-.097-1.159.026-1.563.43L10.5 17.25H8.25v2.25H6v2.25H2.25v-2.818c0-.597.237-1.17.659-1.591l6.499-6.499c.404-.404.527-1 .43-1.563A6 6 0 1121.75 8.25z" />
              </svg>
            </div>
            <h2 className="text-xl font-bold text-gray-900 dark:text-white mb-2">{t('api.requiresAccount')}</h2>
            <p className="text-sm text-gray-600 dark:text-gray-400 mb-6 max-w-md mx-auto">{t('api.requiresAccountDesc')}</p>
            <div className="flex items-center justify-center gap-3">
              <button
                onClick={() => { setAuthTab('register'); setShowAuthModal(true) }}
                className="rounded-xl bg-indigo-600 px-6 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700 transition-colors"
              >
                {t('api.btnRegisterFree')}
              </button>
              <button
                onClick={() => { setAuthTab('login'); setShowAuthModal(true) }}
                className="rounded-xl border border-gray-300 dark:border-gray-600 px-6 py-2.5 text-sm font-semibold text-gray-700 dark:text-gray-300 hover:bg-gray-50 dark:hover:bg-gray-800 transition-colors"
              >
                {t('api.btnSignIn')}
              </button>
            </div>
            {/* Plan overview */}
            <div className="mt-8 grid grid-cols-1 sm:grid-cols-3 gap-4 text-left">
              {(['free', 'starter', 'pro'] as const).map(p => (
                <div key={p} className="rounded-xl border border-gray-200 dark:border-gray-700 bg-white dark:bg-gray-800 p-4">
                  <span className={`inline-block rounded px-2 py-0.5 text-xs font-bold mb-2 ${p === 'pro' ? 'bg-purple-100 text-purple-800 dark:bg-purple-900/40 dark:text-purple-300' : p === 'starter' ? 'bg-blue-100 text-blue-800 dark:bg-blue-900/40 dark:text-blue-300' : 'bg-gray-100 text-gray-700 dark:bg-gray-700 dark:text-gray-300'}`}>{p.toUpperCase()}</span>
                  <p className="text-xs text-gray-600 dark:text-gray-400">{(t(`api.planLimits.${p}`) as string)}</p>
                </div>
              ))}
            </div>
          </div>
        ) : keyLoading ? (
          /* Loading */
          <div className="rounded-2xl border border-gray-200 dark:border-gray-700 bg-white dark:bg-gray-800 p-6 text-center text-sm text-gray-500 dark:text-gray-400">
            {t('api.keyLoading')}
          </div>
        ) : keyInfo ? (
          /* Logged in — API key dashboard */
          <div className="rounded-2xl border border-gray-200 dark:border-gray-700 bg-white dark:bg-gray-800 p-6 space-y-5">
            {/* Header */}
            <div className="flex items-center justify-between flex-wrap gap-3">
              <h2 className="text-xl font-bold text-gray-900 dark:text-white">{t('api.myApiKey')}</h2>
              <span className={`rounded-full px-3 py-1 text-xs font-bold tracking-wide ${planColor(keyInfo.plan)}`}>{keyInfo.plan}</span>
            </div>

            {/* Plan limits info */}
            <p className="text-xs text-gray-500 dark:text-gray-400">
              {(t(`api.planLimits.${keyInfo.plan.toLowerCase()}`) as string)}
            </p>

            {/* API Key display */}
            <div>
              <label className="block text-xs font-semibold text-gray-500 dark:text-gray-400 mb-1.5">API Key</label>
              <div className="flex items-center gap-2">
                <code className="flex-1 rounded-lg border border-gray-200 dark:border-gray-700 bg-gray-50 dark:bg-gray-900 px-3 py-2 text-sm font-mono text-gray-800 dark:text-gray-200 break-all">
                  {keyVisible ? keyInfo.key : '•'.repeat(20) + keyInfo.key.slice(-6)}
                </code>
                <button
                  onClick={() => setKeyVisible(v => !v)}
                  className="shrink-0 rounded-lg border border-gray-200 dark:border-gray-600 bg-white dark:bg-gray-700 px-3 py-2 text-xs font-medium hover:bg-gray-50 dark:hover:bg-gray-600 dark:text-gray-300 transition-colors"
                >
                  {keyVisible ? t('api.hideKey') : t('api.showKey')}
                </button>
                <button
                  onClick={() => copyToClipboard(keyInfo.key, 'mykey')}
                  className="shrink-0 rounded-lg border border-gray-200 dark:border-gray-600 bg-white dark:bg-gray-700 px-3 py-2 text-xs font-medium hover:bg-gray-50 dark:hover:bg-gray-600 dark:text-gray-300 transition-colors"
                >
                  {copiedBlock === 'mykey' ? t('api.copied') : t('api.copyKey')}
                </button>
              </div>
            </div>

            {/* Usage */}
            <div>
              <div className="flex items-center justify-between mb-2">
                <span className="text-sm font-semibold text-gray-700 dark:text-gray-300">{t('api.monthlyUsageTitle')}</span>
                <span className="text-sm font-mono text-gray-600 dark:text-gray-400">
                  {keyInfo.usage} / {keyInfo.limit} {t('api.requestsPerMonth')}
                </span>
              </div>
              <div className="h-2.5 w-full rounded-full bg-gray-200 dark:bg-gray-700">
                <div
                  className={`h-2.5 rounded-full transition-all ${keyInfo.usage / keyInfo.limit > 0.9 ? 'bg-red-500' : keyInfo.usage / keyInfo.limit > 0.7 ? 'bg-amber-500' : 'bg-indigo-600'}`}
                  style={{ width: `${Math.min(100, (keyInfo.usage / keyInfo.limit) * 100)}%` }}
                />
              </div>
              <div className="flex items-center justify-between mt-1.5">
                <span className="text-xs text-gray-500 dark:text-gray-400">
                  <span className="font-semibold text-gray-800 dark:text-white">{keyInfo.remaining}</span> {t('api.remainingLabel')} · {t('api.resetLabel')}: {keyInfo.resetMonth}
                </span>
                {keyInfo.plan !== 'PRO' && (
                  <a href="#" onClick={e => { e.preventDefault(); window.location.href = '/de/pricing' }}
                    className="text-xs text-indigo-600 dark:text-indigo-400 hover:underline">
                    {t('api.upgradeForMore')}
                  </a>
                )}
              </div>
            </div>

            {/* Stats grid */}
            <div className="grid grid-cols-2 sm:grid-cols-4 gap-3 pt-1 border-t border-gray-100 dark:border-gray-700">
              <StatCard label={t('api.planLabel')} value={keyInfo.plan} />
              <StatCard label={t('api.usageLabel')} value={String(keyInfo.usage)} />
              <StatCard label={t('api.remainingLabel')} value={String(keyInfo.remaining)} />
              <StatCard label={t('api.imagesPerRequest')} value={`max. ${keyInfo.maxFilesPerJob}`} />
            </div>
          </div>
        ) : null}
      </section>

      {/* ── 3. Output formats ── */}
      <section className="mb-14">
        <SectionHeader>{t('api.formatsSectionTitle')}</SectionHeader>
        <p className="mb-4 text-sm text-gray-600 dark:text-gray-400">{t('api.formatsNote')}</p>
        <div className="overflow-hidden rounded-2xl border border-gray-200 dark:border-gray-700">
          <div className="grid grid-cols-4 gap-2 border-b border-gray-200 bg-gray-50 px-4 py-2.5 text-xs font-semibold text-gray-600 dark:bg-gray-900/40 dark:border-gray-700 dark:text-gray-300">
            <span>{t('api.formatFormat')}</span>
            <span>{t('api.formatTransparency')}</span>
            <span>{t('api.formatFileSize')}</span>
            <span>{t('api.formatBestFor')}</span>
          </div>
          {OUTPUT_FORMATS.map((f, idx) => (
            <div key={f.format} className={`grid grid-cols-4 gap-2 px-4 py-3 text-sm ${idx > 0 ? 'border-t border-gray-200 dark:border-gray-700' : ''} bg-white dark:bg-gray-800`}>
              <span className="font-mono font-semibold text-gray-900 dark:text-gray-100">{f.format}</span>
              <span className="text-gray-600 dark:text-gray-300">{t(f.transparency)}</span>
              <span className="text-gray-600 dark:text-gray-300">{t(f.fileSize)}</span>
              <span className="text-gray-600 dark:text-gray-300">{t(f.bestFor)}</span>
            </div>
          ))}
        </div>
      </section>


      {/* ── 4. Code examples ── */}
      <section className="mb-14">
        <SectionHeader>{t('api.codeExamplesSectionTitle')}</SectionHeader>

        {/* Language tabs */}
        <div className="mb-4 flex flex-wrap gap-1.5">
          {LANGS.map((lang) => (
            <button
              key={lang}
              onClick={() => setActiveLang(lang)}
              className={`rounded-lg px-3 py-1.5 text-xs font-semibold transition-colors ${
                activeLang === lang
                  ? 'bg-indigo-600 text-white'
                  : 'bg-gray-100 text-gray-600 hover:bg-gray-200 dark:bg-gray-800 dark:text-gray-400 dark:hover:bg-gray-700 dark:hover:text-gray-200'
              }`}
            >
              {lang}
            </button>
          ))}
        </div>

        {/* Sub-tabs: File Upload / Image URL */}
        <div className="mb-4 flex gap-1 rounded-xl border border-gray-200 dark:border-gray-700 bg-gray-50 dark:bg-gray-900/40 p-1 w-fit">
          {(['file', 'url'] as const).map((sub) => (
            <button
              key={sub}
              onClick={() => setActiveSubTab(sub)}
              className={`rounded-lg px-4 py-1.5 text-xs font-semibold transition-colors ${
                activeSubTab === sub
                  ? 'bg-white text-gray-900 shadow-sm dark:bg-gray-700 dark:text-white'
                  : 'text-gray-500 hover:text-gray-700 dark:text-gray-400 dark:hover:text-gray-200'
              }`}
            >
              {sub === 'file' ? t('api.fileUploadTab') : t('api.imageUrlTab')}
            </button>
          ))}
        </div>

        {activeSubTab === 'url' && (
          <p className="mb-3 text-xs text-gray-600 dark:text-gray-400 bg-blue-50 dark:bg-blue-900/20 border border-blue-200 dark:border-blue-800 rounded-lg px-4 py-2.5">
            {t('api.imageUrlNote')}
          </p>
        )}

        <CodeBlock
          id={`example-${activeLang}-${activeSubTab}`}
          label={`${activeLang} — ${activeSubTab === 'file' ? t('api.fileUploadTab') : t('api.imageUrlTab')}`}
          code={EXAMPLES[activeLang][activeSubTab]}
          copiedBlock={copiedBlock}
          onCopy={copyToClipboard}
        />
      </section>

      {/* ── 5. Rate limits & error codes ── */}
      <section className="mb-14">
        <SectionHeader>{t('api.rateLimitsSectionTitle')}</SectionHeader>
        <p className="mb-4 text-sm text-gray-600 dark:text-gray-400">
          {t('api.rateLimitsDesc')}
        </p>
        <div className="space-y-4">
          <CodeBlock
            id="err-429"
            label="429 — Rate limit exceeded"
            code={`{ "error": "RATE_LIMIT_EXCEEDED", "plan": "free", "remaining": 0, "resetAt": "2024-02-01T00:00:00Z" }`}
            copiedBlock={copiedBlock}
            onCopy={copyToClipboard}
          />
          <CodeBlock
            id="err-429-rate"
            label="429 — More than 60 requests per minute (Retry-After: 60)"
            code={`{ "error": "TOO_MANY_REQUESTS", "message": "At most 60 requests per minute." }`}
            copiedBlock={copiedBlock}
            onCopy={copyToClipboard}
          />
          <CodeBlock
            id="err-401"
            label="401 — Unauthorized"
            code={`{ "error": "UNAUTHORIZED", "message": "Invalid or missing API key" }`}
            copiedBlock={copiedBlock}
            onCopy={copyToClipboard}
          />
        </div>
      </section>

      {/* ── 6. API Reference (Swagger-style) ── */}
      <section>
        <SectionHeader>{t('api.endpointSectionTitle')}</SectionHeader>
        <SwaggerEndpoint t={t} />
      </section>

    </div>
  )
}

// ── Sub-components ─────────────────────────────────────────────────────────────

function SectionHeader({ children }: { children: React.ReactNode }) {
  return (
    <div className="mb-5">
      <h2 className="text-xl font-bold text-gray-900 dark:text-white">{children}</h2>
      <div className="mt-2 h-px bg-gray-200 dark:bg-gray-700" />
    </div>
  )
}

function StatCard({ label, value }: { label: string; value: string }) {
  return (
    <div className="rounded-xl bg-white p-3 dark:bg-gray-800 border border-gray-200 dark:border-gray-700">
      <p className="text-xs text-gray-500 dark:text-gray-400">{label}</p>
      <p className="mt-0.5 text-lg font-bold text-gray-900 dark:text-white">{value}</p>
    </div>
  )
}

function CodeBlock({
  id,
  label,
  code,
  copiedBlock,
  onCopy,
}: {
  id: string
  label: string
  code: string
  copiedBlock: string | null
  onCopy: (text: string, id: string) => void
}) {
  const { t } = useTranslation()
  return (
    <div className="overflow-hidden rounded-2xl border border-gray-200 dark:border-gray-700">
      <div className="flex items-center justify-between border-b border-gray-200 bg-gray-50 px-4 py-2.5 dark:bg-gray-900/40 dark:border-gray-700">
        <span className="text-xs font-semibold text-gray-600 dark:text-gray-400">{label}</span>
        <button
          onClick={() => onCopy(code, id)}
          className="rounded-md px-2.5 py-1 text-xs font-medium text-gray-500 hover:bg-gray-200 hover:text-gray-700 dark:text-gray-400 dark:hover:bg-gray-700 dark:hover:text-gray-200 transition-colors"
        >
          {copiedBlock === id ? t('api.copied') : t('api.copyKey')}
        </button>
      </div>
      <pre className="overflow-x-auto bg-gray-900 p-4 text-xs text-gray-100 leading-relaxed">
        <code>{code}</code>
      </pre>
    </div>
  )
}
