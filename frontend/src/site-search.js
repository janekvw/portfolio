// Search-as-you-type sends a request per pause in typing. A slow answer for "jav" can
// arrive after the answer for "java"; only the latest request may update the screen.
// Each call aborts the previous request and resolves to null when it was superseded.
export function latestRequest() {
  let controller
  return async function run(load) {
    controller?.abort()
    const current = new AbortController()
    controller = current
    try {
      const value = await load(current.signal)
      return current === controller ? { value } : null
    } catch (error) {
      if (current.signal.aborted) return null
      throw error
    }
  }
}

// The "/" shortcut must not steal the key from someone typing in a field.
export function isTypingTarget(target) {
  return Boolean(
    target?.isContentEditable || ['INPUT', 'TEXTAREA', 'SELECT'].includes(target?.tagName),
  )
}

export function resultCount(results) {
  return results ? results.pages.length + results.projects.length + results.journal.length : 0
}

// Lets other parts of the page open the header search, such as the 404 page.
export const OPEN_SEARCH_EVENT = 'site-search:open'
export function openSiteSearch() {
  window.dispatchEvent(new Event(OPEN_SEARCH_EVENT))
}
