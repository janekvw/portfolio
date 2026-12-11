import { createApp } from 'vue'
import App from './App.vue'
import router from './router'
import i18n from './i18n'
import './bulma.scss'
import '@fontsource/pixelify-sans/400.css'
import '@fontsource/pixelify-sans/500.css'
import '@fontsource/pixelify-sans/600.css'
import '@fontsource/pixelify-sans/700.css'
import './style.css'
import './retro.css'
import './print.css'
import { trackDaypart } from './daypart'
import { installClickSounds } from './sound'
import { trackQuests } from './quests'

trackDaypart()
installClickSounds()
trackQuests(router)
createApp(App).use(i18n).use(router).mount('#app')
