// Count visible reading time, rather than time spent in a background tab.
export function trackVisibleRead(
  onRead,
  {
    document: page = document,
    now = () => performance.now(),
    setTimer = setTimeout,
    clearTimer = clearTimeout,
    delay = 10000,
  } = {},
) {
  let remaining = delay
  let started
  let timer
  let finished = false
  function update() {
    clearTimer(timer)
    if (started !== undefined) remaining -= Math.max(0, now() - started)
    started = undefined
    if (finished || page.hidden) return
    if (remaining <= 0) {
      finished = true
      onRead()
      return
    }
    started = now()
    timer = setTimer(update, remaining)
  }
  page.addEventListener('visibilitychange', update)
  update()
  return () => {
    finished = true
    clearTimer(timer)
    page.removeEventListener('visibilitychange', update)
  }
}

let fallbackSession
export function readSession() {
  fallbackSession ??= crypto.randomUUID()
  try {
    const stored = sessionStorage.getItem('read-session')
    if (
      stored &&
      /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(stored)
    )
      return stored
    sessionStorage.setItem('read-session', fallbackSession)
  } catch {
    // Reading still works when browser storage is unavailable.
  }
  return fallbackSession
}
