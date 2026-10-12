export function publicationTime(value, now = Date.now()) {
  const date = new Date(value)
  return Number.isFinite(date.getTime()) && date.getTime() > now ? date.toISOString() : null
}
