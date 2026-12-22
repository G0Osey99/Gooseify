import { svelte } from '@sveltejs/vite-plugin-svelte'
import { fileURLToPath } from 'node:url'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [svelte()],
  clearScreen: false,
  server: {
    port: 1420,
    strictPort: true,
    // Fonts live in the repository's assets folder.
    fs: { allow: [fileURLToPath(new URL('..', import.meta.url))] },
    watch: { ignored: ['**/src-tauri/**'] },
  },
  build: { target: ['es2022', 'safari15', 'chrome105'], assetsInlineLimit: 0 },
})
