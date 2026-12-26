import { watch } from 'vue';
import { ApiError, ErrorCode, isApiError } from '@/api';
import { isAnswerLost } from '@/shared/composables/lostAnswer';
import { maxLength } from '@/shared/form';
import { LABEL_TEXT_MAX_LENGTH, saveLabelText, type LabelledProduct } from '@/shared/labels';
import { useInlineEditing, type InlineEditing } from '@/shared/list';
import type { RecordChanges } from '@/shared/record';
import type { Product } from './productsApi';

/** The product refused because it was deleted meanwhile. */
const UNKNOWN_ID = 'UNKNOWN_ID';
const CONFLICT_STATUS = 409;
/** Said at the text, without a choice between two texts. */
const NOT_SAVED = 'NOT_SAVED';

export interface ProductLabelTextOptions {
  /** The changes beside the form of the page: a save waits for the others, and the form waits for it. */
  changes: RecordChanges;
  /** The newest state of the product the page knows. */
  newest: () => Product | undefined;
  read: (id: number) => Promise<Product>;
  /** The product was saved: the form goes on with the new version and keeps its input. */
  saved: (before: Product, saved: Product) => void;
  /** The product holds the text already whose answer was lost: noticed when the page reads it or the user saves again. */
  found: (product: Product) => void;
  /** The page reads the product again. */
  refresh: () => Promise<void>;
}

const same = (one: string | undefined, other: string | undefined): boolean => (one ?? '') === (other ?? '');

/**
 * W04.8, W27.1: the label text of the product, edited in place in the tab "QR code" with a request of its own. It lives
 * in the page, so a text being typed survives a change of the tab, and leaving the page asks about it. It is sent with
 * the newest version the page knows and changes nothing but the text: input in the form of the master data stays, and a
 * change someone else made there is not overwritten. If someone else changed the label text itself, the user chooses.
 */
export function useProductLabelText({ changes, newest, read, saved, found, refresh }: ProductLabelTextOptions):
  InlineEditing<LabelledProduct, LabelledProduct> {
  /** Another change of the product (the form is saved) has its answer, and with it the version to send. */
  function whenFree(): Promise<void> {
    return new Promise((resolve) => {
      const stop = watch(changes.busy, (busy) => {
        if (!busy) {
          resolve();
          void Promise.resolve().then(() => stop());
        }
      }, { immediate: true });
    });
  }

  /** What was sent, until its answer or a newer state of the product says what became of it. */
  let unanswered: { version: number; text: string } | undefined;
  /** The user need not save the text again to go on: the page reads the product after a lost answer. */
  watch(newest, (product) => {
    if (product === undefined || unanswered === undefined || product.version === unanswered.version) {
      return;
    }
    const { text } = unanswered;
    unanswered = undefined;
    if (same(product.labelText, text)) {
      found(product);
    }
  });

  async function sendNow(before: Product, text: string): Promise<Product> {
    unanswered = { version: before.version, text: text.trim() };
    let answer: Product | undefined;
    let refusal: ApiError | undefined;
    await changes.run(async () => {
      answer = await saveLabelText(before, text);
      saved(before, answer);
    }, {
      messagesOf(error, language) { // said at the text
        refusal = error;
        return [{ code: error.code, text: error.detail, language }];
      },
      show: () => undefined,
    });
    if (!isAnswerLost(refusal)) {
      unanswered = undefined;
    }
    if (answer !== undefined) {
      return answer;
    }
    if (refusal?.fieldErrors.some(({ code }) => code === UNKNOWN_ID) === true) {
      void refresh(); // the page says that the product is gone
    }
    throw refusal ?? ApiError.aborted();
  }

  /** Changes the text `product` was opened with; `before` is the newest state known, whatever else changed in it. */
  async function sendOnTopOf(before: Product, product: LabelledProduct, text: string): Promise<Product> {
    if (same(before.labelText, text.trim())) {
      found(before); // an answer was lost, but the text had been saved
      return before;
    }
    if (!same(before.labelText, product.labelText)) {
      throw new ApiError(CONFLICT_STATUS, ErrorCode.CONCURRENT_MODIFICATION, '', []);
    }
    try {
      return await sendNow(before, text);
    } catch (error) {
      if (!isApiError(error, ErrorCode.CONCURRENT_MODIFICATION)) {
        throw error;
      }
      void refresh(); // the form without input follows, too
      const now = await read(product.id);
      if (now.version === before.version) { // the change itself could not be made, nobody made another one
        throw new ApiError(error.status, NOT_SAVED, error.detail, []);
      }
      return sendOnTopOf(now, product, text);
    }
  }

  const editing = useInlineEditing<LabelledProduct, LabelledProduct>({
    rules: () => [maxLength(LABEL_TEXT_MAX_LENGTH)],
    async send(product, text) {
      await whenFree();
      return sendOnTopOf(newest() ?? await read(product.id), product, text);
    },
    async current({ id }) {
      try {
        return await read(id);
      } catch (error) {
        if (!isApiError(error, ErrorCode.NOT_FOUND)) {
          throw error;
        }
        void refresh();
        return undefined;
      }
    },
    adopt: (_product, answer) => answer,
  });
  return editing;
}
