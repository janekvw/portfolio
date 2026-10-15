// Fixed positioning uses the layout viewport. Mobile browser chrome can move
// the visible viewport down without changing the header's bounding rectangle.
export function trackHeaderViewport(element, viewport) {
  if (!viewport) return () => {}

  function update() {
    const top = Number.isFinite(viewport.offsetTop) ? Math.max(0, viewport.offsetTop) : 0
    element.style.setProperty('--header-viewport-top', `${top}px`)
    if (Number.isFinite(viewport.height) && viewport.height > 0) {
      element.style.setProperty('--header-viewport-height', `${viewport.height}px`)
    } else {
      element.style.removeProperty('--header-viewport-height')
    }
  }

  update()
  viewport.addEventListener('scroll', update, { passive: true })
  viewport.addEventListener('resize', update, { passive: true })

  return () => {
    viewport.removeEventListener('scroll', update)
    viewport.removeEventListener('resize', update)
    element.style.removeProperty('--header-viewport-top')
    element.style.removeProperty('--header-viewport-height')
  }
}
