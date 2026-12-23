import { defineConfig, loadEnv } from 'vite'
import react from '@vitejs/plugin-react'

// https://vite.dev/config/
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, '.', '')
  return {
    plugins: [react()],
    server: {
      headers: { 'Cross-Origin-Opener-Policy': 'same-origin-allow-popups' },
      proxy: {
        '/api/chat': {
          target: 'http://localhost:8086',
          changeOrigin: true,
          proxyTimeout: 150000,
          timeout: 150000,
        },
        '/api/admin/chat': {
          target: 'http://localhost:8086',
          changeOrigin: true,
          proxyTimeout: 150000,
          timeout: 150000,
        },
        '/api/knowledge': {
          target: 'http://localhost:8086',
          changeOrigin: true,
        },
        '/api/auth': {
          target: 'http://localhost:8081',
          changeOrigin: true,
        },
        '/api/users': {
          target: 'http://localhost:8081',
          changeOrigin: true,
        },
        '/api/categories': {
          target: 'http://localhost:8082',
          changeOrigin: true,
        },
        '/api/products': {
          target: 'http://localhost:8082',
          changeOrigin: true,
        },
        '/api/reviews': {
          target: 'http://localhost:8082',
          changeOrigin: true,
        },
        '/api/cart': {
          target: 'http://localhost:8083',
          changeOrigin: true,
        },
        '/api/orders': {
          target: 'http://localhost:8084',
          changeOrigin: true,
        },
        '/api/payments': {
          target: 'http://localhost:8085',
          changeOrigin: true,
        },
        // Use the gateway by default; a local identity service can be selected in .env.local.
        '/api': env.API_PROXY_TARGET || 'http://localhost:8080',
      },
    },
  }
})
