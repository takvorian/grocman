import { onScopeDispose, readonly, shallowRef, type ShallowRef } from 'vue';
import { ErrorCode, isApiError, type ApiError } from '@/api';
import type { StoredText } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import { lookUpBarcode, type LookupAnswer } from './lookupApi';

const SESSION_CODES = [ErrorCode.UNAUTHENTICATED, ErrorCode.PASSWORD_CHANGE_REQUIRED];
const LOST_CODES: readonly string[] = [ErrorCode.NETWORK, ErrorCode.TIMEOUT];

/** Whether the application itself deals with an answer: the session ended or needs a new password. */
export function isSessionAnswer(error: ApiError): boolean {
  return SESSION_CODES.some((code) => isApiError(error, code));
}

export interface BarcodeLookup {
  readonly answer: Readonly<ShallowRef<LookupAnswer | undefined>>;
  /** The code being looked up. */
  readonly running: Readonly<ShallowRef<string | undefined>>;
  /** The server could not be asked at all; a service that fails is a part of the answer. */
  readonly failure: Readonly<ShallowRef<StoredText | undefined>>;
  /** Looks a barcode up in place of the search running now; `undefined` when it was cancelled or failed. */
  search(code: string, refresh?: boolean): Promise<LookupAnswer | undefined>;
  cancel(): void;
  /** Cancels and forgets everything. */
  clear(): void;
}

/** W05.1: the search for a barcode. It can take seconds; only the latest one counts, and leaving the page cancels it. */
export function useBarcodeLookup(): BarcodeLookup {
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
    clear();
    const own = new AbortController();
    current = own;
    running.value = code;
    const language = locale.value;
    try {
      const found = await lookUpBarcode(code, refresh, own.signal);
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
        failure.value = LOST_CODES.includes(error.code) ? { key: textKey('web.lookup.failed') }
          : { text: error.detail, language };
      }
      return undefined;
    } finally {
      if (current === own) {
        running.value = undefined;
      }
    }
  }

  return { answer: readonly(answer) as BarcodeLookup['answer'], running: readonly(running), failure, search, cancel, clear };
}
