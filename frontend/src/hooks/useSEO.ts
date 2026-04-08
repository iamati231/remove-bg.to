import { useEffect } from 'react'

type Page = 'home' | 'pricing' | 'api' | 'other'

interface SEOData {
  title: string
  description: string
}

const SEO: Record<string, Record<Page, SEOData>> = {
  de: {
    home: {
      title: 'Hintergrund entfernen – KI Hintergrundentferner kostenlos | remove-bg.to',
      description:
        'Hintergrund automatisch entfernen mit KI – kostenlos, schnell, ohne Registrierung. Unterstützt PNG, JPG, WebP und HEIC. Ergebnis als PNG, WebP oder JPG herunterladen.',
    },
    pricing: {
      title: 'Preise – Kostenlos, Starter & Pro | remove-bg.to',
      description:
        'Alle Pläne im Überblick: Kostenlos mit 50 Bildern/Monat, Starter ab €9 oder Pro ab €29/Monat. Batch-Upload, API-Zugang und HD-Downloads inklusive.',
    },
    api: {
      title: 'REST API – Hintergrund entfernen per API | remove-bg.to',
      description:
        'Entferne Bildhintergründe programmatisch via REST API. API-Key-Authentifizierung, Unterstützung für PNG, JPG, WebP und HEIC. Einfache Integration.',
    },
    other: {
      title: 'remove-bg.to – Hintergrund entfernen',
      description: 'Entferne automatisch den Hintergrund deiner Bilder – kostenlos, schnell und ohne Registrierung.',
    },
  },
  en: {
    home: {
      title: 'Remove Background – Free AI Background Remover | remove-bg.to',
      description:
        'Remove image backgrounds automatically with AI – free, fast, no sign-up required. Supports PNG, JPG, WebP and HEIC. Download as PNG, WebP or JPG.',
    },
    pricing: {
      title: 'Pricing – Free, Starter & Pro Plans | remove-bg.to',
      description:
        'All plans at a glance: Free with 50 images/month, Starter from €9 or Pro from €29/month. Batch upload, API access and HD downloads included.',
    },
    api: {
      title: 'REST API – Remove Background via API | remove-bg.to',
      description:
        'Remove image backgrounds programmatically via REST API. API key authentication, supports PNG, JPG, WebP and HEIC. Easy integration.',
    },
    other: {
      title: 'remove-bg.to – Remove Background',
      description: 'Remove image backgrounds automatically – free, fast, no sign-up required.',
    },
  },
  fr: {
    home: {
      title: "Supprimer arrière-plan – Outil IA gratuit | remove-bg.to",
      description:
        "Supprimez automatiquement l'arrière-plan de vos images avec l'IA – gratuit, rapide, sans inscription. PNG, JPG, WebP et HEIC supportés.",
    },
    pricing: {
      title: 'Tarifs – Gratuit, Starter & Pro | remove-bg.to',
      description:
        "Tous les plans : Gratuit avec 50 images/mois, Starter à partir de 9€ ou Pro à 29€/mois. Upload en lot, accès API et téléchargements HD inclus.",
    },
    api: {
      title: "API REST – Supprimer arrière-plan via API | remove-bg.to",
      description:
        "Supprimez les arrière-plans d'images par programmation via API REST. Authentification par clé API, supporte PNG, JPG, WebP et HEIC.",
    },
    other: {
      title: "remove-bg.to – Supprimer arrière-plan",
      description: "Supprimez automatiquement l'arrière-plan de vos images – gratuit, rapide, sans inscription.",
    },
  },
  es: {
    home: {
      title: 'Eliminar fondo – Herramienta IA gratuita | remove-bg.to',
      description:
        'Elimina el fondo de tus imágenes automáticamente con IA – gratis, rápido, sin registro. Compatible con PNG, JPG, WebP y HEIC.',
    },
    pricing: {
      title: 'Precios – Gratis, Starter y Pro | remove-bg.to',
      description:
        'Todos los planes: Gratis con 50 imágenes/mes, Starter desde €9 o Pro desde €29/mes. Subida en lote, acceso API y descargas HD incluidos.',
    },
    api: {
      title: 'API REST – Eliminar fondo vía API | remove-bg.to',
      description:
        'Elimina fondos de imágenes mediante API REST. Autenticación con clave API, compatible con PNG, JPG, WebP y HEIC. Integración sencilla.',
    },
    other: {
      title: 'remove-bg.to – Eliminar fondo',
      description: 'Elimina automáticamente el fondo de tus imágenes – gratis, rápido, sin registro.',
    },
  },
  tr: {
    home: {
      title: 'Arka Plan Kaldır – Ücretsiz Yapay Zeka Aracı | remove-bg.to',
      description:
        'Yapay zeka ile görüntü arka planını otomatik olarak kaldırın – ücretsiz, hızlı, kayıt gerekmez. PNG, JPG, WebP ve HEIC desteklenir.',
    },
    pricing: {
      title: 'Fiyatlandırma – Ücretsiz, Starter ve Pro | remove-bg.to',
      description:
        "Tüm planlar: Ayda 50 görüntü ile Ücretsiz, Starter €9'dan veya Pro €29/ay'dan. Toplu yükleme, API erişimi ve HD indirme dahil.",
    },
    api: {
      title: 'REST API – API ile Arka Plan Kaldırma | remove-bg.to',
      description:
        'REST API aracılığıyla görüntü arka planlarını programatik olarak kaldırın. API anahtarı kimlik doğrulaması, PNG, JPG, WebP ve HEIC desteklenir.',
    },
    other: {
      title: 'remove-bg.to – Arka Plan Kaldır',
      description: 'Görüntü arka planlarını otomatik olarak kaldırın – ücretsiz, hızlı, kayıt gerekmez.',
    },
  },
}

