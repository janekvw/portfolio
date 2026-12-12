import assert from 'node:assert/strict'
import test from 'node:test'
import {
  cellAt,
  clock,
  createPicture,
  createReplay,
  PALETTE,
  replayDuration,
  SIZE,
} from './canvas-state.js'

const empty = '.'.repeat(SIZE * SIZE)

test('a loaded picture has one character per cell', () => {
  const picture = createPicture()
  picture.load(`.f0${empty.slice(3)}`)
  assert.equal(picture.colorAt(0, 0), null)
  assert.equal(picture.colorAt(1, 0), 15)
  assert.equal(picture.colorAt(2, 0), 0)
  assert.equal(PALETTE.length, 16)
  assert.throws(() => picture.load('..'))
})

test('the newest pixel on a cell wins, also when messages overtake each other', () => {
  const picture = createPicture()
  assert.equal(picture.apply({ id: 8, x: 1, y: 2, color: 5 }), true)
  assert.equal(picture.apply({ id: 7, x: 1, y: 2, color: 3 }), false)
  assert.equal(picture.apply({ id: 8, x: 1, y: 2, color: 5 }), false)
  assert.equal(picture.colorAt(1, 2), 5)
})

test('a pixel that arrives during a load is not lost', () => {
  const picture = createPicture()
  picture.apply({ id: 1, x: 0, y: 0, color: 2 })
  picture.beginLoad()
  picture.apply({ id: 2, x: 5, y: 5, color: 9 })
  // The answer was made before pixel 2, and knows a later color for the first cell.
  picture.load(`4${empty.slice(1)}`)
  assert.equal(picture.colorAt(5, 5), 9)
  assert.equal(picture.colorAt(0, 0), 4)
})

test('a replay shows any moment, forwards and backwards', () => {
  const replay = createReplay({ start: `4${empty.slice(1)}`, steps: [9, 16 + 2, 3] })
  assert.equal(replay.total, 3)
  assert.equal(replay.colorAt(0, 0), 4)
  replay.seek(3)
  assert.equal(replay.colorAt(0, 0), 3)
  assert.equal(replay.colorAt(1, 0), 2)
  replay.seek(1)
  assert.equal(replay.colorAt(0, 0), 9)
  assert.equal(replay.colorAt(1, 0), null)
  replay.seek(0)
  assert.equal(replay.colorAt(0, 0), 4)
})

test('a replay takes between 1.5 and 20 seconds', () => {
  assert.equal(replayDuration(1), 1500)
  assert.equal(replayDuration(100), 6000)
  assert.equal(replayDuration(10_000), 20_000)
})

test('finds the cell under the pointer and stays inside the canvas', () => {
  const box = { left: 10, top: 20, width: 640, height: 640 }
  assert.deepEqual(cellAt(10, 20, box), { x: 0, y: 0 })
  assert.deepEqual(cellAt(135, 339, box), { x: 12, y: 31 })
  assert.deepEqual(cellAt(650, 660, box), { x: 63, y: 63 })
  assert.deepEqual(cellAt(0, 0, box), { x: 0, y: 0 })
})

test('shows the wait as minutes and seconds', () => {
  assert.equal(clock(60), '1:00')
  assert.equal(clock(7), '0:07')
})
