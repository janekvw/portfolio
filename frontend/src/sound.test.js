import { test } from 'node:test'
import assert from 'node:assert/strict'
import { setSoundEnabled, soundEnabled, soundForClick, tunes } from './sound.js'

function clickable(dataset = {}) {
  const element = { dataset }
  return { closest: () => element }
}

test('clicks pick the named tune, the default, or none', () => {
  assert.equal(soundForClick(clickable()), 'select')
  assert.equal(soundForClick(clickable({ sound: 'confirm' })), 'confirm')
  assert.equal(soundForClick(clickable({ sound: 'none' })), null)
  assert.equal(soundForClick({ closest: () => null }), null)
  assert.equal(soundForClick(null), null)
})

test('sound is on until the visitor turns it off', () => {
  const values = new Map()
  const storage = { getItem: (key) => values.get(key) ?? null, setItem: (k, v) => values.set(k, v) }
  assert.equal(soundEnabled(storage), true)
  setSoundEnabled(false, storage)
  assert.equal(soundEnabled(storage), false)
  setSoundEnabled(true, storage)
  assert.equal(soundEnabled(storage), true)
})

test('every tune is short', () => {
  for (const notes of Object.values(tunes)) {
    const length = notes.reduce((total, [, seconds]) => total + seconds, 0)
    assert.ok(length <= 0.2, `${length}s is too long for a click sound`)
  }
})
