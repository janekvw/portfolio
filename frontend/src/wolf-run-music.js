// The tune of Wolf Run, written for it: a minor melody over a galloping bass. It plays on
// the melody maker's instruments.
import { createMelody, NOTES } from './melody.js'
import { createPlayer } from './melody-player.js'

const ROOTS = { A: 110, F: 87.31, C: 130.81, G: 98 }
const BEAT = { hat: '.x.x.x.x.x.x.x.x', snare: '..x...x...x...x.', kick: 'x...x...x...x...' }

// One pattern is two bars: 16 melody notes ("-" is a rest) and a bass root for each bar.
function pattern(lead, roots) {
  const notes = lead.split(' ')
  const rows = NOTES.map(({ name }) => notes.map((note) => (note === name ? 'x' : '.')).join(''))
  const bass = [...roots].flatMap((root) => {
    const low = ROOTS[root]
    return [low, 0, low, low * 2, 0, low, low * 2, 0]
  })
  return { ...createMelody([...rows, BEAT.hat, BEAT.snare, BEAT.kick]), bass }
}

const first = [
  pattern('A4 - C5 D5 - C5 A4 - C5 - A4 G4 - A4 - -', 'AF'),
  pattern('G4 - E4 G4 - A4 G4 - D4 - E4 G4 - - - -', 'CG'),
  pattern('A4 - C5 D5 - E5 D5 - C5 - D5 C5 - A4 - -', 'AF'),
  pattern('G4 - A4 C5 - D5 C5 - A4 - G4 - A4 - - -', 'GA'),
]
const second = [
  pattern('C5 A4 - C5 A4 - C5 - G4 E4 - G4 E4 - G4 -', 'FC'),
  pattern('D5 - G4 D5 - G4 D5 - C5 - A4 - E4 - - -', 'GA'),
]
export const song = [...first, ...first, ...second, ...second]

// From a trot to a sprint, together with the wolf (its speed runs from 220 to 460).
export const tempoAt = (speed) => Math.round(150 + ((speed - 220) / 240) * 45)

// `speed` gives the wolf's speed at this moment. Softer than the jumps and bones.
export function createGameMusic(speed) {
  return createPlayer((loop) => ({ ...song[loop % song.length], tempo: tempoAt(speed()) }), {
    volume: 0.28,
  })
}
