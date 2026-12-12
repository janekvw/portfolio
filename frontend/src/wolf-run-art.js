// Draws Wolf Run: a wolf running through a forest from night to day and back. The rules are
// in wolf-run.js; nothing here changes the outcome of a run.
import { WOLF_X } from './wolf-run.js'
import { WOLF_SIZE, wolfFrames } from './wolf-sprite.js'

export const VIEW_HEIGHT = 150
const GROUND = 126

const COLORS = {
  K: '#0c0a1c',
  D: '#4b4f8a',
  M: '#7d84c6',
  L: '#b4bae8',
  W: '#eef0ff',
  T: '#e0607e',
  R: '#d8475f',
  C: '#f0d3a6',
  O: '#c98a52',
  B: '#9a6236',
  b: '#6b4023',
  G: '#b9b4cf',
  g: '#8a849f',
  Y: '#ffd84d',
  E: '#6cc177',
}

export const pictures = {
  mushrooms: [
    '....KKKK......',
    '..KKRRRRKK....',
    '.KRRWWRRRRK...',
    'KRRRWWRRRWRK..',
    'KWRRRRRRRRRK..',
    'KKKKKKKKKKKKK.',
    '..KCCCCKKRRRK.',
    '..KCCCCKRWRRRK',
    '..KCCCCKKKKKKK',
    '..KCCCCK.KCCK.',
    '..KCCCCK.KCCK.',
    '..KKKKKK.KKKK.',
  ],
  rock: [
    '......KKKKK.......',
    '....KKWWWWGKK.....',
    '...KWWWGGGGGGK....',
    '..KWWGGGGGGGGGK...',
    '..KWGGGGGGGGGGGK..',
    '.KWWGGGGGGGGGGgK..',
    '.KWGGGGGGgGGGGggK.',
    '.KWGGGGGgGGGGGggK.',
    'KWWGGGGGGGGGGgggK.',
    'KWGGGGEGGGGGggggKK',
    'KGGGEEEEGGGgggggEK',
    'KGGEEEEEEgggggEEEK',
    'KKKKKKKKKKKKKKKKKK',
  ],
  log: [
    '....KKKKKKKKKKKKKKKKKKKK..',
    '..KKCCKBBBBEEEEBBBBBBBBBK.',
    '.KCCOOCKBBEEEBBBBBBBBBBBBK',
    '.KCOOOCKBBBBBBBBBbbbBBBBBK',
    'KCOOCOOCKBBBBBBBBBBBBBBBBK',
    'KCOCCCOCKBBbbbbBBBBBBBBbbK',
    'KCOCCCOCKBBBBBBBBBBBBBBBBK',
    'KCOOCOOCKBBBBBBBBbbbbBBBBK',
    '.KCOOOCKbBBBBBBBBBBBBBBBbK',
    '.KCCOOCKbbbbbbbbbbbbbbbbbK',
    '..KKCCKbbbbbbbbbbbbbbbbbK.',
    '....KKKKKKKKKKKKKKKKKKKK..',
  ],
  stump: [
    '...K.....K....',
    '..KCK...KCK...',
    '..KCCK.KCCK...',
    '..KCOCKCOCK...',
    '..KBOOCOOBK...',
    '..KBBBBBBbK...',
    '..KBBbBBBbK...',
    '..KBBbBBBbK.K.',
    '..KBBBBBBbKKEK',
    '..KBBBBbBbKBK.',
    '..KBBBBbBbBK..',
    '..KBBBBBBbK...',
    '..KBbBBBBbK...',
    '..KBbBBBBbK...',
    '..KBBBBBBbK...',
    '..KBBBbBBbK...',
    '..KBBBbBBbK...',
    '..KBBBBBBbK...',
    '..KEBBBBBbK...',
    '..KEEBBBBbEK..',
    '.KEEBBbBBbEK..',
    '.KBBBBbBBbbK..',
    'KBBBBBBBBbbbK.',
    'KKKKKKKKKKKKK.',
  ],
  owl: [
    'KK................KK',
    'KOKK............KKOK',
    '.KOOKK..KKKK..KKOOK.',
    '.KOOOOKKOOOOKKOOOOK.',
    '..KOOOOKOOOOKOOOOK..',
    '...KKOOOOOOOOOOKK...',
    '.....KYYKOOKYYK.....',
    '.....KYKKCCKKYK.....',
    '.....KOOOCCOOOK.....',
    '......KCCCCCCK......',
    '......KOCCCCOK......',
    '.......KOOOOK.......',
    '........KYYK........',
    '.........KK.........',
  ],
  owlDown: [
    '....................',
    '........KKKK........',
    '......KKOOOOKK......',
    '.....KOOOOOOOOK.....',
    '....KOKYYKKYYKOK....',
    '..KKOOKYKCCKYKOOKK..',
    '.KOOOOOOOCCOOOOOOOK.',
    'KOOOOOKCCCCCCKOOOOOK',
    'KOOKKK.KCCCCK.KKKOOK',
    'KKK....KOOOOK....KKK',
    '.......KKYYKK.......',
    '.........KK.........',
    '....................',
    '....................',
  ],
  bone: ['.KK....KK.', 'KWWKKKKWWK', 'KWWWWWWWWK', '.KWWWWWWK.', 'KWWKKKKWWK', '.KK....KK.'],
}
// In the order of OBSTACLES in wolf-run.js.
const kinds = ['mushrooms', 'rock', 'log', 'stump', 'owl']

