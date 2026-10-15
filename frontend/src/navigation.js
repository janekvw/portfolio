import { reactive } from 'vue'
import { isNavigationFailure, NavigationFailureType } from 'vue-router'

// Start before lazy route components and async guards resolve, not after the URL changes.
export function trackNavigation(router) {
  const state = reactive({ pending: false, error: false })
  let activeRoute

  router.beforeEach((to) => {
    activeRoute = to
    state.pending = true
    state.error = false
  })
  router.afterEach((to, from, failure) => {
    if (to !== activeRoute && !isNavigationFailure(failure, NavigationFailureType.duplicated))
      return
    activeRoute = undefined
    state.pending = false
  })
  router.onError((error, to) => {
    if (to !== activeRoute) return
    activeRoute = undefined
    state.pending = false
    state.error = true
    console.error('Page navigation failed', error)
  })
  return state
}

export function navigateFromHeader(event, navigate, closeMenu, status) {
  // Preserve native new-tab/window and modified-click behavior.
  if (
    event.defaultPrevented ||
    event.metaKey ||
    event.ctrlKey ||
    event.shiftKey ||
    event.altKey ||
    (event.button !== undefined && event.button !== 0)
  )
    return
  if (status.pending) {
    event.preventDefault()
    return
  }
  closeMenu()
  return navigate(event)
}
