import { createI18n } from 'vue-i18n'
import { watch } from 'vue'
import en from './locales/en.json'
import nl from './locales/nl.json'

let savedLocale
try {
  savedLocale = localStorage.getItem('site-language')
} catch {
  // Storage may be blocked; the selection still works for this visit.
}
const initialLocale = ['en', 'nl'].includes(savedLocale)
  ? savedLocale
  : navigator.language?.toLowerCase().startsWith('nl')
    ? 'nl'
    : 'en'

const i18n = createI18n({
  legacy: false,
  locale: initialLocale,
  fallbackLocale: 'en',
  messages: { en, nl },
})

watch(
  i18n.global.locale,
  (locale) => {
    document.documentElement.lang = locale
    try {
      localStorage.setItem('site-language', locale)
    } catch {
      // Storage may be blocked; the selection still works for this visit.
    }
  },
  { immediate: true },
)

export default i18n