// Each picture is drawn once and then copied, instead of pixel by pixel every frame.
const cache = new Map()
function sprite(name) {
  if (!cache.has(name)) {
    const rows = pictures[name] ?? wolfFrames[name]
    const canvas = document.createElement('canvas')
    canvas.width = rows[0].length
    canvas.height = rows.length
    const context = canvas.getContext('2d')
    rows.forEach((row, y) =>
      [...row].forEach((letter, x) => {
        if (letter === '.') return
        context.fillStyle = COLORS[letter]
        context.fillRect(x, y, 1, 1)
      }),
    )
    cache.set(name, canvas)
  }
  return cache.get(name)
}

// Sky from top to horizon, then hills, far trees, near trees, earth and grass.
const times = [
  ['#16122e', '#241d4d', '#3d3179', '#2c245c', '#211a48', '#191338', '#2b2148', '#4f9a63'],
  ['#51519c', '#a0709f', '#f3a978', '#6d5590', '#4b4077', '#352c5c', '#4a3550', '#5fae6b'],
  ['#6fa6e0', '#9cc9ee', '#d5ecf5', '#8fb3c9', '#5f9a8b', '#3f7a66', '#6b4a3a', '#6cc177'],
  ['#3a2a66', '#8a4577', '#e8795a', '#58346a', '#3e2757', '#2b1d45', '#3d2745', '#57a066'],
]
const LASTS = 400
const FADES = 60
const channels = (hex) => [1, 3, 5].map((at) => Number.parseInt(hex.slice(at, at + 2), 16))
function colorsAt(score) {
  const now = times[Math.floor(score / LASTS) % times.length]
  const left = LASTS - (score % LASTS)
  if (left > FADES) return now
  const later = times[(Math.floor(score / LASTS) + 1) % times.length]
  // In eight steps, so the sky changes like an old console's palette.
  const part = Math.ceil(((FADES - left) / FADES) * 8) / 8
  return now.map((from, i) => {
    const to = channels(later[i])
    return `rgb(${channels(from).map((value, c) => Math.round(value + (to[c] - value) * part))})`
  })
}

// A number from 0 to 1 that is always the same for the same place in the forest.
const scatter = (n) => {
  const value = Math.sin(n * 127.1) * 43758.5453
  return value - Math.floor(value)
}

function pines(context, width, offset, color, { every, base, size }) {
  context.fillStyle = color
  context.fillRect(0, base, width, GROUND - base)
  for (let n = Math.floor(offset / every) - 1; n * every - offset < width + every; n++) {
    const height = Math.round(size * (0.6 + scatter(n) * 0.6))
    const middle = Math.round(n * every - offset + scatter(n + 0.5) * every * 0.5)
    // Three stacked tiers, each wider than the one above.
    for (let row = 0; row < height; row++) {
      const tier = (row % Math.ceil(height / 3)) + Math.floor((row / height) * 3) * 2
      const half = Math.ceil(tier * 0.55)
      context.fillRect(middle - half, base - height + row, half * 2 + 1, 1)
    }
  }
}

