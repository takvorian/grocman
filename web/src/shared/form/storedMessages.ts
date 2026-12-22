import type { ApiError } from '@/api';
import { useText, type TextArgument, type TextKey } from '@/shared/i18n';
import type { FieldMessage } from '@/shared/ui';

/**
 * M1-W0 (6), Q-I18N-3: a message as a page keeps it, never as a finished string, so that it follows a language switch:
 * an own text as its key and arguments, resolved when it is drawn; a text of the server (which the web cannot
 * translate, it gets no texts for the server's codes) with the language it was written in, i.e. the language of the
 * page when the request was sent. An own text with a server text among its arguments carries that language too.
 */
export type StoredText =
  | { readonly key: TextKey; readonly args?: readonly TextArgument[] | undefined; readonly language?: string }
  | { readonly text: string; readonly language: string };

/** A stored message of a field. */
export type StoredFieldMessage = StoredText & { readonly code: string };

/** A field error of the server's answer, written in `language`. */
export function serverFieldMessage(error: ApiError['fieldErrors'][number], language: string): StoredFieldMessage {
  return { code: error.code, text: error.message, language };
}

export interface StoredMessages {
  /** The message in the language of the page now; a server text in another language is replaced by "save again". */
  text(stored: StoredText): string;
  /**
   * The messages of one field in the language of the page now. Server texts in another language become one "check this
   * entry", so the field keeps its mark; back in their language they are shown again.
   */
  fieldMessages(stored: readonly StoredFieldMessage[]): FieldMessage[];
}

/** Draws stored messages; reactive to the language when called in a template or a `computed`. */
export function useStoredMessages(): StoredMessages {
  const { t, locale } = useText();

  function isForeign(stored: StoredText): boolean {
    return stored.language !== undefined && stored.language !== locale.value;
  }

  function resolve(stored: StoredText): string {
    return 'key' in stored ? t(stored.key, stored.args) : stored.text;
  }

  return {
    text: (stored) => (isForeign(stored) ? t('web.form.saveAgain') : resolve(stored)),
    fieldMessages(stored) {
      const readable = stored.filter((message) => !isForeign(message))
        .map((message) => ({ code: message.code, message: resolve(message) }));
      const foreign = stored.filter(isForeign).slice(0, 1)
        .map(({ code }) => ({ code, message: t('web.form.checkEntry') }));
      return [...readable, ...foreign];
    },
  };
}
