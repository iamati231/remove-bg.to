export type OutputFormat = 'png' | 'webp' | 'jpeg'

/** Renders a linear gradient to a PNG data URL (used for gradient background templates). */
export function renderGradient(colors: string[], angleDeg: number, size = 800): string {
  const canvas = document.createElement('canvas')
  canvas.width = size
  canvas.height = size
  const ctx = canvas.getContext('2d')!
  const rad = (angleDeg * Math.PI) / 180
  const cx = size / 2
  const cy = size / 2
  const len = size * 0.71 // half-diagonal approximation
  const grad = ctx.createLinearGradient(
    cx - Math.cos(rad) * len, cy - Math.sin(rad) * len,
    cx + Math.cos(rad) * len, cy + Math.sin(rad) * len,
  )
  colors.forEach((c, i) => grad.addColorStop(i / (colors.length - 1), c))
  ctx.fillStyle = grad
  ctx.fillRect(0, 0, size, size)
  return canvas.toDataURL('image/png')
}

export function getMimeType(format: OutputFormat): string {
  if (format === 'jpeg') return 'image/jpeg'
  if (format === 'webp') return 'image/webp'
  return 'image/png'
}

export function getExtension(format: OutputFormat): string {
  if (format === 'jpeg') return 'jpg'
  if (format === 'webp') return 'webp'
  return 'png'
}

function loadImage(src: string): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const img = new Image()
    img.onload = () => resolve(img)
    img.onerror = reject
    img.src = src
  })
}

/**
 * Composites a processed (transparent) image onto a background and exports it
 * in the requested format.
 *
 * background can be:
 *   'transparent'       – no fill (only meaningful for png/webp)
 *   '#rrggbb'           – solid colour
 *   'bg-image:<dataUrl>'– an image uploaded by the user
 */
export async function compositeAndExport(
  src: string,
  background: string,
  format: OutputFormat,
): Promise<Blob> {
  const img = await loadImage(src)
  const canvas = document.createElement('canvas')
  canvas.width = img.naturalWidth
  canvas.height = img.naturalHeight
  const ctx = canvas.getContext('2d')!

  // JPEG has no alpha channel → fall back to white
  const effectiveBg =
    format === 'jpeg' && background === 'transparent' ? '#ffffff' : background

  if (effectiveBg.startsWith('bg-image:')) {
    const bgImg = await loadImage(effectiveBg.slice('bg-image:'.length))
    ctx.drawImage(bgImg, 0, 0, canvas.width, canvas.height)
  } else if (effectiveBg !== 'transparent') {
    ctx.fillStyle = effectiveBg
    ctx.fillRect(0, 0, canvas.width, canvas.height)
  }

  ctx.drawImage(img, 0, 0)

  return new Promise((resolve, reject) => {
    canvas.toBlob(
      (b) => (b ? resolve(b) : reject(new Error('toBlob failed'))),
      getMimeType(format),
      0.92,
    )
  })
}