export function drawScene(context, width, run) {
  const score = Math.floor(run.distance / 1000)
  const [top, middle, low, hills, far, near, earth, grass] = colorsAt(score)
  const gone = run.distance / 100
  context.imageSmoothingEnabled = false
  context.fillStyle = top
  context.fillRect(0, 0, width, 50)
  context.fillStyle = middle
  context.fillRect(0, 50, width, 32)
  context.fillStyle = low
  context.fillRect(0, 82, width, GROUND - 82)

  const daytime = Math.floor(score / LASTS) % times.length
  if (daytime !== 2) {
    context.fillStyle = '#eef0ff'
    for (let n = 0; n < 34; n++)
      context.fillRect(Math.floor(scatter(n) * width), Math.floor(scatter(n + 90) * 70), 1, 1)
  }
  // The moon, or the sun by day, is a disc of stacked bars.
  const disc = { x: Math.round(width * 0.74), y: 30, radius: 11 }
  context.fillStyle = daytime === 2 ? '#ffd84d' : '#f4eccf'
  for (let row = -disc.radius; row <= disc.radius; row++) {
    const half = Math.round(Math.sqrt(disc.radius ** 2 - row ** 2))
    context.fillRect(disc.x - half, disc.y + row, half * 2 + 1, 1)
  }

  context.fillStyle = hills
  for (let x = 0; x < width; x += 2) {
    const at = (x + Math.floor(gone * 0.08)) / 46
    const height = Math.round(30 + Math.sin(at) * 9 + Math.sin(at * 2.3) * 5)
    context.fillRect(x, GROUND - height, 2, height)
  }
  pines(context, width, Math.floor(gone * 0.25), far, { every: 17, base: 112, size: 26 })
  pines(context, width, Math.floor(gone * 0.5), near, { every: 31, base: 120, size: 36 })

  context.fillStyle = earth
  context.fillRect(0, GROUND, width, VIEW_HEIGHT - GROUND)
  context.fillStyle = grass
  context.fillRect(0, GROUND, width, 3)
  const start = Math.floor(gone)
  for (let n = Math.floor(start / 9); n * 9 - start < width; n++) {
    const x = n * 9 - start
    if (scatter(n) < 0.5) context.fillRect(x, GROUND - 1 - Math.floor(scatter(n + 7) * 2), 1, 3)
    context.fillRect(x, GROUND + 3, 2 + Math.floor(scatter(n + 3) * 4), 1)
  }
  context.fillStyle = '#0c0a1c55'
  for (let n = Math.floor(start / 23); n * 23 - start < width; n++)
    context.fillRect(n * 23 - start, GROUND + 8 + Math.floor(scatter(n) * 11), 3, 1)

  for (const { x, y } of run.bones) {
    const bob = Math.floor(run.tick / 14) % 2
    const picture = sprite('bone')
    place(picture, x, y + bob * 100)
  }
  for (const { kind, x } of run.obstacles) {
    const name = kinds[kind]
    if (name === 'owl') place(sprite(Math.floor(run.tick / 8) % 2 ? 'owl' : 'owlDown'), x, 2700)
    else place(sprite(name), x, -100)
  }
  const legs = ['walk1', 'walk0', 'walk2', 'walk0'][Math.floor(run.tick / 4) % 4]
  const frame = run.over ? 'pant0' : run.tick === 0 ? 'sit' : run.y > 0 ? 'walk1' : legs
  context.drawImage(sprite(frame), WOLF_X / 100, GROUND + 1 - WOLF_SIZE - Math.round(run.y / 100))

  function place(picture, x, y) {
    context.drawImage(
      picture,
      Math.round((x - run.distance) / 100),
      GROUND - picture.height - Math.round(y / 100),
    )
  }
}
