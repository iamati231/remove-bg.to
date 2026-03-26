// Documentation sections are in English (industry standard for API docs).
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useAuth } from '../hooks/useAuth'

const API_BASE = '/api'

async function parseJsonSafe(res: Response): Promise<Record<string, unknown>> {
  const text = await res.text()
  if (!text) throw new Error('Server returned an empty response. Is the backend running?')
  try { return JSON.parse(text) } catch { throw new Error('Unexpected server response.') }
}

interface KeyInfo {
  key: string
  email: string
  plan: string
  usage: number
  limit: number
  remaining: number
  resetMonth: string
}

// ── Swagger-style endpoint component ──────────────────────────────────────────

interface TryResult {
  status: number
  curl: string
  imageUrl?: string
  errorBody?: string
}

function SwaggerEndpoint({ t }: { t: (k: string) => string }) {
  const [open, setOpen] = useState(true)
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
    : 'bg-gray-100 text-gray-700'

  return (
    <div className="rounded-lg border border-gray-300 dark:border-gray-600 overflow-hidden text-sm">
      {/* Section header */}
      <div className="border-b border-gray-300 dark:border-gray-600 bg-gray-50 dark:bg-gray-900/30 px-4 py-2.5 flex items-center justify-between">
        <span className="font-bold text-gray-800 dark:text-gray-100">Background Removal</span>
      </div>

      {/* Endpoint row */}
      <button
        className="w-full flex items-center gap-3 px-4 py-3 bg-green-50 dark:bg-green-900/10 border-b border-green-200 dark:border-green-800 hover:bg-green-100 dark:hover:bg-green-900/20 transition-colors text-left"
        onClick={() => setOpen(v => !v)}
      >
        <span className="shrink-0 rounded bg-green-600 px-2.5 py-0.5 text-xs font-bold text-white tracking-wide">POST</span>
        <span className="font-mono text-sm text-gray-800 dark:text-gray-200 flex-1">/api/v2/remove-background</span>
        <span className="text-xs text-gray-500 dark:text-gray-400 hidden sm:block">Remove the background of an image</span>
        <svg className={`h-4 w-4 text-gray-400 transition-transform ${open ? 'rotate-180' : ''}`} fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
          <path strokeLinecap="round" strokeLinejoin="round" d="M19 9l-7 7-7-7" />
        </svg>
      </button>

      {open && (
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
                  ? 'border-red-400 text-red-600 hover:bg-red-50 dark:border-red-500 dark:text-red-400'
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
                <label className="block text-xs font-semibold text-gray-600 dark:text-gray-400 mb-1">Authorization <span className="text-red-500">*</span></label>
                <input
                  type="text"
                  placeholder="Bearer rmbg_YOUR_KEY"
                  value={apiKeyInput}
                  onChange={e => setApiKeyInput(e.target.value)}
                  className="w-full rounded border border-gray-300 dark:border-gray-600 bg-white dark:bg-gray-900 px-3 py-1.5 text-xs font-mono focus:border-green-500 focus:outline-none dark:text-gray-200"
                />
              </div>

              {/* Input mode toggle */}
              <div>
                <label className="block text-xs font-semibold text-gray-600 dark:text-gray-400 mb-1">Request body <span className="text-red-500">*</span></label>
                <div className="flex gap-1 mb-2">
                  {(['file', 'url'] as const).map(m => (
                    <button key={m} onClick={() => setInputMode(m)}
                      className={`rounded px-3 py-1 text-xs font-semibold ${inputMode === m ? 'bg-green-600 text-white' : 'bg-gray-100 text-gray-600 dark:bg-gray-700 dark:text-gray-300'}`}>
                      {m === 'file' ? t('api.fileUploadTab') : t('api.imageUrlTab')}
                    </button>
                  ))}
                </div>
                {inputMode === 'file' ? (
                  <input type="file" accept="image/png,image/jpeg,image/webp"
                    onChange={e => setFileInput(e.target.files?.[0] ?? null)}
                    className="text-xs text-gray-600 dark:text-gray-400 file:mr-3 file:rounded file:border-0 file:bg-green-600 file:px-3 file:py-1 file:text-xs file:font-semibold file:text-white hover:file:bg-green-700" />
                ) : (
                  <input type="url" placeholder="https://example.com/photo.jpg"
                    value={urlInput} onChange={e => setUrlInput(e.target.value)}
                    className="w-full rounded border border-gray-300 dark:border-gray-600 bg-white dark:bg-gray-900 px-3 py-1.5 text-xs font-mono focus:border-green-500 focus:outline-none dark:text-gray-200" />
                )}
              </div>

              {/* Output format */}
              <div>
                <label className="block text-xs font-semibold text-gray-600 dark:text-gray-400 mb-1">{t('api.tryOutputFormat')}</label>
                <div className="flex gap-1">
                  {(['png', 'jpeg', 'webp'] as const).map(f => (
                    <button key={f} onClick={() => setFormat(f)}
                      className={`rounded px-3 py-1 text-xs font-semibold uppercase ${format === f ? 'bg-green-600 text-white' : 'bg-gray-100 text-gray-600 dark:bg-gray-700 dark:text-gray-300'}`}>
                      {f === 'jpeg' ? 'JPG' : f.toUpperCase()}
                    </button>
                  ))}
                </div>
              </div>

              {/* Execute */}
              <button
                onClick={execute}
                disabled={loading || !apiKeyInput.trim() || (inputMode === 'file' ? !fileInput : !urlInput.trim())}
                className="rounded bg-green-600 px-4 py-1.5 text-xs font-bold text-white hover:bg-green-700 disabled:opacity-40 transition-colors"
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
              <span className="text-xs text-red-500">required</span>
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
                    <div className="font-mono text-xs text-gray-500">string({p.type})</div>
                  </div>
                  <div className="text-xs text-gray-600 dark:text-gray-400 self-center">{p.desc}</div>
                </div>
              ))}
            </div>
            <p className="mt-2 text-xs text-gray-400 dark:text-gray-500">{t('api.paramEither')}</p>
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
  const { user } = useAuth()

  const [email, setEmail] = useState('')
  const [apiKey, setApiKey] = useState('')
  const [keyInfo, setKeyInfo] = useState<KeyInfo | null>(null)
  const [registering, setRegistering] = useState(false)
  const [registerError, setRegisterError] = useState('')
  const [lookupToken, setLookupToken] = useState('')
  const [lookupLoading, setLookupLoading] = useState(false)
  const [lookupError, setLookupError] = useState('')
  const [copiedBlock, setCopiedBlock] = useState<string | null>(null)

  // Code examples tab state
  const [activeLang, setActiveLang] = useState('cURL')
  const [activeSubTab, setActiveSubTab] = useState<'file' | 'url'>('file')

  const handleRegister = async () => {
    if (!email.includes('@')) return
    setRegistering(true)
    setRegisterError('')
    try {
      const res = await fetch(`${API_BASE}/v1/keys`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email }),
      })
      const data = await parseJsonSafe(res)
      if (!res.ok) throw new Error((data.error as string) || 'Error')
      setApiKey(data.key as string)
      setKeyInfo(data as unknown as KeyInfo)
    } catch (e: unknown) {
      setRegisterError(e instanceof Error ? e.message : 'Unknown error')
    } finally {
      setRegistering(false)
    }
  }

  const handleLookup = async () => {
    if (!lookupToken.trim()) return
    setLookupLoading(true)
    setLookupError('')
    setKeyInfo(null)
    try {
      const res = await fetch(`${API_BASE}/v1/keys/${lookupToken.trim()}`)
      if (res.status === 404) throw new Error('API key not found')
      const data = await parseJsonSafe(res)
      if (!res.ok) throw new Error((data.error as string) || 'Error')
      setKeyInfo(data as unknown as KeyInfo)
    } catch (e: unknown) {
      setLookupError(e instanceof Error ? e.message : 'Unknown error')
    } finally {
      setLookupLoading(false)
    }
  }

  const copyToClipboard = (text: string, id: string) => {
    navigator.clipboard.writeText(text).then(() => {
      setCopiedBlock(id)
      setTimeout(() => setCopiedBlock(null), 2000)
    })
  }

  const scrollToRegister = () => {
    document.getElementById('register-section')?.scrollIntoView({ behavior: 'smooth' })
  }

  return (
    <div className="mx-auto max-w-5xl px-4 sm:px-6 py-10">

      {/* ── 1. Hero ── */}
      <div className="mb-14 text-center">
        <h1 className="text-3xl font-extrabold tracking-tight text-gray-900 dark:text-white sm:text-4xl">
          {t('api.heroTitle')}
        </h1>
        <p className="mt-3 text-base text-gray-500 dark:text-gray-400 sm:text-lg">
          {t('api.heroSubtitle')}
        </p>
        <button
          onClick={scrollToRegister}
          className="mt-6 inline-flex items-center gap-1.5 rounded-lg bg-indigo-600 px-4 py-2 text-sm font-semibold text-white hover:bg-indigo-700 transition-colors"
        >
          {t('api.btnGetKey')}
        </button>
      </div>

      {/* API note */}
      <p className="text-center text-xs text-gray-400 dark:text-gray-500 -mt-4 mb-6">
        {t('api.apiNote')}
      </p>

      {/* ── 2. API Key section ── */}
      <section id="register-section" className="mb-14 space-y-6">
        {/* Plan info banner */}
        {user?.plan === 'FREE' ? (
          <div className="rounded-xl border border-amber-300 bg-amber-50 dark:bg-amber-900/20 dark:border-amber-600 px-5 py-4 mb-6">
            <p className="font-semibold text-amber-800 dark:text-amber-300 mb-1">{t('api.noApiAccess')} — Free Plan</p>
            <p className="text-sm text-amber-700 dark:text-amber-400">{t('api.freeNoApiDesc')}</p>
          </div>
        ) : user ? (
          <div className="rounded-xl border border-emerald-300 bg-emerald-50 dark:bg-emerald-900/20 dark:border-emerald-600 px-5 py-4 mb-6">
            <p className="font-semibold text-emerald-800 dark:text-emerald-300 mb-1">{t('api.apiAccessEnabled')} — {user.plan}</p>
            <p className="text-sm text-emerald-700 dark:text-emerald-400">{t('api.apiAccessEnabledDesc')}</p>
          </div>
        ) : (
          <div className="rounded-xl border border-blue-300 bg-blue-50 dark:bg-blue-900/20 dark:border-blue-600 px-5 py-4 mb-6">
            <p className="font-semibold text-blue-800 dark:text-blue-300 mb-1">{t('api.signInCheckAccess')}</p>
            <p className="text-sm text-blue-700 dark:text-blue-400">{t('api.signInCheckAccessDesc')}</p>
          </div>
        )}

        {/* Register */}
        <div className="rounded-2xl border border-gray-200 bg-white p-6 dark:bg-gray-800 dark:border-gray-700">
          <h2 className="mb-1 text-xl font-bold text-gray-900 dark:text-white">{t('api.registerTitle')}</h2>
          <p className="mb-5 text-sm text-gray-500 dark:text-gray-400">{t('api.registerSubtitle')}</p>
          <div className="flex gap-3 flex-wrap">
            <input
              type="email"
              placeholder={t('api.emailPlaceholder')}
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              onKeyDown={(e) => e.key === 'Enter' && handleRegister()}
              className="flex-1 min-w-0 rounded-xl border border-gray-300 px-4 py-2.5 text-sm focus:border-indigo-500 focus:outline-none focus:ring-1 focus:ring-indigo-500 dark:bg-gray-700 dark:border-gray-600 dark:text-white dark:placeholder-gray-400"
            />
            <button
              onClick={handleRegister}
              disabled={registering || !email.includes('@')}
              className="rounded-xl bg-indigo-600 px-6 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-50 transition-colors"
            >
              {registering ? t('api.registering') : t('api.btnGetKey')}
            </button>
          </div>
          {registerError && (
            <p className="mt-2 text-sm text-red-600 dark:text-red-400">{registerError}</p>
          )}
          {apiKey && (
            <div className="mt-4 rounded-xl border border-green-200 bg-green-50 p-4 dark:bg-green-900/20 dark:border-green-700">
              <p className="mb-1 text-sm font-semibold text-green-800 dark:text-green-300">{t('api.keyCreated')}</p>
              <div className="flex items-center gap-2">
                <code className="flex-1 rounded-lg bg-white px-3 py-2 text-sm font-mono text-gray-800 dark:bg-gray-900 dark:text-gray-200 border border-gray-200 dark:border-gray-700 break-all">
                  {apiKey}
                </code>
                <button
                  onClick={() => copyToClipboard(apiKey, 'apikey')}
                  className="shrink-0 rounded-lg border border-gray-200 bg-white px-3 py-2 text-xs font-medium hover:bg-gray-50 dark:bg-gray-700 dark:border-gray-600 dark:text-gray-300 dark:hover:bg-gray-600"
                >
                  {copiedBlock === 'apikey' ? t('api.copied') : t('api.copyKey')}
                </button>
              </div>
              <p className="mt-2 text-xs text-green-700 dark:text-green-400">
                Save this key — it won't be shown again. You can always look it up with your email.
              </p>
            </div>
          )}
        </div>

        {/* Lookup */}
        <div className="rounded-2xl border border-gray-200 bg-white p-6 dark:bg-gray-800 dark:border-gray-700">
          <h2 className="mb-1 text-xl font-bold text-gray-900 dark:text-white">{t('api.lookupTitle')}</h2>
          <p className="mb-5 text-sm text-gray-500 dark:text-gray-400">{t('api.registerSubtitle')}</p>
          <div className="flex gap-3 flex-wrap">
            <input
              type="text"
              placeholder={t('api.lookupPlaceholder')}
              value={lookupToken}
              onChange={(e) => setLookupToken(e.target.value)}
              onKeyDown={(e) => e.key === 'Enter' && handleLookup()}
              className="flex-1 min-w-0 rounded-xl border border-gray-300 px-4 py-2.5 text-sm font-mono focus:border-indigo-500 focus:outline-none focus:ring-1 focus:ring-indigo-500 dark:bg-gray-700 dark:border-gray-600 dark:text-white dark:placeholder-gray-400"
            />
            <button
              onClick={handleLookup}
              disabled={lookupLoading || !lookupToken.trim()}
              className="rounded-xl bg-indigo-600 px-6 py-2.5 text-sm font-semibold text-white hover:bg-indigo-700 disabled:opacity-50 transition-colors"
            >
              {lookupLoading ? t('api.lookupLoading') : t('api.btnLookup')}
            </button>
          </div>
          {lookupError && (
            <p className="mt-2 text-sm text-red-600 dark:text-red-400">{lookupError}</p>
          )}
          {keyInfo && (
            <div className="mt-4 rounded-xl border border-gray-200 bg-gray-50 p-4 dark:bg-gray-900/40 dark:border-gray-700">
              <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
                <StatCard label={t('api.planLabel')} value={keyInfo.plan} />
                <StatCard label={t('api.usageLabel')} value={String(keyInfo.usage)} />
                <StatCard label="Limit" value={keyInfo.limit === 2147483647 ? '∞' : String(keyInfo.limit)} />
                <StatCard label={t('api.remainingLabel')} value={keyInfo.remaining === 2147483647 ? '∞' : String(keyInfo.remaining)} />
              </div>
              <div className="mt-3">
                <div className="flex items-center justify-between mb-1">
                  <span className="text-xs text-gray-500 dark:text-gray-400">Monthly usage</span>
                  <span className="text-xs text-gray-500 dark:text-gray-400">
                    {keyInfo.usage} / {keyInfo.limit === 2147483647 ? '∞' : keyInfo.limit}
                  </span>
                </div>
                {keyInfo.limit !== 2147483647 && (
                  <div className="h-2 w-full rounded-full bg-gray-200 dark:bg-gray-700">
                    <div
                      className="h-2 rounded-full bg-indigo-600 transition-all"
                      style={{ width: `${Math.min(100, (keyInfo.usage / keyInfo.limit) * 100)}%` }}
                    />
                  </div>
                )}
              </div>
            </div>
          )}
        </div>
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
                  : 'bg-gray-100 text-gray-600 hover:bg-gray-200 dark:bg-gray-800 dark:text-gray-400 dark:hover:bg-gray-700'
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
          <p className="mb-3 text-xs text-gray-500 dark:text-gray-400 bg-blue-50 dark:bg-blue-900/20 border border-blue-200 dark:border-blue-800 rounded-lg px-4 py-2.5">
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
            id="err-401"
            label="401 — Unauthorized"
            code={`{ "error": "UNAUTHORIZED", "message": "Invalid or missing API key" }`}
            copiedBlock={copiedBlock}
            onCopy={copyToClipboard}
          />
        </div>
      </section>

      {/* ── 6. API Reference (Swagger-style) ── */}
      <section className="mb-14">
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
          className="rounded-md px-2.5 py-1 text-xs font-medium text-gray-500 hover:bg-gray-200 dark:text-gray-400 dark:hover:bg-gray-700 transition-colors"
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
