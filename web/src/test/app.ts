import { render, type RenderResult } from '@testing-library/vue';
import { createPinia, setActivePinia, type Pinia } from 'pinia';
import { defineComponent } from 'vue';
import { createMemoryHistory, type Router } from 'vue-router';
import { configureApi, type MeResponse } from '@/api';
import App from '@/App.vue';
import { installErrorReporting } from '@/app/errors/errorReporting';
import type { Feature } from '@/app/features/feature';
import { FEATURES } from '@/app/features/registry';
import { createAppRouter } from '@/app/router';
import { createSessionEvents } from '@/app/sessionEvents';
import { LANGUAGE_STORAGE_KEY, useLanguageStore } from '@/app/stores/language';
import { useNoticeStore } from '@/app/stores/notices';
import { useSessionStore } from '@/app/stores/session';
import { useStartupStore } from '@/app/stores/startup';
import { resetConfirmation } from '@/shared/composables/confirmation';
import { clearBookedNotices } from '@/shared/booking/confirmation';
import { clearPageNotices } from '@/shared/composables/pageNotices';
import { resetColorScheme, useColorScheme } from '@/shared/composables/useColorScheme';
import {
  DEFAULT_CURRENCY, DEFAULT_TIME_ZONE, DEFAULT_WEEK_START, setInstallationCurrency, setInstallationTimeZone,
  setInstallationWeekStart,
} from '@/shared/format';
import { appI18n, BUILT_IN_TEXTS, clearMissingKeys, FALLBACK_LANGUAGE } from '@/shared/i18n';
import { installUiKit } from '@/shared/ui';
import { FakeServer, TEST_ORIGIN } from './fakeServer';

export interface AppOptions {
  /** Signed in at start (a session cookie of an earlier visit); `null` = signed out. */
  user?: MeResponse | null;
  features?: readonly Feature[];
  /** Language chosen in this browser before. */
  storedLanguage?: string;
  /** Changes the fake server before the application starts (e.g. failing answers). */
  before?: (server: FakeServer) => void;
}

export interface TestApp {
  server: FakeServer;
  router: Router;
  pinia: Pinia;
  session: ReturnType<typeof useSessionStore>;
  language: ReturnType<typeof useLanguageStore>;
  notices: ReturnType<typeof useNoticeStore>;
  startup: ReturnType<typeof useStartupStore>;
}

/** Fresh browser state, stores, texts and fake server, wired like main.ts. */
export function setUpApp(options: AppOptions = {}): TestApp {
  window.localStorage.clear();
  clearCookies();
  resetI18n();
  resetColorScheme();
  resetConfirmation();
  clearPageNotices();
  clearBookedNotices();
  setInstallationTimeZone(DEFAULT_TIME_ZONE);
  setInstallationCurrency(DEFAULT_CURRENCY);
  setInstallationWeekStart(DEFAULT_WEEK_START);
  const pinia = createPinia();
  setActivePinia(pinia);
  const server = new FakeServer();
  server.user = options.user ?? null;
  server.issueCsrfCookie();
  options.before?.(server);
  if (options.storedLanguage !== undefined) {
    window.localStorage.setItem(LANGUAGE_STORAGE_KEY, options.storedLanguage);
  }
  useColorScheme(); // as main.ts: the browser's choice applies from the start
  const session = useSessionStore(pinia);
  const language = useLanguageStore(pinia);
  const notices = useNoticeStore(pinia);
  const startup = useStartupStore(pinia);
  const router = createAppRouter({
    session, startup, features: options.features ?? FEATURES, history: createMemoryHistory(),
  });
  configureApi({
    language: () => language.current,
    events: createSessionEvents(session, router),
    fetch: server.fetch,
    origin: TEST_ORIGIN,
  });
  return { server, router, pinia, session, language, notices, startup };
}

/** Renders the whole application at a path, after the first navigation (session restore, texts) has finished. */
export async function renderApp(path: string, options: AppOptions = {}): Promise<TestApp & { view: RenderResult }> {
  stopErrorReporting();
  const app = setUpApp(options);
  const reporting = { install: (vueApp: Parameters<typeof installUiKit>[0]) => {
    removeErrorReporting = installErrorReporting(vueApp, app.notices);
  } };
  const view = render(App, {
    // Real transitions: overlays (menus) report opening and closing from their transition hooks.
    global: { plugins: [app.pinia, appI18n, app.router, { install: installUiKit }, reporting], stubs: { transition: false } },
  });
  await app.router.push(path);
  await settle();
  return { ...app, view };
}

let removeErrorReporting: (() => void) | undefined;

/** Removes the global error listener of the last rendered app (called before each render and by the test setup). */
export function stopErrorReporting(): void {
  removeErrorReporting?.();
  removeErrorReporting = undefined;
}

/** Lets pending promises, lazy route components and re-renders finish. */
export async function settle(): Promise<void> {
  for (let round = 0; round < 5; round += 1) {
    await new Promise((resolve) => setTimeout(resolve, 0));
  }
}

export function resetI18n(): void {
  for (const locale of appI18n.global.availableLocales) {
    appI18n.global.setLocaleMessage(locale, { ...BUILT_IN_TEXTS[locale] });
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

/** Runs a composable in the setup of a component with the application's texts (`useText`), e.g. `useForm`. */
export function withSetup<T>(composable: () => T): T {
  let result: T | undefined;
  render(defineComponent({
    setup() {
      result = composable();
      return () => null;
    },
  }), { global: { plugins: [appI18n] } });
  return result as T;
}
