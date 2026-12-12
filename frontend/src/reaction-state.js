import { visitorId } from './visitor-id.js'

// Keeps a visitor's own reactions marked across visits.
export function reactionVisitor(storage = globalThis.localStorage) {
  return visitorId('reaction-visitor', storage)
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
