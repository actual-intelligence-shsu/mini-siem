import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  // Vite's built-in proxy lets React call /api without a separate CORS setup.
  server: {
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
})