const LANGUAGES = ['de', 'en', 'fr', 'es', 'tr']
const BASE_URL = 'https://remove-bg.to'

function setMeta(name: string, content: string) {
  let el = document.querySelector<HTMLMetaElement>(`meta[name="${name}"]`)
  if (!el) {
    el = document.createElement('meta')
    el.name = name
    document.head.appendChild(el)
  }
  el.content = content
}

function setOgMeta(property: string, content: string) {
  let el = document.querySelector<HTMLMetaElement>(`meta[property="${property}"]`)
  if (!el) {
    el = document.createElement('meta')
    el.setAttribute('property', property)
    document.head.appendChild(el)
  }
  el.content = content
}

function setCanonical(href: string) {
  let el = document.querySelector<HTMLLinkElement>('link[rel="canonical"]')
  if (!el) {
    el = document.createElement('link')
    el.rel = 'canonical'
    document.head.appendChild(el)
  }
  el.href = href
}

function setHreflang(lang: string, href: string) {
  let el = document.querySelector<HTMLLinkElement>(`link[hreflang="${lang}"]`)
  if (!el) {
    el = document.createElement('link')
    el.rel = 'alternate'
    el.setAttribute('hreflang', lang)
    document.head.appendChild(el)
  }
  el.href = href
}

function removeHreflangTags() {
  document.querySelectorAll('link[hreflang]').forEach(el => el.remove())
}

export function useSEO(lang: string, page: Page) {
  useEffect(() => {
    const safeLang = LANGUAGES.includes(lang) ? lang : 'de'
    const seo = SEO[safeLang]?.[page] ?? SEO['de'][page]

    // Title & description
    document.title = seo.title
    setMeta('description', seo.description)

    // Determine page path suffix
    const pathSuffix = page === 'pricing' ? '/pricing' : page === 'api' ? '/api' : ''
    const canonicalUrl = `${BASE_URL}/${safeLang}${pathSuffix}`

    // Canonical
    setCanonical(canonicalUrl)

    // Open Graph
    setOgMeta('og:title', seo.title)
    setOgMeta('og:description', seo.description)
    setOgMeta('og:url', canonicalUrl)
    setOgMeta('og:type', 'website')
    setOgMeta('og:site_name', 'remove-bg.to')
    setOgMeta('og:image', `${BASE_URL}/og-image.png`)

    // Twitter Card
    setMeta('twitter:card', 'summary_large_image')
    setMeta('twitter:title', seo.title)
    setMeta('twitter:description', seo.description)
    setMeta('twitter:image', `${BASE_URL}/og-image.png`)

    // hreflang – alle Sprachen für dieselbe Seite
    removeHreflangTags()
    LANGUAGES.forEach(l => {
      setHreflang(l, `${BASE_URL}/${l}${pathSuffix}`)
    })
    setHreflang('x-default', `${BASE_URL}/de${pathSuffix}`)

    // html lang attribute
    document.documentElement.lang = safeLang
  }, [lang, page])
}
