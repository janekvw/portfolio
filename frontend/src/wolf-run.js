// The rules of Wolf Run, without any drawing. The server replays every finished run with
// the same rules (WolfRun.java) and computes the score itself, so a change here needs the
// same change there. wolf-run.fixtures.json checks that both sides still agree.
//
// Everything is a whole number (hundredths of a pixel, 60 ticks a second) and the random
// numbers come from a seed: the same seed and jumps give the same run everywhere.
export const TICKS_PER_SECOND = 60
export const MAX_TICKS = 20 * 60 * TICKS_PER_SECOND
export const WOLF_X = 3000
export const BONE_POINTS = 25

const START_SPEED = 220
const MAX_SPEED = 460
const JUMP = 520
const HOLDING_GRAVITY = 24
const RELEASED_GRAVITY = 60
const FALLING_GRAVITY = 30
// A press just before landing still counts.
const JUMP_BUFFER = 8
const AHEAD = 60_000
const BEHIND = 4000

// The part of each obstacle that hurts, a little smaller than its picture.
export const OBSTACLES = [
  { name: 'mushrooms', left: 200, right: 1200, bottom: 0, top: 1000 },
  { name: 'rock', left: 200, right: 1600, bottom: 0, top: 1100 },
  { name: 'log', left: 200, right: 2400, bottom: 0, top: 1000 },
  { name: 'stump', left: 200, right: 1200, bottom: 0, top: 2100 },
  // Flies over a running wolf; jumping into it is the mistake.
  { name: 'owl', left: 300, right: 1700, bottom: 2900, top: 4000 },
]
const WOLF = { left: 500, right: 2000, top: 1700 }

export function createRun(seed) {
  let random = seed | 0 || 1
  let buffer = 0
  let wasHeld = false
  let spawned = 0
  let nextX = 40_000
  const run = {
    tick: 0,
    distance: 0,
    speed: START_SPEED,
    y: 0,
    velocity: 0,
    obstacles: [],
    bones: [],
    collected: 0,
    over: false,
    get score() {
      return Math.floor(run.distance / 1000) + run.collected * BONE_POINTS
    },
    step,
  }

  // xorshift32: the same 32-bit steps in JavaScript and Java.
  function next(bound) {
    random ^= random << 13
    random ^= random >>> 17
    random ^= random << 5
    return (random >>> 0) % bound
  }

  function spawn() {
    spawned++
    const kinds = spawned < 5 ? 3 : spawned < 10 ? 4 : 5
    run.obstacles.push({ kind: next(kinds), x: nextX })
    // The gap is time to react, so it grows with the speed.
    const gap = run.speed * (65 + next(60))
    if (next(2) === 0)
      run.bones.push({ x: nextX + Math.floor(gap / 2), y: next(2) === 0 ? 600 : 3400 })
    nextX += gap
  }

  function move(held) {
    if (held && !wasHeld) buffer = JUMP_BUFFER
    else if (buffer > 0) buffer--
    wasHeld = held
    if (run.y === 0 && run.velocity === 0 && buffer > 0) {
      run.velocity = JUMP
      buffer = 0
    }
    if (run.y === 0 && run.velocity === 0) return
    run.y += run.velocity
    if (run.velocity <= 0) run.velocity -= FALLING_GRAVITY
    else run.velocity -= held ? HOLDING_GRAVITY : RELEASED_GRAVITY
    if (run.y <= 0) {
      run.y = 0
      run.velocity = 0
    }
  }

  // One sixtieth of a second, with the jump button down or not.
  function step(held) {
    if (run.over) return
    move(held)
    run.distance += run.speed
    run.speed = Math.min(MAX_SPEED, START_SPEED + Math.floor(run.tick / 12))
    while (nextX < run.distance + AHEAD) spawn()
    run.obstacles = run.obstacles.filter(({ x }) => x + BEHIND > run.distance)

    const left = run.distance + WOLF_X + WOLF.left
    const right = run.distance + WOLF_X + WOLF.right
    const top = run.y + WOLF.top
    run.bones = run.bones.filter(({ x, y }) => {
      if (x < right && x + 1000 > left && y < top && y + 600 > run.y) {
        run.collected++
        return false
      }
      return x + BEHIND > run.distance
    })
    const hit = run.obstacles.some(({ kind, x }) => {
      const box = OBSTACLES[kind]
      return x + box.left < right && x + box.right > left && box.bottom < top && box.top > run.y
    })
    run.tick++
    if (hit || run.tick >= MAX_TICKS) run.over = true
  }
  return run
}

// Plays a recorded run: `toggles` are the ticks at which the button went down or up.
export function replayRun(seed, toggles) {
  const run = createRun(seed)
  let held = false
  let index = 0
  while (!run.over) {
    if (toggles[index] === run.tick) {
      held = !held
      index++
    }
    run.step(held)
  }
  return run
}
