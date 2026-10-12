import { createI18n } from 'vue-i18n'
import { watch } from 'vue'
import en from './locales/en.json'
import nl from './locales/nl.json'
import { resolveLocale } from './locale'

let savedLocale
try {
  savedLocale = localStorage.getItem('site-language')
} catch {
  // Storage may be blocked; the selection still works for this visit.
}
const initialLocale = resolveLocale(
  savedLocale,
  navigator.languages?.length ? navigator.languages : [navigator.language],
)

const i18n = createI18n({
  legacy: false,
  locale: initialLocale,
  fallbackLocale: 'en',
  messages: { en, nl },
})

watch(
  i18n.global.locale,
  (locale, previousLocale) => {
    document.documentElement.lang = locale
    // Only a language change is remembered; automatic detection isn't a manual choice.
    if (previousLocale === undefined) return
    try {
      localStorage.setItem('site-language', locale)
    } catch {
      // Storage may be blocked; the selection still works for this visit.
    }
  },
  { immediate: true },
)

export default i18n
