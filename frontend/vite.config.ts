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
        // `vite preview` uses the same rule; the end-to-end tests point it at their own gateway.
        target: process.env.API_PROXY_TARGET ?? 'http://localhost:8080',
        changeOrigin: true,
        // Live notifications. The gateway then sees its own origin, as it does behind Nginx.
        ws: true,
        rewriteWsOrigin: true,
      },
    },
  },
  test: {
    include: ['src/**/*.test.{ts,tsx}'], // e2e/ holds the browser tests, which Playwright runs
    environment: 'jsdom',
    globals: false,
    setupFiles: ['./src/test/setup.ts'],
    css: false,
    // Route tests render the whole app shell in jsdom; on a busy 4-core machine (or a shared CI
    // runner) that can exceed the 5 s default. Assertions are unchanged — only the time budget.
    // Longer than one wait for an element (src/test/setup.ts), so that a failure says which element was missing.
    testTimeout: 60_000,
  },
})
