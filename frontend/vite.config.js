import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  server: {
    port: 5173,
    strictPort: true,
    warmup: {
      // Prepare common public modules before the first browser request.
      clientFiles: [
        './src/main.js',
        './src/preload-content.js',
        './src/views/{Home,About,Projects,Project,Contact,Journal,JournalEntry}View.vue',
      ],
    },
    proxy: {
      '/api': 'http://localhost:8080',
      // Keep the browser's address, so the links in these files point to this server.
      '/robots.txt': { target: 'http://localhost:8080', changeOrigin: false },
      '/sitemap.xml': { target: 'http://localhost:8080', changeOrigin: false },
    },
  },
})
