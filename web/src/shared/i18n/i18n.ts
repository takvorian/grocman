import { createI18n } from 'vue-i18n';
import { BUILT_IN_TEXTS } from './builtInTexts';
import { plainTextCompiler } from './plainText';

/** Texts of one language: key → plain text (as delivered by GET /i18n/{locale}). */
export type Texts = Record<string, string>;

/** The language before any text is loaded, and the server's fallback language (Q-I18N-2). */
export const FALLBACK_LANGUAGE = 'en';

const missingKeys = new Set<string>();

/**
 * Keys asked for but not delivered since the last {@link clearMissingKeys}: a missing text shows its key (never an
 * empty string), and tests assert that this set stays empty.
 */
export function reportedMissingKeys(): ReadonlySet<string> {
  return missingKeys;
}

export function clearMissingKeys(): void {
  missingKeys.clear();
}

/**
 * vue-i18n with the plain-text contract (D20): flat keys looked up as a whole (`web.login.submit` is one key, never a
 * path), no message syntax, no HTML, no fallback (the server fills missing texts with English).
 */
export function createAppI18n() {
  return createI18n<false>({
    legacy: false,
    locale: FALLBACK_LANGUAGE,
    fallbackLocale: false,
    // The built-in texts first (shared/i18n/builtInTexts.ts); the server's texts replace them when loaded.
    messages: structuredClone(BUILT_IN_TEXTS),
    messageCompiler: plainTextCompiler,
    messageResolver: (messages: unknown, key: string) => (messages as Texts)[key] ?? null,
    missing: (_locale, key) => {
      missingKeys.add(key);
      return key;
    },
    missingWarn: false,
    fallbackWarn: false,
    warnHtmlMessage: false,
  });
}

export type AppI18n = ReturnType<typeof createAppI18n>;

/** The application's single instance; components use `useText()`, stores use this. */
export const appI18n = createAppI18n();
