import { watch } from 'vue'
import i18n from './i18n'
import { createRouter, createWebHistory } from 'vue-router'
import HomeView from './views/HomeView.vue'
import AboutView from './views/AboutView.vue'
import ProjectsView from './views/ProjectsView.vue'
import ContactView from './views/ContactView.vue'
import ProjectView from './views/ProjectView.vue'
import NotFoundView from './views/NotFoundView.vue'
import { adminSession } from './admin-api'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/admin/login', name: 'admin-login', component: () => import('./views/AdminLoginView.vue'), meta: { title: 'admin.loginTitle', admin: true } },
    { path: '/admin', name: 'admin-projects', component: () => import('./views/AdminProjectsView.vue'), meta: { title: 'admin.panelTitle', admin: true, requiresAdmin: true } },
    { path: '/', name: 'home', component: HomeView, meta: { title: 'titles.home' } },
    { path: '/about', name: 'about', component: AboutView, meta: { title: 'titles.about' } },
    { path: '/projects', name: 'projects', component: ProjectsView, meta: { title: 'titles.projects' } },
    { path: '/contact', name: 'contact', component: ContactView, meta: { title: 'titles.contact' } },
    { path: '/projects/:id', name: 'project', component: ProjectView, meta: { title: 'titles.project' } },
    { path: '/:pathMatch(.*)*', component: NotFoundView, meta: { title: 'titles.notFound' } },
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
    if (!await adminSession()) return { name: 'admin-login' }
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
