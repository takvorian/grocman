import { render, type RenderResult } from '@testing-library/vue';
import { createPinia, setActivePinia, type Pinia } from 'pinia';
import { createMemoryHistory, type Router } from 'vue-router';
import { configureApi, type MeResponse } from '@/api';
import App from '@/App.vue';
import type { Feature } from '@/app/features/feature';
import { FEATURES } from '@/app/features/registry';
import { createAppRouter } from '@/app/router';
import { createSessionEvents } from '@/app/sessionEvents';
import { LANGUAGE_STORAGE_KEY, useLanguageStore } from '@/app/stores/language';
import { useSessionStore } from '@/app/stores/session';
import { resetColorScheme } from '@/shared/composables/useColorScheme';
import { appI18n, clearMissingKeys, FALLBACK_LANGUAGE } from '@/shared/i18n';
import { installUiKit } from '@/shared/ui';
import { FakeServer, TEST_ORIGIN } from './fakeServer';

export interface AppOptions {
  /** Signed in at start (a session cookie of an earlier visit); `null` = signed out. */
  user?: MeResponse | null;
  features?: readonly Feature[];
  /** Language chosen in this browser before. */
  storedLanguage?: string;
}

export interface TestApp {
  server: FakeServer;
  router: Router;
  pinia: Pinia;
  session: ReturnType<typeof useSessionStore>;
  language: ReturnType<typeof useLanguageStore>;
}

/** Fresh browser state, stores, texts and fake server, wired like main.ts. */
export function setUpApp(options: AppOptions = {}): TestApp {
  window.localStorage.clear();
  clearCookies();
  resetI18n();
  resetColorScheme();
  const pinia = createPinia();
  setActivePinia(pinia);
  const server = new FakeServer();
  server.user = options.user ?? null;
  server.issueCsrfCookie();
  if (options.storedLanguage !== undefined) {
    window.localStorage.setItem(LANGUAGE_STORAGE_KEY, options.storedLanguage);
  }
  const session = useSessionStore(pinia);
  const language = useLanguageStore(pinia);
  const router = createAppRouter({ session, features: options.features ?? FEATURES, history: createMemoryHistory() });
  configureApi({
    language: () => language.current,
    events: createSessionEvents(session, router),
    fetch: server.fetch,
    origin: TEST_ORIGIN,
  });
  return { server, router, pinia, session, language };
}

/** Renders the whole application at a path, after the first navigation (session restore, texts) has finished. */
export async function renderApp(path: string, options: AppOptions = {}): Promise<TestApp & { view: RenderResult }> {
  const app = setUpApp(options);
  const view = render(App, {
    global: { plugins: [app.pinia, appI18n, app.router, { install: installUiKit }] },
  });
  await app.router.push(path);
  await app.router.isReady();
  await settle();
  return { ...app, view };
}

/** Lets pending promises, lazy route components and re-renders finish. */
export async function settle(): Promise<void> {
  for (let round = 0; round < 5; round += 1) {
    await new Promise((resolve) => setTimeout(resolve, 0));
  }
}

export function resetI18n(): void {
  for (const locale of appI18n.global.availableLocales) {
    appI18n.global.setLocaleMessage(locale, {});
  }
  appI18n.global.locale.value = FALLBACK_LANGUAGE;
  clearMissingKeys();
}

export function clearCookies(): void {
  for (const cookie of document.cookie.split(';')) {
    const name = cookie.split('=')[0]?.trim();
    if (name) {
      document.cookie = `${name}=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/`;
    }
  }
}
