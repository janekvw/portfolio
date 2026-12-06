import { test } from 'node:test'
import assert from 'node:assert/strict'
import { reactionVisitor, toggled } from './reaction-state.js'

function memoryStorage(initial = {}) {
  const values = { ...initial }
  return {
    getItem: (key) => values[key] ?? null,
    setItem: (key, value) => {
      values[key] = value
    },
    values,
  }
}

test('reuses a stored visitor and replaces an invalid one', () => {
  const stored = '0b8f5a9e-3c1d-4e2f-9a7b-1c2d3e4f5a6b'
  assert.equal(reactionVisitor(memoryStorage({ 'reaction-visitor': stored })), stored)
  const storage = memoryStorage({ 'reaction-visitor': 'not-a-uuid' })
  const visitor = reactionVisitor(storage)
  assert.notEqual(visitor, 'not-a-uuid')
  assert.equal(storage.values['reaction-visitor'], visitor)
})

test('keeps one visitor for the page when storage fails', () => {
  const broken = {
    getItem() {
      throw new Error('blocked')
    },
  }
  assert.equal(reactionVisitor(broken), reactionVisitor(broken))
})

test('toggling adds and removes the reaction without going below zero', () => {
  const start = { counts: { HEART: 2, STAR: 0 }, mine: [] }
  const added = toggled(start, 'HEART')
  assert.equal(added.active, true)
  assert.deepEqual(added.summary, { counts: { HEART: 3, STAR: 0 }, mine: ['HEART'] })
  const removed = toggled(added.summary, 'HEART')
  assert.equal(removed.active, false)
  assert.deepEqual(removed.summary, { counts: { HEART: 2, STAR: 0 }, mine: [] })
  assert.equal(toggled({ counts: { STAR: 0 }, mine: ['STAR'] }, 'STAR').summary.counts.STAR, 0)
  assert.deepEqual(start, { counts: { HEART: 2, STAR: 0 }, mine: [] })
})
