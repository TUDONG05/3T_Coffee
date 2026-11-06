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
        // Use the gateway by default; a local identity service can be selected in .env.local.
        '/api': env.API_PROXY_TARGET || 'http://localhost:8080',
      },
    },
  }
})
