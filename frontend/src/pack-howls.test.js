import assert from 'node:assert/strict'
import test from 'node:test'
import { createPack } from './pack-howls.js'

test('own howls are not heard as another wolf', () => {
  const pack = createPack()
  pack.own('mine')
  assert.equal(pack.heard({ id: 'mine', total: 5 }), false)
  assert.equal(pack.heard({ id: 'other', total: 6 }), true)
})
