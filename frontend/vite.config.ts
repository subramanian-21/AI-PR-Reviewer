import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// Standalone SPA: it talks to the API at VITE_API_URL (see src/config.ts) and is hosted on its own.
export default defineConfig({
  plugins: [react()],
  server: { port: 5173 },
  preview: { port: 5173 },
});
