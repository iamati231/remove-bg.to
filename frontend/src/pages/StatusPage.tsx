import { useState, useEffect, useCallback } from 'react'
import { useNavigate, useParams } from 'react-router-dom'

interface StatusData {
  status: 'ok' | 'degraded' | 'down'
  components: Record<string, 'up' | 'down'>
  timestamp: string
}

const LABELS: Record<string, Record<string, string>> = {
  de: { api: 'API', worker: 'KI-Verarbeitung', title: 'Systemstatus', allOk: 'Alle Systeme laufen', degraded: 'Eingeschränkter Betrieb', down: 'Systemausfall', lastChecked: 'Zuletzt geprüft', refresh: 'Aktualisieren', back: 'Zurück', up: 'Betrieb', downLabel: 'Ausgefallen' },
  en: { api: 'API', worker: 'AI Processing', title: 'System Status', allOk: 'All systems operational', degraded: 'Partial outage', down: 'System outage', lastChecked: 'Last checked', refresh: 'Refresh', back: 'Back', up: 'Operational', downLabel: 'Down' },
  fr: { api: 'API', worker: 'Traitement IA', title: 'État du système', allOk: 'Tous les systèmes fonctionnent', degraded: 'Interruption partielle', down: 'Panne système', lastChecked: 'Dernière vérification', refresh: 'Actualiser', back: 'Retour', up: 'Opérationnel', downLabel: 'En panne' },
  es: { api: 'API', worker: 'Procesamiento IA', title: 'Estado del sistema', allOk: 'Todos los sistemas operativos', degraded: 'Interrupción parcial', down: 'Fallo del sistema', lastChecked: 'Última comprobación', refresh: 'Actualizar', back: 'Volver', up: 'Operativo', downLabel: 'Caído' },
  tr: { api: 'API', worker: 'YZ İşleme', title: 'Sistem Durumu', allOk: 'Tüm sistemler çalışıyor', degraded: 'Kısmi kesinti', down: 'Sistem arızası', lastChecked: 'Son kontrol', refresh: 'Yenile', back: 'Geri', up: 'Çalışıyor', downLabel: 'Çevrimdışı' },
}

export function StatusPage() {
  const { lang = 'de' } = useParams<{ lang: string }>()
  const navigate = useNavigate()
  const l = LABELS[lang] ?? LABELS.en
  const [data, setData] = useState<StatusData | null>(null)
  const [loading, setLoading] = useState(true)
  const [lastChecked, setLastChecked] = useState<Date | null>(null)

  const fetchStatus = useCallback(async () => {
    setLoading(true)
    try {
      const res = await fetch('/api/v1/status')
      if (!res.ok) throw new Error('down')
      setData(await res.json())
    } catch {
      setData({ status: 'down', components: { api: 'down', worker: 'down' }, timestamp: new Date().toISOString() })
    } finally {
      setLoading(false)
      setLastChecked(new Date())
    }
  }, [])

  useEffect(() => {
    fetchStatus()
    const t = setInterval(fetchStatus, 30_000)
    return () => clearInterval(t)
  }, [fetchStatus])

  const overall = data?.status ?? 'ok'

  const bannerColor = {
    ok: 'bg-green-500',
    degraded: 'bg-yellow-500',
    down: 'bg-red-500',
  }[overall]

  const bannerText = {
    ok: l.allOk,
    degraded: l.degraded,
    down: l.down,
  }[overall]

  return (
    <div className="mx-auto max-w-2xl px-4 pt-10 pb-20 sm:px-6">
      <button
        onClick={() => navigate(`/${lang}`)}
        className="mb-8 flex items-center gap-1.5 text-sm text-gray-500 hover:text-gray-700 dark:text-gray-400 dark:hover:text-gray-200"
      >
        <svg className="h-4 w-4" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
          <path strokeLinecap="round" strokeLinejoin="round" d="M15 19l-7-7 7-7" />
        </svg>
        {l.back}
      </button>

      <h1 className="text-3xl font-extrabold text-gray-900 dark:text-white mb-8">{l.title}</h1>

      {/* Overall status banner */}
      <div className={`${bannerColor} rounded-2xl p-5 mb-8 flex items-center gap-4`}>
        {loading ? (
          <svg className="h-6 w-6 text-white animate-spin shrink-0" viewBox="0 0 24 24" fill="none">
            <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
            <path className="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8v8H4z" />
          </svg>
        ) : (
          <div className="h-4 w-4 rounded-full bg-white shrink-0 shadow-md" />
        )}
        <span className="text-white font-bold text-lg">{bannerText}</span>
      </div>

      {/* Component cards */}
      <div className="space-y-3 mb-8">
        {data && Object.entries(data.components).map(([name, status]) => (
          <div key={name} className="flex items-center justify-between rounded-xl border border-gray-200 bg-white px-5 py-4 dark:border-gray-700 dark:bg-gray-800">
            <span className="font-medium text-gray-800 dark:text-gray-200">
              {l[name] ?? name}
            </span>
            <span className={`flex items-center gap-2 text-sm font-semibold ${status === 'up' ? 'text-green-600 dark:text-green-400' : 'text-red-600 dark:text-red-400'}`}>
              <span className={`h-2 w-2 rounded-full ${status === 'up' ? 'bg-green-500' : 'bg-red-500'}`} />
              {status === 'up' ? l.up : l.downLabel}
            </span>
          </div>
        ))}
      </div>

      {/* Footer */}
      <div className="flex items-center justify-between text-xs text-gray-500 dark:text-gray-400">
        <span>
          {lastChecked && `${l.lastChecked}: ${lastChecked.toLocaleTimeString()}`}
        </span>
        <button
          onClick={fetchStatus}
          disabled={loading}
          className="flex items-center gap-1.5 rounded-lg border border-gray-200 px-3 py-1.5 text-gray-500 hover:bg-gray-50 dark:border-gray-700 dark:text-gray-400 dark:hover:bg-gray-800 disabled:opacity-50 transition-colors"
        >
          <svg className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
            <path strokeLinecap="round" strokeLinejoin="round" d="M4 4v5h.582m15.356 2A8.001 8.001 0 004.582 9m0 0H9m11 11v-5h-.581m0 0a8.003 8.003 0 01-15.357-2m15.357 2H15" />
          </svg>
          {l.refresh}
        </button>
      </div>
    </div>
  )
}
