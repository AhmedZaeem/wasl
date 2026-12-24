import { defineConfig } from 'vitest/config';

export default defineConfig({
  test: {
    environment: 'jsdom',
    environmentOptions: { jsdom: { url: 'https://wasl.example/assets/wasl/index.html' } },
    restoreMocks: true,
    unstubGlobals: true,
  },
});
