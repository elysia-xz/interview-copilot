import { createRouter, createWebHashHistory, type RouteRecordRaw } from 'vue-router'

/** 路由（基线 §5）：hash 模式，六个页面，未知路径回到首页。 */
const routes: RouteRecordRaw[] = [
  {
    path: '/',
    name: 'chat',
    component: () => import('../views/ChatView.vue'),
    meta: { layout: 'main', title: '问答' },
  },
  {
    path: '/history',
    name: 'history',
    component: () => import('../views/HistoryView.vue'),
    meta: { layout: 'main', title: '历史' },
  },
  {
    path: '/profile',
    name: 'profile',
    component: () => import('../views/ProfileView.vue'),
    meta: { layout: 'main', title: '个人资料' },
  },
  {
    path: '/providers',
    name: 'providers',
    component: () => import('../views/ProvidersView.vue'),
    meta: { layout: 'main', title: '供应商' },
  },
  {
    path: '/settings',
    name: 'settings',
    component: () => import('../views/SettingsView.vue'),
    meta: { layout: 'main', title: '设置' },
  },
  {
    path: '/about',
    name: 'about',
    component: () => import('../views/AboutView.vue'),
    meta: { layout: 'main', title: '关于' },
  },
  {
    path: '/floating',
    name: 'floating',
    component: () => import('../views/FloatingView.vue'),
    meta: { layout: 'floating', title: '悬浮窗' },
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/',
  },
]

export const router = createRouter({
  history: createWebHashHistory(),
  routes,
})

export default router
