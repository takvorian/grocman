import type { Texts } from './i18n';

/**
 * Texts that exist before the server delivered any (Q-I18N-3): the "server cannot be reached" state, the generic error
 * message and the page title. vite.config.ts copies them at build time from the backend's property files
 * (`web.login.system.*` and `common.app.name` in English and German), so they are not duplicated in code. Texts of
 * the server replace them as soon as they are loaded.
 */
export const BUILT_IN_TEXTS: Readonly<Record<string, Texts>> = __BUILT_IN_TEXTS__;

/** The built-in language for a wish (stored choice, browser languages): German or English, the fallback. */
export function builtInLanguage(wishes: readonly (string | null | undefined)[], fallback: string): string {
  for (const wish of wishes) {
    const base = wish?.toLowerCase().split('-')[0];
    if (base !== undefined && base in BUILT_IN_TEXTS) {
      return base;
    }
  }
  return fallback;
}
