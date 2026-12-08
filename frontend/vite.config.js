import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

export default defineConfig({
  plugins: [vue()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url))
    }
  },
  server: {
    port: 5173,
    strictPort: true,
    watch: {
      // 编辑器/工具的原子写入临时目录会让 watcher 报 EBUSY，直接忽略
      ignored: ['**/*.tmpdir/**', '**/.*.tmpdir/**']
    },
    proxy: {
      // 前端所有 /api 请求转发到 Spring Boot，避免开发期跨域
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true
      }
    }
  }
})
