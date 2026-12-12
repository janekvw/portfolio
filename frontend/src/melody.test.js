import assert from 'node:assert/strict'
import test from 'node:test'
import {
  createMelody,
  decodeMelody,
  encodeMelody,
  firstMelody,
  isEmpty,
  MAX_TEMPO,
  MIN_TEMPO,
  NOTES,
  randomMelody,
  ROWS,
  STEPS,
} from './melody.js'
import { planSteps, stepSeconds } from './melody-player.js'
import { song, tempoAt } from './wolf-run-music.js'

test('a melody survives the trip through a link', () => {
  for (const melody of [
    firstMelody(),
    createMelody([], { tempo: MAX_TEMPO, wave: 'sawtooth' }),
    createMelody(Array(ROWS).fill('x'.repeat(STEPS)), { tempo: MIN_TEMPO, wave: 'triangle' }),
    ...Array.from({ length: 30 }, () => randomMelody()),
  ]) {
    const text = encodeMelody(melody)
    assert.match(text, /^[\w-]{34}$/)
    assert.deepEqual(decodeMelody(text), melody)
  }
})

test('a link made today keeps its meaning', () => {
  const melody = createMelody(['x...............', '.x'], { tempo: 120, wave: 'triangle' })
  assert.equal(encodeMelody(melody), 'AXgBAQACAAAAAAAAAAAAAAAAAAAAAAAAAA')
})

test('refuses text that is not a melody', () => {
  const good = encodeMelody(firstMelody())
  const bytes = (...values) =>
    btoa(String.fromCharCode(...values, ...new Array(22).fill(0))).replaceAll('=', '')
  for (const text of [undefined, null, '', ['a'], '%%%', good.slice(1), `${good}AAAA`, 'A'])
    assert.equal(decodeMelody(text), null, String(text))
  assert.ok(decodeMelody(bytes(1, 120, 0)))
  assert.equal(decodeMelody(bytes(2, 120, 0)), null)
  assert.equal(decodeMelody(bytes(1, 20, 0)), null)
  assert.equal(decodeMelody(bytes(1, 120, 3)), null)
})

test('a surprise always has a melody and a beat', () => {
  for (let i = 0; i < 200; i++) {
    const { cells, tempo } = randomMelody()
    const notes = cells.slice(0, NOTES.length).flat().filter(Boolean).length
    assert.ok(notes >= 2 && notes <= 16, `${notes} notes`)
    assert.ok(cells.slice(NOTES.length).every((row) => row.length === STEPS && row.includes(true)))
    assert.ok(tempo >= MIN_TEMPO && tempo <= MAX_TEMPO)
  }
  assert.equal(isEmpty(createMelody()), true)
  assert.equal(isEmpty(firstMelody()), false)
})

test('the game music has a full bar everywhere and speeds up with the wolf', () => {
  for (const { cells, bass } of song) {
    assert.equal(bass.length, STEPS)
    assert.ok(bass.every((frequency) => frequency >= 0))
    assert.ok(cells.length === ROWS && cells.every((row) => row.length === STEPS))
    assert.ok(cells.slice(0, NOTES.length).flat().filter(Boolean).length >= 6)
  }
  assert.equal(tempoAt(220), 150)
  assert.equal(tempoAt(460), 195)
})

test('steps are planned on an even beat, however late the timer is', () => {
  const seconds = stepSeconds(120)
  assert.equal(seconds, 0.25)
  let next = { step: 14, time: 10 }
  const times = []
  for (const until of [10.1, 10.12, 10.9, 11.3]) {
    const result = planSteps(next, until, seconds)
    times.push(...result.planned)
    next = result.next
  }
  assert.deepEqual(times, [
    { step: 14, time: 10 },
    { step: 15, time: 10.25 },
    { step: 0, time: 10.5 },
    { step: 1, time: 10.75 },
    { step: 2, time: 11 },
    { step: 3, time: 11.25 },
  ])
})
