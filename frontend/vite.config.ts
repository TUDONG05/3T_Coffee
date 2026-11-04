import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      // REST API của các service đi qua gateway Nginx (compose.dev.yml :8080)
      '/api': 'http://localhost:8080',
    },
  },
})
