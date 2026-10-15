import { test } from 'node:test'
import assert from 'node:assert/strict'
import { trackHeaderViewport } from './header-viewport.js'

function fixture() {
  const values = new Map()
  const header = {
    style: {
      setProperty: (name, value) => values.set(name, value),
      removeProperty: (name) => values.delete(name),
    },
  }
  const viewport = new EventTarget()
  viewport.offsetTop = 0
  viewport.height = 851
  return { header, viewport, values }
}

test('scrolling follows the reported mobile viewport offset, then returns to zero', () => {
  const { header, viewport, values } = fixture()
  const stop = trackHeaderViewport(header, viewport)
  assert.equal(values.get('--header-viewport-top'), '0px')
  viewport.offsetTop = 25.683349609375
  viewport.dispatchEvent(new Event('scroll'))
  assert.equal(values.get('--header-viewport-top'), '25.683349609375px')
  viewport.offsetTop = 0
  viewport.dispatchEvent(new Event('scroll'))
  assert.equal(values.get('--header-viewport-top'), '0px')
  stop()
})

test('resize updates offset and menu height for rotation and the onscreen keyboard', () => {
  const { header, viewport, values } = fixture()
  const stop = trackHeaderViewport(header, viewport)
  viewport.height = 390
  viewport.offsetTop = 30
  viewport.dispatchEvent(new Event('resize'))
  assert.equal(values.get('--header-viewport-height'), '390px')
  assert.equal(values.get('--header-viewport-top'), '30px')
  stop()
})

test('negative overscroll does not pull the header above the visible screen', () => {
  const { header, viewport, values } = fixture()
  viewport.offsetTop = -0.316650390625
  const stop = trackHeaderViewport(header, viewport)
  assert.equal(values.get('--header-viewport-top'), '0px')
  stop()
})

test('unmount removes both listeners and viewport styles', () => {
  const { header, viewport, values } = fixture()
  const stop = trackHeaderViewport(header, viewport)
  stop()
  viewport.offsetTop = 80
  viewport.dispatchEvent(new Event('scroll'))
  viewport.dispatchEvent(new Event('resize'))
  assert.equal(values.size, 0)
})

test('browsers without VisualViewport retain CSS positioning', () => {
  const { header, values } = fixture()
  const stop = trackHeaderViewport(header, undefined)
  stop()
  assert.equal(values.size, 0)
})
