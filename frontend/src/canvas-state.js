export const SIZE = 64

// The server stores a color as its position in this list, so never reorder it.
// `name` is a translation key: canvas.colors.*
export const PALETTE = [
  { name: 'ink', hex: '#1b1640' },
  { name: 'purple', hex: '#4d4291' },
  { name: 'lavender', hex: '#7d72bf' },
  { name: 'grey', hex: '#a39fb5' },
  { name: 'white', hex: '#ffffff' },
  { name: 'red', hex: '#b8324f' },
  { name: 'pink', hex: '#e88aa8' },
  { name: 'orange', hex: '#e8871e' },
  { name: 'yellow', hex: '#ffd84d' },
  { name: 'green', hex: '#2c7a3a' },
  { name: 'lime', hex: '#6cc177' },
  { name: 'blue', hex: '#2f6fb5' },
  { name: 'sky', hex: '#86d0ea' },
  { name: 'brown', hex: '#6e3b1f' },
  { name: 'fur', hex: '#b9794a' },
  { name: 'sand', hex: '#ecca9c' },
]

const index = (x, y) => y * SIZE + x

const decode = (text) =>
  Array.from(text, (cell) => (cell === '.' ? null : Number.parseInt(cell, 16)))

// The picture in this browser. Pixels arrive live while the whole picture may still be
// loading, and messages can overtake each other: the highest id on a cell wins.
export function createPicture() {
  let cells = new Array(SIZE * SIZE).fill(null)
  const newest = new Map()
  let sinceLoad = []

  function put({ id, x, y, color }) {
    const cell = index(x, y)
    if ((newest.get(cell) ?? 0) >= id) return false
    newest.set(cell, id)
    cells[cell] = color
    return true
  }
  return {
    colorAt: (x, y) => cells[index(x, y)],
    // Call when a load starts: pixels from then on may be missing from its answer.
    beginLoad() {
      sinceLoad = []
    },
    // One character per cell, row by row: a hexadecimal color, or a dot when empty.
    load(text) {
      if (text.length !== cells.length) throw new Error('Unexpected canvas size')
      cells = decode(text)
      for (const pixel of sinceLoad) cells[index(pixel.x, pixel.y)] = pixel.color
    },
    // True when the pixel changed the picture.
    apply(pixel) {
      const changed = put(pixel)
      if (changed) sinceLoad.push(pixel)
      return changed
    },
  }
}

// The drawing as a film. Every step is one number, cell * 16 + color, as the server sends it.
export function createReplay({ start, steps }) {
  const first = decode(start)
  let cells = [...first]
  let shown = 0
  return {
    total: steps.length,
    colorAt: (x, y) => cells[index(x, y)],
    // Shows the picture after this many pixels. Only going back starts over.
    seek(count) {
      if (count < shown) {
        cells = [...first]
        shown = 0
      }
      for (; shown < Math.min(count, steps.length); shown++)
        cells[steps[shown] >> 4] = steps[shown] & 15
    },
  }
}

// How long a replay runs: quick for a few pixels, and never a long sit for thousands.
export const replayDuration = (total) => Math.min(20_000, Math.max(1500, total * 60))

// Paints a whole picture; an empty cell shows the paper behind the canvas.
export function paint(canvas, colorAt) {
  const context = canvas?.getContext('2d')
  if (!context) return
  context.clearRect(0, 0, SIZE, SIZE)
  for (let y = 0; y < SIZE; y++)
    for (let x = 0; x < SIZE; x++) {
      const color = colorAt(x, y)
      if (color === null) continue
      context.fillStyle = PALETTE[color].hex
      context.fillRect(x, y, 1, 1)
    }
}

// The cell under a pointer, for a canvas of any size on the screen.
export function cellAt(clientX, clientY, box) {
  const cell = (offset, length) =>
    Math.min(SIZE - 1, Math.max(0, Math.floor((offset / length) * SIZE)))
  return { x: cell(clientX - box.left, box.width), y: cell(clientY - box.top, box.height) }
}

export function clock(seconds) {
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`
}
