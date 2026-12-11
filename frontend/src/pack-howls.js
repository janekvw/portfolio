// "The pack howls along": every visitor's howl counts towards one shared total
// (POST /api/howls), and open home pages hear the howls of others live
// (Server-Sent Events from /api/howls/stream).

// Howls for the HUD toast (HudToast.vue): { kind: 'own', number } or { kind: 'other' }.
export const PACK_EVENT = 'pack:howl'

export function announceHowl(detail) {
  window.dispatchEvent(new CustomEvent(PACK_EVENT, { detail }))
}

export function createPack() {
  const mine = new Set()
  return {
    own(id) {
      mine.add(id)
      // unref (Node only) keeps this timer from holding the unit tests open.
      setTimeout(() => mine.delete(id), 60_000).unref?.()
    },
    // A live event; true when it was another visitor's howl.
    heard({ id }) {
      return !mine.has(id)
    },
  }
}

const pack = createPack()

// Counts a howl; resolves with its number in the pack, or null when it was not counted
// (offline, no backend, or 429 for howling too often: the wolf still howls).
export async function howlToPack() {
  // The browser picks the id, so its own howl is recognised even when the live event
  // arrives before the response.
  const id = globalThis.crypto?.randomUUID?.()
  if (!id) return null
  pack.own(id)
  try {
    const response = await fetch('/api/howls', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ id }),
    })
    return response.ok ? (await response.json()).total : null
  } catch {
    return null
  }
}

// Opens the live stream; onOther runs for each howl from another visitor. Returns a
// function that closes it again.
export function joinPack(onOther) {
  if (typeof EventSource === 'undefined') return () => {}
  const stream = new EventSource('/api/howls/stream')
  stream.addEventListener('howl', (event) => {
    try {
      if (pack.heard(JSON.parse(event.data))) onOther()
    } catch {
      // Ignore a malformed event.
    }
  })
  return () => stream.close()
}
