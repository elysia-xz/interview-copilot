import { createPinia } from 'pinia'
import { createApp } from 'vue'

import App from './App.vue'
import router from './router'

// 样式顺序：主题变量 → Tailwind（含自写 reset）；Element Plus 组件样式由
// unplugin-vue-components 按需注入，故不在此全量引入。
import './styles/element-theme.css'
import './styles/tailwind.css'

const app = createApp(App)

app.use(createPinia())
app.use(router)
app.mount('#app')
