import { useState, useRef, useCallback, useEffect } from 'react'
import { useTranslation } from 'react-i18next'

interface Props {
  originalSrc: string
  processedSrc: string
  background: string
}

export function BeforeAfterSlider({ originalSrc, processedSrc, background }: Props) {
  const { t } = useTranslation()
  const [sliderPos, setSliderPos] = useState(50)
  const [dragging, setDragging] = useState(false)
  const containerRef = useRef<HTMLDivElement>(null)

  const updatePos = useCallback((clientX: number) => {
    if (!containerRef.current) return
    const rect = containerRef.current.getBoundingClientRect()
    const pct = ((clientX - rect.left) / rect.width) * 100
    setSliderPos(Math.max(2, Math.min(98, pct)))
  }, [])

  useEffect(() => {
    if (!dragging) return
    const onMove = (e: MouseEvent | TouchEvent) => {
      const x = 'touches' in e ? e.touches[0].clientX : e.clientX
      updatePos(x)
    }
    const onUp = () => setDragging(false)
    window.addEventListener('mousemove', onMove)
    window.addEventListener('touchmove', onMove, { passive: true })
    window.addEventListener('mouseup', onUp)
    window.addEventListener('touchend', onUp)
    return () => {
      window.removeEventListener('mousemove', onMove)
      window.removeEventListener('touchmove', onMove)
      window.removeEventListener('mouseup', onUp)
      window.removeEventListener('touchend', onUp)
    }
  }, [dragging, updatePos])

  const bgStyle: React.CSSProperties =
    background === 'transparent'
      ? {
          backgroundImage:
            'linear-gradient(45deg,#d1d5db 25%,transparent 25%),' +
            'linear-gradient(-45deg,#d1d5db 25%,transparent 25%),' +
            'linear-gradient(45deg,transparent 75%,#d1d5db 75%),' +
            'linear-gradient(-45deg,transparent 75%,#d1d5db 75%)',
          backgroundSize: '16px 16px',
          backgroundPosition: '0 0,0 8px,8px -8px,-8px 0px',
        }
      : { backgroundColor: background }

  return (
    <div
      ref={containerRef}
      className="relative w-full select-none cursor-ew-resize overflow-hidden rounded-xl"
      style={{ aspectRatio: '1' }}
      onMouseDown={(e) => { setDragging(true); updatePos(e.clientX) }}
      onTouchStart={(e) => { setDragging(true); updatePos(e.touches[0].clientX) }}
    >
      {/* Processed image with chosen background */}
      <div className="absolute inset-0" style={bgStyle} />
      <img
        src={processedSrc}
        alt={t('slider.result')}
        className="absolute inset-0 h-full w-full object-contain"
        draggable={false}
      />

      {/* Original image — clipped to left portion */}
      <img
        src={originalSrc}
        alt={t('slider.original')}
        className="absolute inset-0 h-full w-full object-contain"
        style={{ clipPath: `inset(0 ${100 - sliderPos}% 0 0)` }}
        draggable={false}
      />

      {/* Labels */}
      {sliderPos > 12 && (
        <span className="pointer-events-none absolute left-2 top-2 rounded bg-black/50 px-1.5 py-0.5 text-xs text-white">
          {t('slider.original')}
        </span>
      )}
      {sliderPos < 88 && (
        <span className="pointer-events-none absolute right-2 top-2 rounded bg-black/50 px-1.5 py-0.5 text-xs text-white">
          {t('slider.result')}
        </span>
      )}

      {/* Divider line + handle */}
      <div
        className="pointer-events-none absolute top-0 bottom-0 w-px bg-white shadow-[0_0_6px_rgba(0,0,0,0.4)]"
        style={{ left: `${sliderPos}%`, transform: 'translateX(-50%)' }}
      >
        <div className="absolute top-1/2 left-1/2 flex h-8 w-8 -translate-x-1/2 -translate-y-1/2 items-center justify-center rounded-full bg-white shadow-lg">
          <svg className="h-4 w-4 text-gray-500" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
            <path strokeLinecap="round" strokeLinejoin="round" d="M8 9l-3 3 3 3M16 9l3 3-3 3" />
          </svg>
        </div>
      </div>
    </div>
  )
}
