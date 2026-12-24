import { useState } from 'react'
import { backgroundStyle } from '../utils/imageUtils'

interface Props {
  src: string
  alt: string
  background: string
}

/**
 * The result image, fitted into its square box, with the chosen background behind it.
 * The background covers the image area only, so it is cropped exactly as in the download.
 */
export function ResultImage({ src, alt, background }: Props) {
  const [ratio, setRatio] = useState(1)
  return (
    <>
      {background !== 'transparent' && (
        <span className="absolute inset-0 flex items-center justify-center">
          <span className="block" style={{ ...backgroundStyle(background), aspectRatio: ratio, [ratio >= 1 ? 'width' : 'height']: '100%' }} />
        </span>
      )}
      <img
        src={src}
        alt={alt}
        className="absolute inset-0 h-full w-full object-contain"
        onLoad={(e) => setRatio(e.currentTarget.naturalWidth / e.currentTarget.naturalHeight)}
        draggable={false}
      />
    </>
  )
}
