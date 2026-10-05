import { watch } from 'vue'
import i18n from './i18n'
import { createRouter, createWebHistory } from 'vue-router'
import HomeView from './views/HomeView.vue'
import { adminSession } from './admin-api'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/admin/login',
      name: 'admin-login',
      component: () => import('./views/AdminLoginView.vue'),
      meta: { title: 'admin.loginTitle', admin: true },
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
    { path: '/', name: 'home', component: HomeView, meta: { title: 'titles.home' } },
    {
      path: '/about',
      name: 'about',
      component: () => import('./views/AboutView.vue'),
      meta: { title: 'titles.about' },
    },
    {
      path: '/projects',
      name: 'projects',
      component: () => import('./views/ProjectsView.vue'),
      meta: { title: 'titles.projects' },
    },
    {
      path: '/contact',
      name: 'contact',
      component: () => import('./views/ContactView.vue'),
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
      component: () => import('./views/JournalView.vue'),
      meta: { title: 'journal.pageTitle' },
    },
    {
      path: '/journal/:slug',
      name: 'journal-entry',
      component: () => import('./views/JournalEntryView.vue'),
      meta: { title: 'journal.pageTitle' },
    },
    {
      path: '/:pathMatch(.*)*',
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

router.beforeEach(async (to) => {
  if (!to.meta.requiresAdmin) return
  try {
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
