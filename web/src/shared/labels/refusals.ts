import type { ApiError } from '@/api';
import type { StoredText } from '@/shared/form';
import { textKey } from '@/shared/i18n';

const ITEM_FIELD = /^items\[(\d+)\]\./;

/** The reason of a refused addition or print: the first field error, with the name of the product it is about. */
export function reasonOf(error: ApiError, language: string, names: readonly string[]): StoredText {
  const [first] = error.fieldErrors;
  if (first === undefined) {
    return { text: error.detail, language };
  }
  const index = ITEM_FIELD.exec(first.field)?.[1];
  const name = index === undefined ? undefined : names[Number(index)];
  return name === undefined ? { text: first.message, language }
    : { key: textKey('web.labels.refusedItem'), args: [name, first.message], language };
}
