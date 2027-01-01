import type { ApiError } from '@/api';
import type { PageMessage } from '@/shared/composables/pageNotices';
import { textKey, useText, type TextKey } from '@/shared/i18n';
import type { FieldMessage } from '@/shared/ui';
import { useStoredArguments, type StoredArgument } from './storedArguments';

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

/** A stored message for the notice area (`showPageNotice`). */
export function pageMessageOf(stored: StoredText): PageMessage {
  const server = stored.language === undefined ? {} : { server: { language: stored.language, foreign: TRY_AGAIN } };
  return 'key' in stored ? { key: stored.key, args: stored.args ?? [], ...server }
    : { text: stored.text, server: { language: stored.language, foreign: TRY_AGAIN } };
}

/** Draws stored messages; reactive to the language when called in a template or a `computed`. */
export function useStoredMessages(): StoredMessages {
  const { t, locale } = useText();
  const written = useStoredArguments();

  function isForeign(stored: StoredText): boolean {
    return stored.language !== undefined && stored.language !== locale.value;
  }

  function resolve(stored: StoredText): string {
    return 'key' in stored ? t(stored.key, stored.args === undefined ? undefined : written(stored.args)) : stored.text;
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
