import { test } from 'node:test'
import assert from 'node:assert/strict'
import { resolveLocale } from './locale.js'

test('a saved language choice takes priority over browser preferences', () => {
  assert.equal(resolveLocale('en', ['nl-NL']), 'en')
  assert.equal(resolveLocale('nl', ['en-US']), 'nl')
})

test('Dutch browser locales select Dutch, including Belgium and regional variants', () => {
  for (const language of ['nl', 'nl-NL', 'nl-BE', 'NL-nl']) {
    assert.equal(resolveLocale(null, [language]), 'nl')
  }
})

test('the first supported browser preference wins', () => {
  assert.equal(resolveLocale(null, ['en-GB', 'nl-NL']), 'en')
  assert.equal(resolveLocale(null, ['nl-NL', 'en-US']), 'nl')
  assert.equal(resolveLocale(null, ['fr-FR', 'nl-BE', 'en-US']), 'nl')
})

test('unsupported or unavailable browser languages fall back to English', () => {
  assert.equal(resolveLocale(null, ['de-DE', 'fr-FR']), 'en')
  assert.equal(resolveLocale(null, []), 'en')
  assert.equal(resolveLocale(null, [undefined]), 'en')
})

test('invalid saved preferences do not prevent browser detection', () => {
  assert.equal(resolveLocale('de', ['nl-NL']), 'nl')
})
