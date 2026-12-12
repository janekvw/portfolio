import { watch } from 'vue'
import i18n from './i18n'
import { createRouter, createWebHistory } from 'vue-router'
import { trackNavigation } from './navigation'
import { publicPages } from './public-pages'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/admin/settings',
      name: 'admin-settings',
      component: () => import('./views/AdminSettingsView.vue'),
      meta: { title: 'emailSettings.panelTitle', admin: true, requiresAdmin: true },
    },
    {
      path: '/admin/statistics',
      name: 'admin-statistics',
      component: () => import('./views/AdminStatisticsView.vue'),
      meta: { title: 'analytics.panelTitle', admin: true, requiresAdmin: true },
    },
    {
      path: '/admin/jobs',
      name: 'admin-jobs',
      component: () => import('./views/AdminJobsView.vue'),
      meta: { title: 'jobs.panelTitle', admin: true, requiresAdmin: true },
    },
    {
      path: '/admin/login',
      name: 'admin-login',
      component: () => import('./views/AdminLoginView.vue'),
      meta: { title: 'admin.loginTitle', admin: true },
    },
    {
      path: '/admin/guestbook',
      name: 'admin-guestbook',
      component: () => import('./views/AdminGuestbookView.vue'),
      meta: { title: 'guestbook.panelTitle', admin: true, requiresAdmin: true },
    },
    {
      path: '/admin/scores',
      name: 'admin-scores',
      component: () => import('./views/AdminScoresView.vue'),
      meta: { title: 'game.panelTitle', admin: true, requiresAdmin: true },
    },
    {
      path: '/admin/canvas',
      name: 'admin-canvas',
      component: () => import('./views/AdminCanvasView.vue'),
      meta: { title: 'canvas.panelTitle', admin: true, requiresAdmin: true },
    },
    {
      path: '/admin',
      name: 'admin-projects',
      component: () => import('./views/AdminProjectsView.vue'),
      meta: { title: 'admin.panelTitle', admin: true, requiresAdmin: true },
    },
    {
      path: '/admin/journal',
      name: 'admin-journal',
      component: () => import('./views/AdminJournalView.vue'),
      meta: { title: 'journal.panelTitle', admin: true, requiresAdmin: true },
    },
    {
      path: '/',
      name: 'home',
      component: () => import('./views/HomeView.vue'),
      meta: { title: 'titles.home' },
    },
    {
      path: '/about',
      name: 'about',
      component: publicPages.about,
      meta: { title: 'titles.about' },
    },
    {
      path: '/projects',
      name: 'projects',
      component: publicPages.projects,
      meta: { title: 'titles.projects' },
    },
    {
      path: '/contact',
      name: 'contact',
      component: publicPages.contact,
      meta: { title: 'titles.contact' },
    },
    {
      path: '/projects/:id',
      name: 'project',
      component: () => import('./views/ProjectView.vue'),
      meta: { title: 'titles.project' },
    },
    {
      path: '/journal',
      name: 'journal',
      component: publicPages.journal,
      meta: { title: 'journal.pageTitle' },
    },
    {
      path: '/journal/:slug',
      name: 'journal-entry',
      component: () => import('./views/JournalEntryView.vue'),
      meta: { title: 'journal.pageTitle' },
    },
    {
      path: '/guestbook',
      name: 'guestbook',
      component: publicPages.guestbook,
      meta: { title: 'guestbook.pageTitle' },
    },
    {
      path: '/arcade',
      name: 'arcade',
      component: publicPages.arcade,
      meta: { title: 'arcade.pageTitle' },
    },
    {
      path: '/arcade/wolf-run',
      name: 'wolf-run',
      component: () => import('./views/WolfRunView.vue'),
      meta: { title: 'game.pageTitle' },
    },
    {
      path: '/arcade/melody-maker',
      name: 'melody',
      component: () => import('./views/MelodyView.vue'),
      meta: { title: 'melody.pageTitle' },
    },
    {
      path: '/canvas',
      name: 'canvas',
      component: publicPages.canvas,
      meta: { title: 'canvas.pageTitle' },
    },
    {
      path: '/:pathMatch(.*)*',
      name: 'not-found',
      component: () => import('./views/NotFoundView.vue'),
      meta: { title: 'titles.notFound' },
    },
  ],
  scrollBehavior(to, from, savedPosition) {
    if (savedPosition) return { ...savedPosition, behavior: 'instant' }
    if (to.hash) {
      const target = document.querySelector(to.hash)
      if (target) {
        return { el: target, top: parseFloat(getComputedStyle(target).scrollMarginTop) || 0 }
      }
    }
    return { top: 0, behavior: 'instant' }
  },
})

export const navigationStatus = trackNavigation(router)

router.beforeEach(async (to) => {
  if (!to.meta.requiresAdmin) return
  try {
    const { adminSession } = await import('./admin-api')
    if (!(await adminSession())) return { name: 'admin-login' }
  } catch {
    // The page handles service failures without redirecting users away from their work.
  }
})

router.afterEach((to) => {
  document.title = i18n.global.t(to.meta.title)
})

watch(i18n.global.locale, () => {
  document.title = i18n.global.t(router.currentRoute.value.meta.title || 'titles.home')
})

export default router
