const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i
let fallbackVisitor

// A random identifier that keeps a visitor's own reactions marked across visits.
// The server stores only a digest of it. Without storage it lasts for this page load.
export function reactionVisitor(storage = globalThis.localStorage) {
  fallbackVisitor ??= crypto.randomUUID()
  try {
    const stored = storage.getItem('reaction-visitor')
    if (stored && uuid.test(stored)) return stored
    storage.setItem('reaction-visitor', fallbackVisitor)
  } catch {
    // Reactions still work for this page when storage is unavailable.
  }
  return fallbackVisitor
}

// The summary as it will look once the server accepts the change, shown right away.
export function toggled(summary, reaction) {
  const active = !summary.mine.includes(reaction)
  const count = Math.max(0, (summary.counts[reaction] ?? 0) + (active ? 1 : -1))
  return {
    active,
    summary: {
      counts: { ...summary.counts, [reaction]: count },
      mine: active ? [...summary.mine, reaction] : summary.mine.filter((item) => item !== reaction),
    },
  }
}
