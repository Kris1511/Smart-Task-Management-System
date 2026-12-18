/// <reference types="vitest/config" />
import tailwindcss from '@tailwindcss/vite'
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react(), tailwindcss()],
  server: {
    port: 5173,
    strictPort: true,
    proxy: {
      // During development the React app calls /api/* on its own origin;
      // Vite forwards those requests to the backend / API Gateway.
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
  test: {
    environment: 'jsdom',
    globals: false,
    setupFiles: ['./src/test/setup.ts'],
    css: false,
    // Route tests render the whole app shell in jsdom; on a busy 4-core machine (or a shared CI
    // runner) that can exceed the 5 s default. Assertions are unchanged — only the time budget.
    testTimeout: 15_000,
  },
})
