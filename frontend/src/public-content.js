// Only the initial document request is shared. Later visits fetch fresh content;
// this is not a content cache that can hide newly published CMS changes.
let initialRequest

export function journalListUrl(page, search = '') {
  const term = search.trim()
  return `/api/journal?page=${page}&size=6${term ? `&q=${encodeURIComponent(term)}` : ''}`
}

export function initialContentUrl(pathname, search = '') {
  if (pathname === '/' || pathname === '/projects') return '/api/projects'
  if (pathname === '/journal') {
    const raw = new URLSearchParams(search).getAll('page').join(',') || '0'
    const page = /^\d+$/.test(raw) ? Number(raw) : 0
    const terms = new URLSearchParams(search).getAll('q')
    return journalListUrl(page, terms.length === 1 ? terms[0] : '')
  }
  const match = /^\/(projects|journal)\/([^/]+)$/.exec(pathname)
  if (!match) return
  try {
    return `/api/${match[1]}/${encodeURIComponent(decodeURIComponent(match[2]))}`
  } catch {
    // Let the router handle malformed URLs.
  }
}

export function preloadPublicContent(pathname, search, locale) {
  initialRequest = undefined
  const url = initialContentUrl(pathname, search)
  if (!url) return
  const promise = fetch(url, {
    headers: { 'Accept-Language': locale },
    signal: AbortSignal.timeout(10000),
  })
  // A visitor may leave before a view consumes the speculative request.
  void promise.catch(() => {})
  initialRequest = { url, locale, promise, started: Date.now() }
}

export function fetchPublicContent(url, options) {
  const pending = initialRequest
  // Discard the one-shot preload on the first content request, even if the user
  // changed language or navigated elsewhere before the initial view mounted.
  initialRequest = undefined
  if (
    pending?.url === url &&
    pending.locale === new Headers(options.headers).get('Accept-Language') &&
    Date.now() - pending.started < 10000 &&
    !options.signal?.aborted
  )
    return pending.promise
  return fetch(url, options)
}
