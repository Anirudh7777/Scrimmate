import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import path from 'node:path'

export default defineConfig({
  plugins: [react()],
  resolve: {
    alias: {
      // Must mirror the "paths" entry in tsconfig.json — TypeScript resolves
      // the alias for type-checking, Vite resolves it for the actual bundle.
      '@': path.resolve(__dirname, './src'),
    },
  },
  build: {
    rollupOptions: {
      output: {
        // Split the heavy, rarely-changing libraries out of the app bundle so
        // a code change doesn't invalidate the user's cached copy of Leaflet.
        manualChunks: {
          'vendor-map': ['leaflet', 'react-leaflet'],
          'vendor-react': ['react', 'react-dom', 'react-router-dom'],
          'vendor-data': ['@tanstack/react-query', 'react-hook-form', 'zod'],
        },
      },
    },
  },
  server: {
    port: 5173,
    proxy: {
      // Dev-only: lets the frontend call /api/* without CORS friction.
      '/api': {
        target: process.env.VITE_API_BASE_URL || 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
})
