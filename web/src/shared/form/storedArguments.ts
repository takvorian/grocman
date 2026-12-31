import { useFormat } from '@/shared/format';
import { useText, type TextArgument, type TextKey } from '@/shared/i18n';

/**
 * Q-I18N-3: an argument of a stored own text or of a question. A number, a date (`YYYY-MM-DD`) or another own text is
 * kept as such and written in the language of the page when the message is drawn; a plain argument (a name) is the same
 * in every language. This module names no text (the question host uses it on every page, H10).
 */
export type StoredArgument = TextArgument | { readonly number: number } | { readonly date: string }
  | { readonly key: TextKey; readonly args?: readonly StoredArgument[] | undefined };

/** Writes stored arguments in the language of the page; reactive when called in a template or a `computed`. */
export function useStoredArguments(): (args: readonly StoredArgument[]) => TextArgument[] {
  const { t } = useText();
  const format = useFormat();

  function written(value: StoredArgument): TextArgument {
    if (typeof value !== 'object') {
      return value;
    }
    if ('number' in value) {
      return format.number(value.number);
    }
    return 'date' in value ? format.date(value.date) : t(value.key, value.args?.map(written));
  }

  return (args) => args.map(written);
}
