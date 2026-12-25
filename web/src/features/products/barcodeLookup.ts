import { onScopeDispose, readonly, shallowRef, type ShallowRef } from 'vue';
import { isApiError } from '@/api';
import { isSessionAnswer } from '@/shared/composables/lostAnswer';
import type { StoredText } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import { isSameBarcode } from './barcodeCodes';
import { lookUpBarcode, type LookupAnswer } from './lookupApi';

export interface BarcodeLookup {
  readonly answer: Readonly<ShallowRef<LookupAnswer | undefined>>;
  /** The code being looked up. */
  readonly running: Readonly<ShallowRef<string | undefined>>;
  /** The server could not be asked at all; a service that fails is a part of the answer. */
  readonly failure: Readonly<ShallowRef<StoredText | undefined>>;
  /**
   * Looks a barcode up in place of the search running now; `undefined` when it was cancelled or failed. What is known of
   * the same barcode stays until there is a new answer.
   */
  search(code: string, refresh?: boolean): Promise<LookupAnswer | undefined>;
  cancel(): void;
  /** Cancels and forgets everything. */
  clear(): void;
  /** Takes an answer up again that was known before. */
  restore(known: LookupAnswer): void;
}

/**
 * W05.1: the search for a barcode. It can take seconds; only the latest one counts, and leaving the page cancels it.
 * `prepare` is a part of it: what the page needs before it can show an answer.
 */
export function useBarcodeLookup(prepare: (found: LookupAnswer) => Promise<void>): BarcodeLookup {
  const { locale } = useText();
  const answer = shallowRef<LookupAnswer>();
  const running = shallowRef<string>();
  const failure = shallowRef<StoredText>();
  let current = new AbortController();

  function cancel(): void {
    current.abort();
    running.value = undefined;
  }

  function clear(): void {
    cancel();
    answer.value = undefined;
    failure.value = undefined;
  }
  onScopeDispose(cancel);

  async function search(code: string, refresh = false): Promise<LookupAnswer | undefined> {
    cancel();
    failure.value = undefined;
    if (answer.value !== undefined && !isSameBarcode(answer.value.code, code)) {
      answer.value = undefined;
    }
    const own = new AbortController();
    current = own;
    running.value = code;
    const language = locale.value;
    try {
      const found = await lookUpBarcode(code, refresh, own.signal);
      if (!own.signal.aborted) {
        await prepare(found);
      }
      if (own.signal.aborted) {
        return undefined;
      }
      answer.value = found;
      return found;
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      if (!own.signal.aborted && !isSessionAnswer(error)) {
        failure.value = error.detail === '' ? { key: textKey('web.lookup.failed') }
          : { text: error.detail, language };
      }
      return undefined;
    } finally {
      if (current === own) {
        running.value = undefined;
      }
    }
  }

  return {
    answer: readonly(answer) as BarcodeLookup['answer'], running: readonly(running), failure, search, cancel, clear,
    restore(known) {
      answer.value = known;
    },
  };
}
