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
      cells = Array.from(text, (cell) => (cell === '.' ? null : Number.parseInt(cell, 16)))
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

// The cell under a pointer, for a canvas of any size on the screen.
export function cellAt(clientX, clientY, box) {
  const cell = (offset, length) =>
    Math.min(SIZE - 1, Math.max(0, Math.floor((offset / length) * SIZE)))
  return { x: cell(clientX - box.left, box.width), y: cell(clientY - box.top, box.height) }
}

export function clock(seconds) {
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`
}
