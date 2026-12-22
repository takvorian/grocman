import { computed, ref, shallowRef, type ComputedRef } from 'vue';
import { ErrorCode, isApiError, type ApiError } from '@/api';
import { useDeletion, type DeletionRequest } from '@/shared/composables/deletion';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { TRY_AGAIN, useStoredMessages, type StoredText } from '@/shared/form';
import { textKey, useText, type TextKey } from '@/shared/i18n';

/** The records are no longer those the order named (one was added or deleted meanwhile). */
const ORDER_MISMATCH = 'ORDER_MISMATCH';
const BAD_REQUEST = 400;
const SERVER_ERROR = 500;

export interface RecordChangesOptions {
  /** Reads the records again after a refusal, so that the page shows the real state. */
  refresh: () => Promise<unknown>;
  /** What is said when someone else changed the records meanwhile; default: a text for any list. */
  conflict?: TextKey;
  /** Further codes that mean the same as `CONCURRENT_MODIFICATION` and `ORDER_MISMATCH`. */
  conflictCodes?: readonly string[];
  /** A 404: says what is gone and reads again; default: "this entry no longer exists" and `refresh`. */
  notFound?: () => Promise<void>;
}

export interface RecordChanges {
  /** A change or a deletion (its question included) runs: block the other actions visibly. */
  readonly busy: ComputedRef<boolean>;
  /** Why the last change or deletion did not happen; `undefined` when there is nothing to say. */
  readonly message: ComputedRef<string | undefined>;
  show(message: StoredText): void;
  dismiss(): void;
  /**
   * Runs one change; one that comes while another runs is dropped. A refusal (4xx) says why, and the records are read
   * again; anything else goes on to the global handler. The focus stays with the control that started it.
   */
  run(change: () => Promise<void>): Promise<void>;
  /** `useDeletion().remove`, one at a time with the other changes. */
  remove(request: DeletionRequest): Promise<boolean>;
}

function isRefusal(error: unknown): error is ApiError {
  return isApiError(error) && error.status >= BAD_REQUEST && error.status < SERVER_ERROR;
}

/**
 * W00.7, W08.1, W22.2: changes of listed records outside a form (their order, active, the default, deleting), each one
 * request, one after the other.
 */
export function useRecordChanges(options: RecordChangesOptions): RecordChanges {
  const { locale } = useText();
  const messages = useStoredMessages();
  const deletion = useDeletion();
  const changing = ref(false);
  const own = shallowRef<StoredText>();
  const busy = computed(() => changing.value || deletion.busy.value);
  const conflictCodes: readonly string[] = [ErrorCode.CONCURRENT_MODIFICATION, ORDER_MISMATCH,
    ...options.conflictCodes ?? []];

  function dismiss(): void {
    own.value = undefined;
    deletion.dismiss();
  }

  /** `language`: that of the page when the request was sent (Q-I18N-3). */
  async function refused(error: ApiError, language: string): Promise<void> {
    if (error.code === ErrorCode.NOT_FOUND && options.notFound !== undefined) {
      await options.notFound();
      return;
    }
    if (error.code === ErrorCode.NOT_FOUND) {
      own.value = { key: textKey('web.record.change.gone') };
    } else if (conflictCodes.includes(error.code)) {
      own.value = { key: options.conflict ?? textKey('web.record.change.conflict') };
    } else {
      own.value = { text: error.detail, language };
    }
    await options.refresh();
  }

  return {
    busy,
    message: computed(() => (own.value === undefined ? deletion.message.value : messages.text(own.value, TRY_AGAIN))),
    show(message) {
      own.value = message;
    },
    dismiss,
    async run(change) {
      if (busy.value) {
        return;
      }
      await keepingFocus(async () => {
        changing.value = true;
        dismiss();
        const language = locale.value;
        try {
          await change();
        } catch (error) {
          if (!isRefusal(error)) {
            throw error;
          }
          await refused(error, language);
        } finally {
          changing.value = false;
        }
      });
    },
    async remove(request) {
      if (busy.value) {
        return false;
      }
      own.value = undefined;
      return deletion.remove(request);
    },
  };
}
