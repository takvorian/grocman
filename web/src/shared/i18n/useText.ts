import type { Ref } from 'vue';
import { useI18n } from 'vue-i18n';
import type { TextKey } from './textKey';

/** What a placeholder `{n}` is replaced with: already formatted text (use the formatters for numbers and dates). */
export type TextArgument = string | number;

/**
 * A key argument of `t`: a string literal, or a {@link TextKey}. A computed string (`'web.' + area`, a template
 * literal, any `string`) is a type error, so keys cannot be assembled behind the key-consistency test.
 */
export type KeyArgument<K extends string> = K & (string extends K ? TextKey : unknown);

export type Translate = <K extends string>(key: KeyArgument<K>, args?: readonly TextArgument[]) => string;

export interface TextAccess {
  /** The text of a key in the current language with `{n}` replaced (D20); a missing text shows its key. */
  t: Translate;
  /** The language of the user interface (read only; change it through the language store). */
  locale: Readonly<Ref<string>>;
}

/** Q-I18N-3: the texts in components; the only way to `t` (ESLint forbids vue-i18n outside shared/i18n). */
export function useText(): TextAccess {
  const { t, locale } = useI18n();
  return { t: (key, args = []) => t(key, [...args]), locale };
}
