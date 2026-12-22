import type { ApiError } from '@/api';
import { useFormat } from '@/shared/format';
import { textKey, useText, type TextArgument, type TextKey } from '@/shared/i18n';
import type { FieldMessage } from '@/shared/ui';

/**
 * Q-I18N-3: an argument of a stored own text. A number, a date (`YYYY-MM-DD`) or another own text is kept as such and
 * written in the language of the page when the message is drawn; a plain argument (a name) is the same in every
 * language.
 */
export type StoredArgument = TextArgument | { readonly number: number } | { readonly date: string }
  | { readonly key: TextKey };

/**
 * M1-W0 (6), Q-I18N-3: a message as a page keeps it, never as a finished string, so that it follows a language switch:
 * an own text as its key and arguments, resolved when it is drawn; a text of the server (which the web cannot
 * translate, it gets no texts for the server's codes) with the language it was written in, i.e. the language of the
 * page when the request was sent. An own text with a server text among its arguments carries that language too.
 */
export type StoredText =
  | { readonly key: TextKey; readonly args?: readonly StoredArgument[] | undefined; readonly language?: string }
  | { readonly text: string; readonly language: string };

/** A stored message of a field. */
export type StoredFieldMessage = StoredText & { readonly code: string };

/** A field error of the server's answer, written in `language`. */
export function serverFieldMessage(error: ApiError['fieldErrors'][number], language: string): StoredFieldMessage {
  return { code: error.code, text: error.message, language };
}

export interface StoredMessages {
  /**
   * The message in the language of the page now. A server text in another language is replaced by `foreign`: "save
   * again" in a form, `TRY_AGAIN` where nothing is saved.
   */
  text(stored: StoredText, foreign?: TextKey): string;
  /**
   * The messages of one field in the language of the page now. Server texts in another language become one "check this
   * entry" (or `foreign`), so the field keeps its mark; back in their language they are shown again.
   */
  fieldMessages(stored: readonly StoredFieldMessage[], foreign?: TextKey): FieldMessage[];
}

/** Says in place of a server text in another language that repeating the action shows it (outside of forms). */
export const TRY_AGAIN = textKey('web.message.tryAgain');

/** Draws stored messages; reactive to the language when called in a template or a `computed`. */
export function useStoredMessages(): StoredMessages {
  const { t, locale } = useText();
  const format = useFormat();

  function isForeign(stored: StoredText): boolean {
    return stored.language !== undefined && stored.language !== locale.value;
  }

  function argument(value: StoredArgument): TextArgument {
    if (typeof value !== 'object') {
      return value;
    }
    if ('number' in value) {
      return format.number(value.number);
    }
    return 'date' in value ? format.date(value.date) : t(value.key);
  }

  function resolve(stored: StoredText): string {
    return 'key' in stored ? t(stored.key, stored.args?.map(argument)) : stored.text;
  }

  return {
    text: (stored, foreign = textKey('web.form.saveAgain')) => (isForeign(stored) ? t(foreign) : resolve(stored)),
    fieldMessages(stored, foreign = textKey('web.form.checkEntry')) {
      const readable = stored.filter((message) => !isForeign(message))
        .map((message) => ({ code: message.code, message: resolve(message) }));
      const unreadable = stored.filter(isForeign).slice(0, 1).map(({ code }) => ({ code, message: t(foreign) }));
      return [...readable, ...unreadable];
    },
  };
}
