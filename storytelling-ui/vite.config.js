import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import path from 'path'

// https://vitejs.dev/config/
export default defineConfig(({ mode }) => ({
  base: '/',
  plugins: [vue()],
  optimizeDeps: {
    include: ['vue-i18n']
  },
  resolve: {
    alias: {
      '@': path.resolve(__dirname, 'src')
    }
  },
  server: {
    port: 3000,
    proxy: process.env.VITE_ACCEPTANCE === 'true' ? {
      '/api': {target: process.env.VITE_GATEWAY_URL || 'http://127.0.0.1:18100', ws: true, changeOrigin: true}
    } : {
      '/api/conference': {
        target: loadEnv(mode, process.cwd(), '').VITE_API_PROXY_TARGET || 'http://127.0.0.1:8085',
        ws: true, changeOrigin: true
      },
      '/api/report/api': {
        target: loadEnv(mode, process.cwd(), '').VITE_REPORT_PROXY_TARGET || 'http://127.0.0.1:8084',
        changeOrigin: true,
        rewrite: path => path.replace(/^\/api/, '')
      },
      '/api': {
        target: loadEnv(mode, process.cwd(), '').VITE_API_PROXY_TARGET || 'http://127.0.0.1:8085',
        changeOrigin: true,
        rewrite: path => path.replace(/^\/api/, '')
      },
      '/admin': {
        target: 'http://localhost:8080',
        changeOrigin: true
      },
      '/workflow': {
        target: 'http://localhost:8080',
        changeOrigin: true
      }
    }
  },
  build: {
    assetsDir: 'assets',
    rollupOptions: {
      input: path.resolve(__dirname, 'index.html'),
      output: {
        manualChunks: undefined
      }
    }
  }
}))
