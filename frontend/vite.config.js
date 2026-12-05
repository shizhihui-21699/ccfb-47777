import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

// 开发期：5173 端口，/api 代理到 Spring Boot（默认 8080，可用 VITE_API_TARGET 覆盖）。
// 生产：npm run build 产出 dist/，由 Spring Boot 直接作为静态资源托管（见 application.yml）。
export default defineConfig({
  plugins: [vue()],
  server: {
    port: 5173,
    strictPort: false,
    proxy: {
      '/api': {
        target: process.env.VITE_API_TARGET || 'http://localhost:8080',
        changeOrigin: true
      }
    }
  },
  build: {
    outDir: 'dist',
    chunkSizeWarningLimit: 1200
  }
})
