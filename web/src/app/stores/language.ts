import { defineStore } from 'pinia';
import { computed, ref } from 'vue';
import { api, callConditional, call, type LanguageResponse, type MeResponse } from '@/api';
import { appI18n, BUILT_IN_TEXTS, builtInLanguage, FALLBACK_LANGUAGE, type Texts } from '@/shared/i18n';

/** The language chosen in this browser before sign-in (W00.3); signed in, the user's language wins. */
export const LANGUAGE_STORAGE_KEY = 'grocman.language';
const WEB_SCOPE = 'web';
/** Upper page size of the API: all active languages in one request. */
const ALL_LANGUAGES = 500;

/** The language stored at the signed-in user (GET /me), if any: absent when the user has none. */
export type UserLanguage = Pick<MeResponse, 'language'> & Partial<Pick<MeResponse, 'mustChangePassword'>>;

interface CachedTexts {
  entityTag: string;
  texts: Texts;
}

/** Switches to a language whose texts are already loaded (see {@link prepare}). */
export type LanguageSwitch = () => void;

/** The wishes before sign-in, best first (W00.3, N1): the choice stored in this browser, then the browser's languages. */
function anonymousWishes(): (string | null)[] {
  return [window.localStorage.getItem(LANGUAGE_STORAGE_KEY), ...window.navigator.languages];
}

/** The built-in language at start (before the server answered), in the same order as {@link start}. */
function initialLanguage(): string {
  return builtInLanguage(anonymousWishes(), FALLBACK_LANGUAGE);
}

/** The best active language for a wish: the same code, else its base language (`de-AT` → `de`), case ignored. */
function bestMatch(wish: string | null | undefined, codes: readonly string[]): string | undefined {
  // null: nothing stored in this browser (localStorage)
  if (wish === null || wish === undefined) {
    return undefined;
  }
  const wanted = wish.toLowerCase();
  const base = wanted.split('-')[0];
  return codes.find((code) => code.toLowerCase() === wanted) ?? codes.find((code) => code.toLowerCase() === base);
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
  document.documentElement.lang = current.value; // N5: the built-in texts are shown in this language

  const defaultLanguage = computed(
    () => languages.value.find((language) => language.defaultLanguage)?.code ?? FALLBACK_LANGUAGE);

  function isActive(code: string | null | undefined): code is string {
    return code !== undefined && code !== null && languages.value.some((language) => language.code === code);
  }

  async function fetchLanguages(): Promise<LanguageResponse[]> {
    return (await call(api.languages({ query: { size: ALL_LANGUAGES, sort: ['code,asc'] } }))).content;
  }

  async function loadLanguages(): Promise<void> {
    languages.value = await fetchLanguages();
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
   * At start, after {@link loadLanguages} (W00.3, N1). Before sign-in: the language stored in this browser, else the
   * best match of the browser's languages, else the installation default. Signed in: the user's language, and the
   * browser follows it; while a password change is pending the server stores no language, so the browser's choice
   * wins (it is stored at the user after the change).
   */
  async function start(user: UserLanguage | null): Promise<void> {
    const codes = languages.value.map((language) => language.code);
    const [stored, ...browser] = anonymousWishes();
    const wishes = user === null ? [stored, ...browser]
      : user.mustChangePassword === true ? [stored, user.language] : [user.language, stored];
    const code = wishes.map((wish) => bestMatch(wish, codes)).find(isActive) ?? defaultLanguage.value;
    await show(code, user !== null);
    if (user !== null) {
      window.localStorage.setItem(LANGUAGE_STORAGE_KEY, code);
    }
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

  /** Counts the refreshes, so that only the latest one shows its result. */
  let refreshes = 0;

  /**
   * W25.5: after texts or languages were changed in this browser, reloads the texts shown – and with
   * `{ languages: true }` (the default) the active languages first – so the switcher and every page show the new state
   * without a reload. If the current language is no longer active (deactivated or deleted), the installation's default
   * language is shown; the choice stored at the user stays. When refreshes overlap (two quick saves), only the latest
   * one is applied: an earlier answer arriving late never shows older texts.
   */
  async function refresh(options: { languages?: boolean } = {}): Promise<void> {
    const mine = ++refreshes;
    const active = options.languages === false ? languages.value : await fetchLanguages();
    const withSignIn = signedIn.value;
    const isStillActive = active.some((language) => language.code === current.value);
    const code = isStillActive ? current.value
      : active.find((language) => language.defaultLanguage)?.code ?? FALLBACK_LANGUAGE;
    const texts = await fetchTexts(code, withSignIn);
    if (mine === refreshes) {
      languages.value = active;
      apply(code, texts, withSignIn);
    }
  }

  return { languages, current, adoptUser, forgetUser, loadLanguages, prepare, refresh, start };
});
