const supportedLocales = ['en', 'nl']

export function initialLocale() {
  let savedLocale
  try {
    savedLocale = localStorage.getItem('site-language')
  } catch {
    // Language detection also works when browser storage is unavailable.
  }
  return resolveLocale(
    savedLocale,
    navigator.languages?.length ? navigator.languages : [navigator.language],
  )
}

export function resolveLocale(savedLocale, browserLanguages = []) {
  if (supportedLocales.includes(savedLocale)) return savedLocale

  for (const language of browserLanguages) {
    const locale = language?.toLowerCase().split('-')[0]
    if (supportedLocales.includes(locale)) return locale
  }

  return 'en'
}
