import test from 'node:test'
import assert from 'node:assert/strict'
import { trackVisibleRead } from './read-tracking.js'

function clock(hidden = false) {
  let time = 0
  let next = 0
  const timers = new Map()
  const listeners = new Set()
  const page = {
    hidden,
    addEventListener: (_, fn) => listeners.add(fn),
    removeEventListener: (_, fn) => listeners.delete(fn),
  }
  return {
    options: {
      document: page,
      now: () => time,
      setTimer: (fn, delay) => {
        const id = ++next
        timers.set(id, { fn, at: time + delay })
        return id
      },
      clearTimer: (id) => timers.delete(id),
    },
    visibility(hidden) {
      page.hidden = hidden
      for (const fn of listeners) fn()
    },
    advance(ms) {
      const end = time + ms
      while (true) {
        const due = [...timers]
          .filter(([, value]) => value.at <= end)
          .sort((a, b) => a[1].at - b[1].at)[0]
        if (!due) break
        time = due[1].at
        timers.delete(due[0])
        due[1].fn()
      }
      time = end
    },
    get listeners() {
      return listeners.size
    },
  }
}
test('a read counts once after ten visible seconds', () => {
  const fake = clock()
  let reads = 0
  const stop = trackVisibleRead(() => reads++, fake.options)
  fake.advance(9999)
  assert.equal(reads, 0)
  fake.advance(1)
  assert.equal(reads, 1)
  fake.advance(60000)
  fake.visibility(true)
  fake.visibility(false)
  assert.equal(reads, 1)
  stop()
  assert.equal(fake.listeners, 0)
})
test('time spent in a background tab does not count', () => {
  const fake = clock()
  let reads = 0
  const stop = trackVisibleRead(() => reads++, fake.options)
  fake.advance(4000)
  fake.visibility(true)
  fake.advance(60000)
  assert.equal(reads, 0)
  fake.visibility(false)
  fake.advance(5999)
  assert.equal(reads, 0)
  fake.advance(1)
  assert.equal(reads, 1)
  stop()
})
test('an initially hidden page waits, and navigation cancels tracking', () => {
  const fake = clock(true)
  let reads = 0
  const stop = trackVisibleRead(() => reads++, fake.options)
  fake.advance(20000)
  assert.equal(reads, 0)
  fake.visibility(false)
  fake.advance(9000)
  stop()
  fake.advance(10000)
  assert.equal(reads, 0)
  assert.equal(fake.listeners, 0)
})
