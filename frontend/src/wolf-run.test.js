import assert from 'node:assert/strict'
import { readFileSync, writeFileSync } from 'node:fs'
import test from 'node:test'
import { createRun, MAX_TICKS, OBSTACLES, replayRun, WOLF_X } from './wolf-run.js'

const fixtures = new URL('./wolf-run.fixtures.json', import.meta.url)

// A simple player: jumps just before an obstacle on the ground and runs under owls.
// `slip` makes it forget every so many jumps, so runs end at different moments.
function play(seed, { slip = Infinity, until = MAX_TICKS } = {}) {
  const run = createRun(seed)
  const toggles = []
  let held = false
  let jumps = 0
  let skipped
  while (!run.over && run.tick < until) {
    const front = run.distance + WOLF_X + 2000
    const ahead = run.obstacles.find(({ kind, x }) => x + OBSTACLES[kind].right > front - 1500)
    const ground = ahead && OBSTACLES[ahead.kind].bottom === 0
    const near = ground && ahead.x + OBSTACLES[ahead.kind].left - front < run.speed * 11
    let want = held && run.velocity > 0
    if (run.y === 0 && near && ahead !== skipped) {
      want = true
      if (!held && ++jumps % slip === 0) {
        skipped = ahead
        want = false
      }
    }
    if (want !== held) {
      held = want
      toggles.push(run.tick)
    }
    run.step(held)
  }
  return { run, toggles }
}

const recorded = () =>
  [1, 42, -7, 2_147_483_647, -2_147_483_648, 123_456_789].flatMap((seed, i) =>
    [[], play(seed, { slip: 3 + i * 4 }).toggles, play(seed, { slip: 60 }).toggles].map(
      (toggles) => {
        const { score, tick } = replayRun(seed, toggles)
        return { seed, toggles, score, ticks: tick }
      },
    ),
  )

// After changing the rules on purpose (here and in WolfRun.java):
// UPDATE_FIXTURES=1 node --test src/wolf-run.test.js
if (process.env.UPDATE_FIXTURES) writeFileSync(fixtures, JSON.stringify(recorded()))

test('recorded runs still end with the same score, like on the server', () => {
  const runs = JSON.parse(readFileSync(fixtures, 'utf8'))
  assert.ok(runs.length >= 18)
  for (const { seed, toggles, score, ticks } of runs) {
    const run = replayRun(seed, toggles)
    assert.deepEqual([run.score, run.tick], [score, ticks], `seed ${seed}`)
  }
})

test('without jumping the first obstacle ends the run', () => {
  const run = replayRun(5, [])
  assert.ok(run.tick > 120 && run.tick < 240, `ended after ${run.tick} ticks`)
})

test('every course can be survived for at least three minutes', () => {
  for (let seed = 1; seed <= 40; seed++) {
    const { run } = play(seed, { until: 3 * 60 * 60 })
    assert.equal(run.over, false, `seed ${seed} ended after ${run.tick} ticks`)
  }
})

test('holding the button jumps higher than a tap', () => {
  const height = (heldTicks) => {
    const run = createRun(1)
    let highest = 0
    for (let tick = 0; tick < 60; tick++) {
      run.step(tick < heldTicks)
      highest = Math.max(highest, run.y)
    }
    return highest
  }
  assert.ok(height(4) > 2500 && height(4) < 4000, `${height(4)}`)
  assert.ok(height(40) > 5000, `${height(40)}`)
})

test('a press just before landing jumps again, holding does not', () => {
  const jumps = (pressed) => {
    const run = createRun(1)
    let count = 0
    for (let tick = 0; tick < 60; tick++) {
      const before = run.velocity
      run.step(pressed(tick))
      if (before <= 0 && run.velocity > 0) count++
    }
    return count
  }
  assert.equal(
    jumps(() => true),
    1,
  )
  const landing = (() => {
    const run = createRun(1)
    run.step(true)
    while (run.y > 0) run.step(false)
    return run.tick
  })()
  assert.equal(
    jumps((tick) => tick === 0 || tick === landing - 4),
    2,
  )
})
