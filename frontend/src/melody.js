// A melody is a small grid that fits in a link, so sharing one needs no server.
export const STEPS = 16
export const MIN_TEMPO = 80
export const MAX_TEMPO = 220

// From high to low, as the grid shows them. A pentatonic scale: any notes sound good together.
export const NOTES = [
  { name: 'E5', frequency: 659.26 },
  { name: 'D5', frequency: 587.33 },
  { name: 'C5', frequency: 523.25 },
  { name: 'A4', frequency: 440 },
  { name: 'G4', frequency: 392 },
  { name: 'E4', frequency: 329.63 },
  { name: 'D4', frequency: 293.66 },
  { name: 'C4', frequency: 261.63 },
]
export const DRUMS = ['hat', 'snare', 'kick']
export const ROWS = NOTES.length + DRUMS.length
export const WAVES = ['square', 'triangle', 'sawtooth']

// Links keep these orders and this version: change them and old links play something else.
const VERSION = 1
const HEADER = 3
const LENGTH = HEADER + (ROWS * STEPS) / 8

export function createMelody(rows = [], { tempo = 140, wave = 'square' } = {}) {
  return {
    tempo,
    wave,
    // "x" is a note, anything else a rest.
    cells: Array.from({ length: ROWS }, (_, row) =>
      Array.from({ length: STEPS }, (_, step) => rows[row]?.[step] === 'x'),
    ),
  }
}

export const firstMelody = () =>
  createMelody([
    '................',
    '................',
    '........x.......',
    '....x.....x.....',
    '...x..x....x....',
    '..x.........x...',
    '.............x..',
    'x..............x',
    '.x.x.x.x.x.x.x.x',
    '....x.......x.x.',
    'x..x....x.x.....',
  ])

export const isEmpty = ({ cells }) => !cells.some((row) => row.includes(true))

// Melody to link text: a version, the tempo and the sound, then one bit per cell.
export function encodeMelody({ tempo, wave, cells }) {
  const bytes = new Uint8Array(LENGTH)
  bytes.set([VERSION, tempo, WAVES.indexOf(wave)])
  cells.flat().forEach((on, cell) => {
    if (on) bytes[HEADER + (cell >> 3)] |= 1 << (cell & 7)
  })
  return btoa(String.fromCharCode(...bytes))
    .replaceAll('+', '-')
    .replaceAll('/', '_')
    .replaceAll('=', '')
}

// The melody in a link, or null when the text is not one: anybody can edit a link.
export function decodeMelody(text) {
  if (typeof text !== 'string' || !/^[\w-]{1,64}$/.test(text)) return null
  let bytes
  try {
    bytes = Uint8Array.from(atob(text.replaceAll('-', '+').replaceAll('_', '/')), (letter) =>
      letter.charCodeAt(0),
    )
  } catch {
    return null
  }
  const [version, tempo, wave] = bytes
  if (bytes.length !== LENGTH || version !== VERSION || !WAVES[wave]) return null
  if (tempo < MIN_TEMPO || tempo > MAX_TEMPO) return null
  const melody = createMelody([], { tempo, wave: WAVES[wave] })
  melody.cells.forEach((row, y) =>
    row.forEach((_, step) => {
      const cell = y * STEPS + step
      row[step] = Boolean(bytes[HEADER + (cell >> 3)] & (1 << (cell & 7)))
    }),
  )
  return melody
}

const beats = [
  { kick: 'x...x...x...x...', snare: '....x.......x...', hat: '..x...x...x...x.' },
  { kick: 'x..x....x..x....', snare: '....x.......x..x', hat: 'x.x.x.x.x.x.x.x.' },
  { kick: 'x.....x.x.......', snare: '....x.......x...', hat: '.x.x.x.x.x.x.x.x' },
]

// A surprise that still sounds like a tune: it moves in small steps, rests now and then,
// and its second half repeats the first with another ending.
export function randomMelody(random = Math.random) {
  const pick = (list) => list[Math.floor(random() * list.length)]
  const melody = createMelody([], {
    tempo: 110 + Math.floor(random() * 7) * 10,
    wave: pick(WAVES),
  })
  let row = 2 + Math.floor(random() * 4)
  for (let step = 0; step < STEPS / 2; step++) {
    if (step > 0 && random() < 0.3) continue
    melody.cells[row][step] = true
    if (step < 6) melody.cells[row][step + 8] = true
    row = Math.min(NOTES.length - 1, Math.max(0, row + pick([-2, -1, -1, 1, 1, 2])))
  }
  // End on the lowest note, where the scale comes to rest.
  melody.cells[NOTES.length - 1][14] = true
  const beat = pick(beats)
  DRUMS.forEach((drum, index) => {
    melody.cells[NOTES.length + index] = Array.from(beat[drum], (letter) => letter === 'x')
  })
  return melody
}
