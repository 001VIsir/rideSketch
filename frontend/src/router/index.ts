import { createRouter, createWebHistory } from 'vue-router'
import MapPage from '../views/MapPage.vue'

export default createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/:pane(map|patterns|library|login|register)', component: MapPage },
    { path: '/:pathMatch(.*)*', redirect: '/map' },
  ],
})
