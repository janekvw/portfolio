import { test } from 'node:test'
import assert from 'node:assert/strict'
import { daypartFor, trackDaypart } from './daypart.js'

test('hours map to the part of the day at their boundaries', () => {
  const parts = [0, 4, 5, 7, 8, 17, 18, 20, 21, 23].map(daypartFor)
  assert.deepEqual(parts, [
    'night',
    'night',
    'dawn',
    'dawn',
    'day',
    'day',
    'dusk',
    'dusk',
    'night',
    'night',
  ])
})

test('tracking writes the current part on the root element', () => {
  const root = { dataset: {} }
  const stop = trackDaypart(root, () => new Date(2026, 11, 11, 19, 30))
  stop()
  assert.equal(root.dataset.daypart, 'dusk')
})
