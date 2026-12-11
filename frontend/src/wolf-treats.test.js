import { test } from 'node:test'
import assert from 'node:assert/strict'
import { BONE, BONES_PER_VISIT, hits, readBones } from './wolf-treats.js'

const storage = (value) => ({ getItem: () => value })

test('a new visit starts with a full bag and keeps what is left', () => {
  assert.equal(readBones(storage(null)), BONES_PER_VISIT)
  assert.equal(readBones(storage('1')), 1)
  assert.equal(readBones(storage('0')), 0)
})

test('nonsense in storage gives a full bag instead of a broken one', () => {
  for (const value of ['-1', '99', 'bones', '']) {
    assert.equal(readBones(storage(value)), BONES_PER_VISIT, value)
  }
  assert.equal(
    readBones({
      getItem: () => {
        throw new Error('blocked')
      },
    }),
    BONES_PER_VISIT,
  )
})

test('a drop counts only inside the wolf', () => {
  const box = { left: 10, right: 50, top: 20, bottom: 60 }
  assert.ok(hits({ x: 10, y: 20 }, box))
  assert.ok(hits({ x: 30, y: 40 }, box))
  assert.ok(!hits({ x: 9, y: 40 }, box))
  assert.ok(!hits({ x: 30, y: 61 }, box))
  assert.ok(!hits(null, box))
  assert.ok(!hits({ x: 30, y: 40 }, null))
})

test('the bone is a symmetric pixel shape', () => {
  assert.ok(BONE.every((row) => row.length === 9))
  assert.deepEqual(BONE, [...BONE].reverse())
  assert.ok(BONE.every((row) => row === [...row].reverse().join('')))
})
