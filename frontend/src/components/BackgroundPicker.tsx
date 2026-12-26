import { useTranslation } from 'react-i18next'
import { renderGradient } from '../utils/imageUtils'

interface Props {
  value: string
  onChange: (color: string) => void
}

const PRESETS = [
  { id: 'transparent', key: 'transparent' },
  { id: '#ffffff',     key: 'white' },
  { id: '#f3f4f6',     key: 'lightGray' },
  { id: '#000000',     key: 'black' },
  { id: '#dbeafe',     key: 'lightBlue' },
  { id: '#dcfce7',     key: 'lightGreen' },
]

const GRADIENT_TEMPLATES = [
  { id: 'grad-studio', label: 'Studio',  colors: ['#ffffff', '#d4d4d4'], angle: 180 },
  { id: 'grad-sky',    label: 'Sky',     colors: ['#e0f2fe', '#7dd3fc'], angle: 180 },
  { id: 'grad-sunset', label: 'Sunset',  colors: ['#fef3c7', '#fca5a5'], angle: 135 },
  { id: 'grad-mint',   label: 'Mint',    colors: ['#ecfdf5', '#6ee7b7'], angle: 135 },
  { id: 'grad-violet', label: 'Violet',  colors: ['#ede9fe', '#a78bfa'], angle: 135 },
  { id: 'grad-night',  label: 'Night',   colors: ['#1e1b4b', '#4c1d95'], angle: 180 },
]

export function BackgroundPicker({ value, onChange }: Props) {
  const { t } = useTranslation()

  const handleImageUpload = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0]
    if (!file) return
    const reader = new FileReader()
    reader.onload = (ev) => {
      const result = ev.target?.result
      if (typeof result === 'string') onChange('bg-image:' + result)
    }
    reader.readAsDataURL(file)
    e.target.value = ''
  }

  const handleGradient = (tpl: typeof GRADIENT_TEMPLATES[0]) => {
    const dataUrl = renderGradient(tpl.colors, tpl.angle)
    onChange('bg-image:' + dataUrl)
  }

  const isImageBg = value.startsWith('bg-image:')

  return (
    <div className="flex flex-col gap-2">
      {/* ── Solid colours ── */}
      <div className="flex flex-wrap items-center gap-2">
        <span className="text-xs font-medium text-gray-500 dark:text-gray-400">{t('background.label')}</span>

        {PRESETS.map((p) => (
          <button
            key={p.id}
            title={t(`background.${p.key}`)}
            onClick={() => onChange(p.id)}
            className={[
              'h-6 w-6 rounded-full border-2 transition-transform',
              value === p.id ? 'scale-110 border-indigo-500 shadow-sm' : 'border-gray-300 hover:border-gray-400 dark:border-gray-600',
            ].join(' ')}
            style={
              p.id === 'transparent'
                ? {
                    backgroundImage:
                      'linear-gradient(45deg,#d1d5db 25%,transparent 25%),' +
                      'linear-gradient(-45deg,#d1d5db 25%,transparent 25%),' +
                      'linear-gradient(45deg,transparent 75%,#d1d5db 75%),' +
                      'linear-gradient(-45deg,transparent 75%,#d1d5db 75%)',
                    backgroundSize: '8px 8px',
                    backgroundPosition: '0 0,0 4px,4px -4px,-4px 0px',
                  }
                : { backgroundColor: p.id }
            }
          />
        ))}

        {/* Custom colour */}
        <label title={t('background.custom')} className="relative h-6 w-6 cursor-pointer overflow-hidden rounded-full border-2 border-gray-300 hover:border-gray-400 dark:border-gray-600">
          <span className="absolute inset-0 flex items-center justify-center text-xs text-gray-500 dark:text-gray-400">+</span>
          <input type="color" className="absolute inset-0 cursor-pointer opacity-0" onChange={(e) => onChange(e.target.value)} />
        </label>

        {/* Custom image */}
        <label
          title={t('background.image')}
          className={[
            'relative h-6 w-6 cursor-pointer overflow-hidden rounded-full border-2 transition-transform',
            isImageBg ? 'scale-110 border-indigo-500 shadow-sm' : 'border-gray-300 hover:border-gray-400 dark:border-gray-600',
          ].join(' ')}
        >
          {isImageBg ? (
            <img src={value.slice('bg-image:'.length)} className="absolute inset-0 h-full w-full object-cover" alt="" />
          ) : (
            <span className="absolute inset-0 flex items-center justify-center">
              <svg className="h-3.5 w-3.5 text-gray-500 dark:text-gray-400" fill="none" viewBox="0 0 24 24" stroke="currentColor" strokeWidth={2}>
                <path strokeLinecap="round" strokeLinejoin="round" d="M4 16l4.586-4.586a2 2 0 012.828 0L16 16m-2-2l1.586-1.586a2 2 0 012.828 0L20 14m-6-6h.01M6 20h12a2 2 0 002-2V6a2 2 0 00-2-2H6a2 2 0 00-2 2v12a2 2 0 002 2z" />
              </svg>
            </span>
          )}
          <input type="file" accept="image/*" className="absolute inset-0 cursor-pointer opacity-0 w-full h-full" onChange={handleImageUpload} />
        </label>
      </div>

      {/* ── Gradient templates ── */}
      <div className="flex flex-wrap items-center gap-2">
        <span className="text-xs font-medium text-gray-500 dark:text-gray-400">{t('background.templates')}</span>
        {GRADIENT_TEMPLATES.map((tpl) => (
          <button
            key={tpl.id}
            title={tpl.label}
            onClick={() => handleGradient(tpl)}
            className="h-6 w-6 rounded-full border-2 border-gray-300 hover:border-gray-400 transition-transform hover:scale-110 dark:border-gray-600"
            style={{
              background: `linear-gradient(${tpl.angle}deg, ${tpl.colors[0]}, ${tpl.colors[1]})`,
            }}
          />
        ))}
      </div>
    </div>
  )
}
