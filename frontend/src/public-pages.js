// Share the import functions with the router so a link can warm its page before
// navigation. Dynamic imports still keep unvisited pages out of the initial load.
export const publicPages = {
  about: () => import('./views/AboutView.vue'),
  projects: () => import('./views/ProjectsView.vue'),
  contact: () => import('./views/ContactView.vue'),
  journal: () => import('./views/JournalView.vue'),
  guestbook: () => import('./views/GuestbookView.vue'),
  canvas: () => import('./views/CanvasView.vue'),
  arcade: () => import('./views/ArcadeView.vue'),
}

export function preloadPublicPage(name) {
  // A failed speculative load must not create an unhandled rejection. The
  // actual navigation can retry and will use the router's normal error handling.
  void publicPages[name]?.().catch(() => {})
}
