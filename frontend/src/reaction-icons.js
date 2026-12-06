// 9x9 pixel icons for reactions; X is a filled pixel. Order matches the API's Reaction enum.
export const reactionIcons = {
  HEART: [
    '.........',
    '.XX...XX.',
    'XXXX.XXXX',
    'XXXXXXXXX',
    'XXXXXXXXX',
    '.XXXXXXX.',
    '..XXXXX..',
    '...XXX...',
    '....X....',
  ],
  STAR: [
    '....X....',
    '....X....',
    '...XXX...',
    'XXXXXXXXX',
    '.XXXXXXX.',
    '..XXXXX..',
    '..XX.XX..',
    '.XX...XX.',
    '.X.....X.',
  ],
  IDEA: [
    '...XXX...',
    '..XXXXX..',
    '.XX.XXXX.',
    '.X.XXXXX.',
    '.XXXXXXX.',
    '..XXXXX..',
    '...XXX...',
    '...XXX...',
    '....X....',
  ],
  PAW: [
    '...X.X...',
    '..XX.XX..',
    'X.XX.XX.X',
    'XX.....XX',
    'XX.XXX.XX',
    '..XXXXX..',
    '.XXXXXXX.',
    '.XXXXXXX.',
    '..XX.XX..',
  ],
}

export const reactionOrder = Object.keys(reactionIcons)

// One SVG path for the whole icon.
export function iconPath(rows) {
  let d = ''
  rows.forEach((row, y) => {
    ;[...row].forEach((pixel, x) => {
      if (pixel === 'X') d += `M${x} ${y}h1v1h-1z`
    })
  })
  return d
}
