import { createApp } from 'vue'
import { createRouter, createWebHashHistory } from 'vue-router'
import '@fontsource-variable/manrope/index.css'
import '@fontsource-variable/jetbrains-mono/index.css'
import './style.css'
import './collection.css'
import App from './App.vue'

try {
  if (localStorage.getItem('codelens-theme') === 'dark') document.documentElement.classList.add('dark')
} catch { /* The theme can still be changed without storage. */ }

const history = () => import('./views/HistoryView.vue')
const manage = () => import('./views/ManageView.vue')
const router = createRouter({
  history: createWebHashHistory(),
  scrollBehavior: (_, __, saved) => saved ?? { top: 0 },
  routes: [
    { path: '/', redirect: '/problems' },
    { path: '/problems', component: () => import('./views/ProblemList.vue') },
    { path: '/problems/new', component: manage, meta: { role: 'TEACHER' } },
    { path: '/problems/:id/edit', component: manage, meta: { role: 'TEACHER' } },
    { path: '/problems/:id', component: () => import('./views/WorkspaceView.vue'), meta: { role: 'STUDENT' } },
    { path: '/submissions', component: history },
    { path: '/evaluations', component: history },
    { path: '/evaluations/:id', component: () => import('./views/ReportView.vue') },
    { path: '/model-settings', component: () => import('./views/ModelSettingsView.vue'), meta: { role: 'TEACHER' } },
    { path: '/standards', component: () => import('./views/StandardsView.vue') },
    { path: '/:pathMatch(.*)*', redirect: '/problems' },
  ],
})
createApp(App).use(router).mount('#app')
