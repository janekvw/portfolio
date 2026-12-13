import { test } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { shortDescription } from './page-meta.js'

// The web server answers 404 for addresses the router does not know, so the two lists must agree.
const caddyfile = readFileSync(new URL('../Caddyfile', import.meta.url), 'utf8')
const routerSource = readFileSync(new URL('./router.js', import.meta.url), 'utf8')

const serverPatterns = caddyfile
  .match(/@route path ([^\n]+)/)[1]
  .trim()
  .split(/\s+/)
const routerPaths = [...routerSource.matchAll(/path: '([^']+)'/g)]
  .map((match) => match[1])
  .filter((path) => !path.startsWith('/:pathMatch'))

function servedAsPage(path) {
  return serverPatterns.some((pattern) =>
    pattern.endsWith('/*') ? path.startsWith(pattern.slice(0, -1)) : path === pattern,
  )
}

test('every address of the router is served as a page', () => {
  for (const path of routerPaths) {
    const example = path.replace(/:\w+/g, 'example')
    assert.ok(servedAsPage(example), `${path} is missing from @route in the Caddyfile`)
  }
})

test('the web server knows no page the router lacks', () => {
  for (const pattern of serverPatterns) {
    const known = pattern.endsWith('/*')
      ? routerPaths.some((path) => path.startsWith(pattern.slice(0, -1)))
      : routerPaths.includes(pattern)
    assert.ok(known, `${pattern} in the Caddyfile has no route in router.js`)
  }
  assert.equal(servedAsPage('/old-page'), false)
})

test('long descriptions end on a whole word', () => {
  assert.equal(shortDescription('  Built   with\ncare. '), 'Built with care.')
  const long = `${'word '.repeat(40)}end`
  const short = shortDescription(long)
  assert.ok(short.length <= 160)
  assert.match(short, /word…$/)
  assert.equal(shortDescription(null), '')
})
