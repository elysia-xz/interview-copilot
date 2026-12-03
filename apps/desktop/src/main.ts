import { createPinia } from 'pinia'
import { createApp } from 'vue'

import App from './App.vue'
import router from './router'

// 样式顺序：主题变量 → Tailwind（含自写 reset）；Element Plus 组件样式由
// unplugin-vue-components 按需注入，故不在此全量引入。
import './styles/element-theme.css'
import './styles/tailwind.css'

import { createVueErrorHandler, installGlobalErrorHandlers } from './composables/useErrorHandler'

const app = createApp(App)

// TASK-036：全局兜底——未捕获异常与未处理 Promise rejection 统一提示，避免白屏
app.config.errorHandler = createVueErrorHandler()
installGlobalErrorHandlers()

app.use(createPinia())
app.use(router)
app.mount('#app')
