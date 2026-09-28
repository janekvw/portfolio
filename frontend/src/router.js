import { createRouter, createWebHistory } from 'vue-router'
import HomeView from './views/HomeView.vue'
import ProjectView from './views/ProjectView.vue'
import NotFoundView from './views/NotFoundView.vue'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', name: 'home', component: HomeView, meta: { title: 'Janek | Developer' } },
    { path: '/projects/:id', name: 'project', component: ProjectView, meta: { title: 'Project | Janek' } },
    { path: '/:pathMatch(.*)*', component: NotFoundView, meta: { title: 'Page not found | Janek' } },
  ],
  scrollBehavior(to, from, savedPosition) {
    if (savedPosition) return savedPosition
    if (to.hash) {
      const target = document.querySelector(to.hash)
      if (target) {
        return { el: target, top: parseFloat(getComputedStyle(target).scrollMarginTop) || 0 }
      }
    }
    return { top: 0 }
  },
})

router.afterEach((to) => {
  document.title = to.meta.title
})

export default router
