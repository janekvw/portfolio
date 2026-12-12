const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i
const fallbacks = {}

// A random identifier per feature, kept in this browser. The server stores only a digest
// of it. Without storage it lasts for this page load.
export function visitorId(key, storage = globalThis.localStorage) {
  fallbacks[key] ??= crypto.randomUUID()
  try {
    const stored = storage.getItem(key)
    if (stored && uuid.test(stored)) return stored
    storage.setItem(key, fallbacks[key])
  } catch {
    // The feature still works for this page when storage is unavailable.
  }
  return fallbacks[key]
}
