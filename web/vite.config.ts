import { fileURLToPath, URL } from 'node:url';
import vue from '@vitejs/plugin-vue';
import { defineConfig } from 'vitest/config';
import { apiOperationModules } from './tools/apiOperationModules.ts';
import { readBuiltInTexts } from './tools/builtInTexts.ts';

/** Backend the dev server forwards /api to; override with GROCMAN_BACKEND_URL. */
const DEFAULT_BACKEND_URL = 'http://localhost:8080';
const backendUrl = process.env.GROCMAN_BACKEND_URL ?? DEFAULT_BACKEND_URL;

/** Q-QA-2 (web): at least 90 % of the lines; excluded are only the generated client, the entry point and the route table. */
const MINIMUM_LINE_COVERAGE = 90;
/** The backend's shipped texts: the source of the texts built into the bundle (shared/i18n/builtInTexts.ts). */
const TEXT_DIRECTORY = fileURLToPath(new URL('../backend/src/main/resources/i18n', import.meta.url));

export default defineConfig({
  plugins: [vue(), apiOperationModules()],
  resolve: {
    alias: [
      { find: '@', replacement: fileURLToPath(new URL('./src', import.meta.url)) },
      // D20: the runtime build has no message compiler of its own; texts go through shared/i18n/plainText.
      { find: /^vue-i18n$/, replacement: 'vue-i18n/dist/vue-i18n.runtime.esm-bundler.js' },
    ],
  },
  define: {
    __VUE_I18N_FULL_INSTALL__: true,
    __VUE_I18N_LEGACY_API__: false,
    __INTLIFY_PROD_DEVTOOLS__: false,
    __INTLIFY_JIT_COMPILATION__: false,
    __INTLIFY_DROP_MESSAGE_COMPILER__: true,
    __BUILT_IN_TEXTS__: JSON.stringify(readBuiltInTexts(TEXT_DIRECTORY)),
  },
  server: {
    proxy: {
      '/api': { target: backendUrl, changeOrigin: false },
    },
  },
  build: {
    outDir: 'dist',
    emptyOutDir: true,
  },
  test: {
    environment: 'jsdom',
    globals: false,
    setupFiles: ['src/test/setup.ts'],
    include: ['src/**/*.spec.ts', 'eslint/**/*.spec.ts', 'tools/**/*.spec.ts', 'scripts/**/*.spec.mjs'],
    // CLAUDE.md: tests run in Europe/Berlin to catch time-zone dependencies.
    env: { TZ: 'Europe/Berlin' },
    // The machine is shared with other builds: the first render of a file (and ESLint's start) can take seconds.
    testTimeout: 30_000,
    // Its modules name each other without file extension, which only the bundler understands.
    server: { deps: { inline: ['@zxing/library'] } },
    restoreMocks: true,
    unstubGlobals: true,
    coverage: {
      provider: 'v8',
      include: ['src/**/*.{ts,vue}'],
      exclude: [
        'src/api/generated/**',
        'src/main.ts',
        'src/app/router/routes.ts',
        'src/**/*.spec.ts',
        'src/test/**',
        'src/**/*.d.ts',
      ],
      reporter: ['text-summary', 'text', 'html'],
      thresholds: { lines: MINIMUM_LINE_COVERAGE },
    },
  },
});
