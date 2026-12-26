import { useRef, useEffect, useState, useCallback, useMemo } from 'react'
import { useTranslation } from 'react-i18next'

type BrushMode = 'erase' | 'restore' | 'pan'

// Undo keeps whole-canvas snapshots: up to 20 at 2500×2500 px. Larger images keep fewer
// steps, so the memory needed does not grow with them.
const UNDO_BUDGET_BYTES = 20 * 2500 * 2500 * 4

// The brush size is in image pixels. Past 2500 px on the long side it grows with the image,
// so that in the fitted view a stroke stays as wide on screen.
const brushScale = (canvas: HTMLCanvasElement | null) =>
  canvas ? Math.max(1, Math.max(canvas.width, canvas.height) / 2500) : 1

interface Props {
  resultUrl: string
  originalSrc: string
  onExport: (dataUrl: string) => void
}

export function ImageEditor({ resultUrl, originalSrc, onExport }: Props) {
  const { t } = useTranslation()
  const containerRef = useRef<HTMLDivElement>(null)
  const canvasRef = useRef<HTMLCanvasElement>(null)

  const [zoom, setZoom] = useState(1)
  const [pan, setPan] = useState({ x: 0, y: 0 })
  const [brushMode, setBrushMode] = useState<BrushMode>('erase')
  const [brushSize, setBrushSize] = useState(20)
  const [loaded, setLoaded] = useState(false)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [canUndo, setCanUndo] = useState(false)
  const [canRedo, setCanRedo] = useState(false)

  // Refs for use in event handlers without stale closures
  const zoomRef = useRef(zoom)
  const panRef = useRef(pan)
  const brushModeRef = useRef(brushMode)
  const brushSizeRef = useRef(brushSize)
  useEffect(() => { zoomRef.current = zoom }, [zoom])
  useEffect(() => { panRef.current = pan }, [pan])
  useEffect(() => { brushModeRef.current = brushMode }, [brushMode])
  useEffect(() => { brushSizeRef.current = brushSize }, [brushSize])

  // Worker result snapshot (initial state of processed image)
  const originalDataRef = useRef<ImageData | null>(null)
  // Original upload pixels — restore brush paints FROM this
  const sourceDataRef = useRef<ImageData | null>(null)
  const undoStack = useRef<ImageData[]>([])
  const redoStack = useRef<ImageData[]>([])
  // True until the running stroke has saved the canvas it started from.
  const undoPending = useRef(false)
  // The one pointer (mouse, pen or finger) that is painting or panning; others are ignored.
  const activePointer = useRef<number | null>(null)
  const lastPoint = useRef<{ x: number; y: number } | null>(null)
  const panStart = useRef<{ mx: number; my: number; px: number; py: number } | null>(null)

  // Load worker result into canvas
  useEffect(() => {
    const canvas = canvasRef.current
    if (!canvas) return
    const ctx = canvas.getContext('2d', { willReadFrequently: true })
    if (!ctx) return

    setLoaded(false)
    setLoadError(null)
    sourceDataRef.current = null

    const img = new Image()
    img.onerror = () => setLoadError(t('editor.errorLoad'))
    img.onload = () => {
      canvas.width = img.naturalWidth
      canvas.height = img.naturalHeight
      ctx.drawImage(img, 0, 0)
      originalDataRef.current = ctx.getImageData(0, 0, canvas.width, canvas.height)
      undoStack.current = []
      redoStack.current = []
      setCanUndo(false)
      setCanRedo(false)

      const container = containerRef.current
      if (container) {
        const s = Math.min(
          container.clientWidth / img.naturalWidth,
          container.clientHeight / img.naturalHeight,
          1,
        )
        const px = (container.clientWidth - img.naturalWidth * s) / 2
        const py = (container.clientHeight - img.naturalHeight * s) / 2
        setZoom(s)
        setPan({ x: px, y: py })
        zoomRef.current = s
        panRef.current = { x: px, y: py }
      }
      setLoaded(true)
    }
    img.src = resultUrl
  }, [resultUrl])

  // Load original upload into sourceDataRef — scaled to match result canvas size
  // The restore brush paints pixels from this (original colors, bag still intact)
  useEffect(() => {
    if (!loaded) return
    const canvas = canvasRef.current
    if (!canvas || canvas.width === 0) return

    const img = new Image()
    img.onload = () => {
      const offscreen = document.createElement('canvas')
      offscreen.width = canvas.width
      offscreen.height = canvas.height
      const ctx = offscreen.getContext('2d')
      if (!ctx) return
      ctx.drawImage(img, 0, 0, offscreen.width, offscreen.height)
      sourceDataRef.current = ctx.getImageData(0, 0, offscreen.width, offscreen.height)
      originalDataRef.current = null // only the fallback until the upload was read
      offscreen.width = offscreen.height = 0 // iOS counts a canvas until it is collected
    }
    img.src = originalSrc
  }, [originalSrc, loaded])

  const toCanvasCoords = useCallback((clientX: number, clientY: number) => {
    const container = containerRef.current
    if (!container) return null
    const rect = container.getBoundingClientRect()
    return {
      x: (clientX - rect.left - panRef.current.x) / zoomRef.current,
      y: (clientY - rect.top - panRef.current.y) / zoomRef.current,
    }
  }, [])

  const pushUndo = useCallback(() => {
    const canvas = canvasRef.current
    if (!canvas) return
    const ctx = canvas.getContext('2d', { willReadFrequently: true })
    if (!ctx) return
    const steps = Math.max(1, Math.min(20, Math.floor(UNDO_BUDGET_BYTES / (canvas.width * canvas.height * 4))))
    undoStack.current = [...undoStack.current, ctx.getImageData(0, 0, canvas.width, canvas.height)].slice(-steps)
    redoStack.current = []
    setCanUndo(true)
    setCanRedo(false)
  }, [])

  // Paints along the line from one pointer position to the next, so fast strokes have no gaps.
  const paintLine = useCallback((from: { x: number; y: number }, to: { x: number; y: number }) => {
    const canvas = canvasRef.current
    if (!canvas) return
    const ctx = canvas.getContext('2d', { willReadFrequently: true })
    if (!ctx) return
    const r = Math.round(brushSizeRef.current * brushScale(canvas))
    const ax = Math.floor(from.x), ay = Math.floor(from.y)
    const dx = Math.floor(to.x) - ax, dy = Math.floor(to.y) - ay
    const cw = canvas.width
    const ox = Math.max(Math.min(ax, ax + dx) - r, 0)
    const oy = Math.max(Math.min(ay, ay + dy) - r, 0)
    const w = Math.min(Math.max(ax, ax + dx) + r + 1, cw) - ox
    const h = Math.min(Math.max(ay, ay + dy) + r + 1, canvas.height) - oy
    if (w <= 0 || h <= 0) return
    // Saved only once the brush reaches the image, so a click beside it costs no undo step.
    if (undoPending.current) {
      pushUndo() // first: if it throws, the flag stays set and no pixel changes
      undoPending.current = false
    }
    const patch = ctx.getImageData(ox, oy, w, h)
    const length2 = dx * dx + dy * dy
    const mode = brushModeRef.current

    // Restore uses original upload pixels; fall back to worker result if not yet loaded
    const restoreSource = sourceDataRef.current ?? originalDataRef.current

    for (let py = 0; py < h; py++) {
      for (let px2 = 0; px2 < w; px2++) {
        const gx = ox + px2
        const gy = oy + py
        // Distance to the nearest point of the line segment.
        const along = length2 ? Math.min(Math.max(((gx - ax) * dx + (gy - ay) * dy) / length2, 0), 1) : 0
        if ((gx - ax - along * dx) ** 2 + (gy - ay - along * dy) ** 2 > r * r) continue
        const i = (py * w + px2) * 4
        const oi = (gy * cw + gx) * 4
        if (mode === 'erase') {
          patch.data[i + 3] = 0
        } else if (restoreSource) {
          // Copy original upload pixel (full RGBA — brings back removed objects)
          patch.data[i + 0] = restoreSource.data[oi + 0]
          patch.data[i + 1] = restoreSource.data[oi + 1]
          patch.data[i + 2] = restoreSource.data[oi + 2]
          patch.data[i + 3] = restoreSource.data[oi + 3]
        }
      }
    }
    ctx.putImageData(patch, ox, oy)
  }, [pushUndo])

  const handlePointerDown = useCallback((e: React.PointerEvent) => {
    e.preventDefault()
    if (!loaded) return // the canvas is still blank; a stroke now would have no undo step
    if (activePointer.current !== null) return // a second finger neither paints nor pans
    if (brushModeRef.current === 'pan' || e.button === 1) {
      activePointer.current = e.pointerId
      panStart.current = { mx: e.clientX, my: e.clientY, px: panRef.current.x, py: panRef.current.y }
      return
    }
    if (e.button !== 0) return
    activePointer.current = e.pointerId
    undoPending.current = true
    lastPoint.current = toCanvasCoords(e.clientX, e.clientY)
    if (lastPoint.current) paintLine(lastPoint.current, lastPoint.current)
  }, [loaded, toCanvasCoords, paintLine])

  const handlePointerMove = useCallback((e: React.PointerEvent) => {
    if (e.pointerId !== activePointer.current) return
    if (panStart.current) {
      const dx = e.clientX - panStart.current.mx
      const dy = e.clientY - panStart.current.my
      const newPan = { x: panStart.current.px + dx, y: panStart.current.py + dy }
      setPan(newPan)
      panRef.current = newPan
      return
    }
    const pos = toCanvasCoords(e.clientX, e.clientY)
    if (!pos || !lastPoint.current) return
    paintLine(lastPoint.current, pos)
    lastPoint.current = pos
  }, [toCanvasCoords, paintLine])

  const handlePointerEnd = useCallback((e: React.PointerEvent) => {
    if (e.pointerId !== activePointer.current) return
    activePointer.current = null
    panStart.current = null
    lastPoint.current = null
  }, [])

  // Native listener: React's onWheel is passive and cannot stop the page from scrolling along.
  useEffect(() => {
    const container = containerRef.current
    if (!container) return
    const onWheel = (e: WheelEvent) => {
      e.preventDefault()
      const rect = container.getBoundingClientRect()
      const mx = e.clientX - rect.left
      const my = e.clientY - rect.top
      const factor = e.deltaY < 0 ? 1.12 : 0.9
      const newZoom = Math.min(Math.max(zoomRef.current * factor, 0.05), 20)
      const scale = newZoom / zoomRef.current
      const newPan = {
        x: mx - scale * (mx - panRef.current.x),
        y: my - scale * (my - panRef.current.y),
      }
      setZoom(newZoom)
      setPan(newPan)
      zoomRef.current = newZoom
      panRef.current = newPan
    }
    container.addEventListener('wheel', onWheel, { passive: false })
    return () => container.removeEventListener('wheel', onWheel)
  }, [])

  const zoomBy = useCallback((factor: number) => {
    const container = containerRef.current
    if (!container) return
    const cx = container.clientWidth / 2
    const cy = container.clientHeight / 2
    const newZoom = Math.min(Math.max(zoomRef.current * factor, 0.05), 20)
    const scale = newZoom / zoomRef.current
    const newPan = {
      x: cx - scale * (cx - panRef.current.x),
      y: cy - scale * (cy - panRef.current.y),
    }
    setZoom(newZoom)
    setPan(newPan)
    zoomRef.current = newZoom
    panRef.current = newPan
  }, [])

  const undo = useCallback(() => {
    if (!undoStack.current.length) return
    const canvas = canvasRef.current
    if (!canvas) return
    const ctx = canvas.getContext('2d', { willReadFrequently: true })
    if (!ctx) return
    redoStack.current = [...redoStack.current, ctx.getImageData(0, 0, canvas.width, canvas.height)]
    const prev = undoStack.current[undoStack.current.length - 1]
    undoStack.current = undoStack.current.slice(0, -1)
    ctx.putImageData(prev, 0, 0)
    setCanUndo(undoStack.current.length > 0)
    setCanRedo(true)
  }, [])

  const redo = useCallback(() => {
    if (!redoStack.current.length) return
    const canvas = canvasRef.current
    if (!canvas) return
    const ctx = canvas.getContext('2d', { willReadFrequently: true })
    if (!ctx) return
    undoStack.current = [...undoStack.current, ctx.getImageData(0, 0, canvas.width, canvas.height)]
    const next = redoStack.current[redoStack.current.length - 1]
    redoStack.current = redoStack.current.slice(0, -1)
    ctx.putImageData(next, 0, 0)
    setCanUndo(true)
    setCanRedo(redoStack.current.length > 0)
  }, [])

  // Keyboard shortcuts
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.ctrlKey || e.metaKey) && !e.shiftKey && e.key === 'z') { e.preventDefault(); undo() }
      if ((e.ctrlKey || e.metaKey) && (e.key === 'y' || (e.shiftKey && e.key === 'Z'))) { e.preventDefault(); redo() }
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [undo, redo])

  const handleExport = useCallback(() => {
    const canvas = canvasRef.current
    if (!canvas) return
    onExport(canvas.toDataURL('image/png'))
  }, [onExport])

  // Round brush cursor sized to match the brush footprint on screen
  const cursor = useMemo(() => {
    if (brushMode === 'pan') return 'grab'
    const r = Math.min(Math.max(Math.round(brushSize * brushScale(canvasRef.current) * zoom), 4), 80)
    const size = r * 2 + 4
    const c = r + 2
    const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="${size}" height="${size}"><circle cx="${c}" cy="${c}" r="${r}" fill="none" stroke="rgba(0,0,0,0.5)" stroke-width="2.5"/><circle cx="${c}" cy="${c}" r="${r}" fill="none" stroke="white" stroke-width="1.5"/></svg>`
    return `url('data:image/svg+xml;charset=utf8,${encodeURIComponent(svg)}') ${c} ${c}, crosshair`
  }, [brushMode, brushSize, zoom, loaded]) // loaded: the canvas has its real size from then on

  return (
    <div className="flex flex-col gap-2">
      {/* Toolbar — Row 1: mode | brush size | zoom. On phones the mode switch takes its own line. */}
      <div className="flex flex-wrap items-center gap-2">
        {/* Brush modes */}
        <div className="flex w-full rounded-lg border border-gray-200 overflow-hidden text-xs dark:border-gray-600 sm:w-auto">
          <button
            onClick={() => setBrushMode('erase')}
            className={`min-h-11 flex-auto px-2.5 py-1.5 font-medium transition-colors sm:min-h-0 ${brushMode === 'erase' ? 'bg-rose-500 text-white' : 'bg-white text-gray-700 hover:bg-gray-50 dark:bg-gray-700 dark:text-gray-300 dark:hover:bg-gray-600'}`}
          >
            {t('editor.erase')}
          </button>
          <button
            onClick={() => setBrushMode('restore')}
            className={`min-h-11 flex-auto px-2.5 py-1.5 font-medium transition-colors sm:min-h-0 border-l border-gray-200 dark:border-gray-600 ${brushMode === 'restore' ? 'bg-emerald-500 text-white' : 'bg-white text-gray-700 hover:bg-gray-50 dark:bg-gray-700 dark:text-gray-300 dark:hover:bg-gray-600'}`}
          >
            {t('editor.restore')}
          </button>
          <button
            onClick={() => setBrushMode('pan')}
            className={`min-h-11 flex-auto px-2.5 py-1.5 font-medium transition-colors sm:min-h-0 border-l border-gray-200 dark:border-gray-600 ${brushMode === 'pan' ? 'bg-blue-500 text-white' : 'bg-white text-gray-700 hover:bg-gray-50 dark:bg-gray-700 dark:text-gray-300 dark:hover:bg-gray-600'}`}
          >
            {t('editor.pan')}
          </button>
        </div>

        {/* Brush size */}
        {brushMode !== 'pan' && (
          <div className="flex min-w-0 flex-1 items-center gap-1.5 sm:flex-none">
            <span className="text-xs text-gray-500 dark:text-gray-400 shrink-0">{t('editor.size')}</span>
            <input
              type="range" min={2} max={80} value={brushSize}
              onChange={e => setBrushSize(+e.target.value)}
              aria-label={t('editor.size')}
              className="h-11 w-full min-w-0 sm:h-6 sm:w-20 accent-gray-700 dark:accent-gray-300"
            />
            <span className="text-xs text-gray-700 w-5 tabular-nums dark:text-gray-300 shrink-0">{brushSize}</span>
          </div>
        )}

        {/* Zoom — pushed to the right */}
        <div className="flex items-center gap-1 ml-auto shrink-0">
          <button onClick={() => zoomBy(0.8)} className="h-11 w-11 text-xs border border-gray-200 rounded hover:bg-gray-50 sm:h-auto sm:w-auto sm:px-2 sm:py-1 dark:border-gray-600 dark:text-gray-300 dark:hover:bg-gray-700">−</button>
          <span className="text-xs w-10 text-center text-gray-600 tabular-nums dark:text-gray-400">{Math.round(zoom * 100)}%</span>
          <button onClick={() => zoomBy(1.25)} className="h-11 w-11 text-xs border border-gray-200 rounded hover:bg-gray-50 sm:h-auto sm:w-auto sm:px-2 sm:py-1 dark:border-gray-600 dark:text-gray-300 dark:hover:bg-gray-700">+</button>
        </div>
      </div>

      {/* Toolbar — Row 2: undo/redo + apply */}
      <div className="flex flex-wrap items-center gap-2">
        <button
          onClick={undo} disabled={!canUndo}
          title={t('editor.undoTitle')}
          className="min-h-11 px-2.5 py-1 text-xs border border-gray-200 rounded sm:min-h-0 hover:bg-gray-50 disabled:opacity-40 disabled:cursor-not-allowed dark:border-gray-600 dark:text-gray-300 dark:hover:bg-gray-700"
        >
          ↩ {t('editor.undo')}
        </button>
        <button
          onClick={redo} disabled={!canRedo}
          title={t('editor.redoTitle')}
          className="min-h-11 px-2.5 py-1 text-xs border border-gray-200 rounded sm:min-h-0 hover:bg-gray-50 disabled:opacity-40 disabled:cursor-not-allowed dark:border-gray-600 dark:text-gray-300 dark:hover:bg-gray-700"
        >
          ↪ {t('editor.redo')}
        </button>
        <button
          onClick={handleExport} disabled={!loaded} // before that the canvas is blank
          className="ml-auto min-h-11 px-3 py-1.5 text-sm bg-indigo-600 text-white rounded-lg hover:bg-indigo-700 font-medium sm:min-h-0 disabled:opacity-40 disabled:cursor-not-allowed"
        >
          {t('editor.apply')}
        </button>
      </div>

      {/* Canvas viewport */}
      <div
        ref={containerRef}
        className="relative touch-none overflow-hidden rounded-xl border border-gray-200 select-none dark:border-gray-600"
        style={{
          height: 'clamp(280px, 50vh, 420px)',
          cursor,
          backgroundColor: '#f0f0f0',
          backgroundImage:
            'linear-gradient(45deg,#c8c8c8 25%,transparent 25%),' +
            'linear-gradient(-45deg,#c8c8c8 25%,transparent 25%),' +
            'linear-gradient(45deg,transparent 75%,#c8c8c8 75%),' +
            'linear-gradient(-45deg,transparent 75%,#c8c8c8 75%)',
          backgroundSize: '16px 16px',
          backgroundPosition: '0 0,0 8px,8px -8px,-8px 0px',
        }}
        onPointerDown={handlePointerDown}
        onPointerMove={handlePointerMove}
        onPointerUp={handlePointerEnd}
        onPointerCancel={handlePointerEnd}
        onPointerLeave={handlePointerEnd}
      >
        {/* Canvas is always mounted so canvasRef is available for the effect */}
        <div
          style={{
            position: 'absolute',
            left: 0,
            top: 0,
            transformOrigin: '0 0',
            transform: `translate(${pan.x}px,${pan.y}px) scale(${zoom})`,
            visibility: loaded ? 'visible' : 'hidden',
          }}
        >
          <canvas
            ref={canvasRef}
            style={{ display: 'block', imageRendering: zoom > 2 ? 'pixelated' : 'auto' }}
          />
          {/* Ghost overlay: shows original image when in restore mode */}
          <img
            src={originalSrc}
            alt=""
            draggable={false}
            style={{
              position: 'absolute',
              top: 0,
              left: 0,
              width: '100%',
              height: '100%',
              display: 'block',
              pointerEvents: 'none',
              imageRendering: zoom > 2 ? 'pixelated' : 'auto',
              opacity: brushMode === 'restore' ? 0.4 : 0,
              transition: 'opacity 0.2s ease',
            }}
          />
        </div>

        {loadError && (
          // Own background: the checkerboard is light in both themes.
          <div className="absolute inset-0 m-auto flex h-fit w-fit flex-col items-center gap-2 rounded-lg bg-white p-4 dark:bg-gray-800">
            <svg className="h-8 w-8 text-red-500 dark:text-red-400" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={1.5}>
              <path strokeLinecap="round" strokeLinejoin="round" d="M12 9v3.75m-9.303 3.376c-.866 1.5.217 3.374 1.948 3.374h14.71c1.73 0 2.813-1.874 1.948-3.374L13.949 3.378c-.866-1.5-3.032-1.5-3.898 0L2.697 16.126zM12 15.75h.007v.008H12v-.008z" />
            </svg>
            <p className="text-sm text-red-600 font-medium text-center dark:text-red-400">{loadError}</p>
          </div>
        )}

        {!loaded && !loadError && (
          <div className="absolute inset-0 flex items-center justify-center">
            <div className="animate-spin rounded-full h-8 w-8 border-2 border-indigo-600 border-t-transparent" />
          </div>
        )}

      </div>

      <p className="text-xs text-gray-500 text-center dark:text-gray-400">
        {t('editor.hint')}
      </p>
    </div>
  )
}
