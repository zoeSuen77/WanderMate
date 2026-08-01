import { createRouter, createWebHistory } from 'vue-router'
const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', name: 'home', component: () => import('../views/HomeView.vue'), meta: { title: '首页' } },
    { path: '/trips/new', name: 'create-trip', component: () => import('../views/CreateTripView.vue'), meta: { title: '创建旅行' } },
    { path: '/planner/:id?', name: 'planner', component: () => import('../views/PlannerView.vue'), meta: { title: '地图规划' } },
    { path: '/plans', name: 'plans', component: () => import('../views/PlansView.vue'), meta: { title: '我的计划' } },
    { path: '/trips/:id/today', name: 'trip-today', component: () => import('../views/TodayTripView.vue'), meta: { title: '今日行程' } },
    { path: '/trips/:id', name: 'trip-detail', component: () => import('../views/TripDetailView.vue'), meta: { title: '旅行详情' } },
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
  scrollBehavior: () => ({ top: 0 }),
})

router.afterEach((to) => { document.title = `${String(to.meta.title || 'WanderMate')} · WanderMate` })
export default router
