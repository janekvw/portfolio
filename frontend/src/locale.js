const supportedLocales = ['en', 'nl']

export function resolveLocale(savedLocale, browserLanguages = []) {
  if (supportedLocales.includes(savedLocale)) return savedLocale

  for (const language of browserLanguages) {
    const locale = language?.toLowerCase().split('-')[0]
    if (supportedLocales.includes(locale)) return locale
  }

  return 'en'
}
