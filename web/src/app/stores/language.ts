import { defineStore } from 'pinia';
import { computed, ref } from 'vue';
import { api, callConditional, call, type LanguageResponse } from '@/api';
import { appI18n, FALLBACK_LANGUAGE, type Texts } from '@/shared/i18n';

/** The language chosen in this browser before sign-in (W00.3); signed in, the user's language wins. */
export const LANGUAGE_STORAGE_KEY = 'grocman.language';
const WEB_SCOPE = 'web';
/** Upper page size of the API: all active languages in one request. */
const ALL_LANGUAGES = 500;

/** The language stored at the signed-in user (GET /me), if any. */
export interface UserLanguage {
  language?: string | null;
}

interface CachedTexts {
  entityTag: string;
  texts: Texts;
}

/**
 * Languages and texts (Q-I18N-3, W00.3): which languages exist, which one is shown, and its texts loaded from the
 * server with conditional requests. Anonymous callers get only the sign-in texts, so the texts are cached per language
 * and sign-in state.
 */
export const useLanguageStore = defineStore('language', () => {
  const languages = ref<LanguageResponse[]>([]);
  const current = ref(FALLBACK_LANGUAGE);
  const signedIn = ref(false);
  const cache = new Map<string, CachedTexts>();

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

  /** Loads the texts of a language and switches every text, number and date format to it at once. */
  async function show(code: string, withSignIn: boolean): Promise<void> {
    const texts = await fetchTexts(code, withSignIn);
    appI18n.global.setLocaleMessage(code, texts);
    appI18n.global.locale.value = code;
    current.value = code;
    signedIn.value = withSignIn;
    document.documentElement.lang = code;
  }

  /** At start: the user's language, else the one chosen in this browser, else the server's default (W00.3). */
  async function start(user: UserLanguage | null): Promise<void> {
    await loadLanguages();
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

  /** The user picks a language: shown at once and remembered in this browser. */
  async function choose(code: string): Promise<void> {
    await show(code, signedIn.value);
    window.localStorage.setItem(LANGUAGE_STORAGE_KEY, code);
  }

  return { languages, current, adoptUser, choose, forgetUser, start };
});
