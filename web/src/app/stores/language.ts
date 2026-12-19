import { defineStore } from 'pinia';
import { computed, ref } from 'vue';
import { api, callConditional, call, type LanguageResponse } from '@/api';
import { appI18n, BUILT_IN_TEXTS, builtInLanguage, FALLBACK_LANGUAGE, type Texts } from '@/shared/i18n';

/** The language chosen in this browser before sign-in (W00.3); signed in, the user's language wins. */
export const LANGUAGE_STORAGE_KEY = 'grocman.language';
const WEB_SCOPE = 'web';
/** Upper page size of the API: all active languages in one request. */
const ALL_LANGUAGES = 500;

/**
 * The language stored at the signed-in user (GET /me), if any. L2: `null` is accepted although the contract has the
 * property only optional: the server still sends `"language": null`; a backend package removes null properties from
 * responses (absent, never null), and then this tolerance can go.
 */
export interface UserLanguage {
  language?: string | null;
}

interface CachedTexts {
  entityTag: string;
  texts: Texts;
}

/** Switches to a language whose texts are already loaded (see {@link prepare}). */
export type LanguageSwitch = () => void;

/** The built-in language at start (before the server answered): the browser's stored choice or its languages. */
function initialLanguage(): string {
  return builtInLanguage([window.localStorage.getItem(LANGUAGE_STORAGE_KEY), ...window.navigator.languages],
    FALLBACK_LANGUAGE);
}

/**
 * Languages and texts (Q-I18N-3, W00.3): which languages exist, which one is shown, and its texts loaded from the
 * server with conditional requests. Anonymous callers get only the sign-in texts, so the texts are cached per language
 * and sign-in state. The built-in texts (shared/i18n/builtInTexts.ts) stay underneath the server's.
 */
export const useLanguageStore = defineStore('language', () => {
  const languages = ref<LanguageResponse[]>([]);
  const current = ref(initialLanguage());
  const signedIn = ref(false);
  const cache = new Map<string, CachedTexts>();
  appI18n.global.locale.value = current.value;

  const defaultLanguage = computed(
    () => languages.value.find((language) => language.defaultLanguage)?.code ?? FALLBACK_LANGUAGE);

  function isActive(code: string | null | undefined): code is string {
    return code !== undefined && code !== null && languages.value.some((language) => language.code === code);
  }

  async function loadLanguages(): Promise<void> {
    const page = await call(api.languages({ query: { size: ALL_LANGUAGES, sort: ['code,asc'] } }));
    languages.value = page.content;
  }

  async function fetchTexts(code: string, withSignIn: boolean): Promise<Texts> {
    const cacheKey = `${code}|${withSignIn}`;
    const cached = cache.get(cacheKey);
    const headers = cached === undefined ? {} : { 'If-None-Match': cached.entityTag };
    const result = await callConditional(api.texts({ path: { locale: code }, query: { scope: WEB_SCOPE }, headers }));
    if (result.data === undefined && cached !== undefined) {
      return cached.texts;
    }
    const texts = result.data ?? {};
    const entityTag = result.response.headers.get('ETag');
    if (entityTag !== null) {
      cache.set(cacheKey, { entityTag, texts });
    }
    return texts;
  }

  /** Switches every text, number and date format to the language at once. */
  function apply(code: string, texts: Texts, withSignIn: boolean): void {
    appI18n.global.setLocaleMessage(code, { ...(BUILT_IN_TEXTS[code] ?? BUILT_IN_TEXTS[FALLBACK_LANGUAGE]), ...texts });
    appI18n.global.locale.value = code;
    current.value = code;
    signedIn.value = withSignIn;
    document.documentElement.lang = code;
  }

  async function show(code: string, withSignIn: boolean): Promise<void> {
    apply(code, await fetchTexts(code, withSignIn), withSignIn);
  }

  /**
   * At start, after {@link loadLanguages}: the user's language, else the one chosen in this browser, else the server's
   * default (W00.3).
   */
  async function start(user: UserLanguage | null): Promise<void> {
    const stored = window.localStorage.getItem(LANGUAGE_STORAGE_KEY);
    const code = [user?.language, stored].find(isActive) ?? defaultLanguage.value;
    await show(code, user !== null);
  }

  /** After sign-in: the user's own language if set, otherwise the current one; now with all texts. */
  async function adoptUser(user: UserLanguage): Promise<void> {
    await show(isActive(user.language) ? user.language : current.value, true);
  }

  /** After sign-out or an expired session: only the sign-in texts remain. */
  async function forgetUser(): Promise<void> {
    await show(current.value, false);
  }

  /**
   * F2: loads the texts of a language the user picked, without showing them yet. The returned switch shows them and
   * remembers the choice in this browser; nothing changes when loading fails.
   */
  async function prepare(code: string): Promise<LanguageSwitch> {
    const withSignIn = signedIn.value;
    const texts = await fetchTexts(code, withSignIn);
    return () => {
      apply(code, texts, withSignIn);
      window.localStorage.setItem(LANGUAGE_STORAGE_KEY, code);
    };
  }

  return { languages, current, adoptUser, forgetUser, loadLanguages, prepare, start };
});
