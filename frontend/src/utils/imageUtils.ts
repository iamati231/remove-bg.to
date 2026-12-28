import type { CSSProperties } from 'react'

export type OutputFormat = 'png' | 'webp' | 'jpeg'

const IMAGE_BG_PREFIX = 'bg-image:'

/** CSS for a chosen background: a colour, or an image cropped to fill, as in the export. */
export function backgroundStyle(background: string): CSSProperties {
  return background.startsWith(IMAGE_BG_PREFIX)
    ? { backgroundImage: `url("${background.slice(IMAGE_BG_PREFIX.length)}")`, backgroundSize: 'cover', backgroundPosition: 'center' }
    : { backgroundColor: background }
}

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
    // An Error rather than the DOM event, which carries no message.
    img.onerror = () => reject(new Error('Image load failed'))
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

  if (effectiveBg.startsWith(IMAGE_BG_PREFIX)) {
    const bgImg = await loadImage(effectiveBg.slice(IMAGE_BG_PREFIX.length))
    // Crop to fill, like background-size: cover in the previews. An SVG without a size fills the canvas.
    const bw = bgImg.naturalWidth || canvas.width
    const bh = bgImg.naturalHeight || canvas.height
    const scale = Math.max(canvas.width / bw, canvas.height / bh)
    ctx.drawImage(bgImg, (canvas.width - bw * scale) / 2, (canvas.height - bh * scale) / 2, bw * scale, bh * scale)
  } else if (effectiveBg !== 'transparent') {
    ctx.fillStyle = effectiveBg
    ctx.fillRect(0, 0, canvas.width, canvas.height)
  }

  ctx.drawImage(img, 0, 0)

  return new Promise((resolve, reject) => {
    canvas.toBlob(
      (b) => {
        // Release now: iOS caps the memory of all canvases, and the ZIP makes one per image.
        canvas.width = canvas.height = 0
        if (b) resolve(b)
        else reject(new Error('toBlob failed'))
      },
      getMimeType(format),
      0.92,
    )
  })
}
