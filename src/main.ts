import { createApp } from 'vue'
import App from './App.vue'
import router from './router'
import { useTripStore } from './stores/tripStore'
import './styles/global.css'
import './styles/functional.css'

const app = createApp(App).use(router)
await useTripStore().initialize()
app.mount('#app')
