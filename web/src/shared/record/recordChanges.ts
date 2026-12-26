import { computed, ref, shallowReactive, shallowRef, type ComputedRef } from 'vue';
import { ErrorCode, type ApiError } from '@/api';
import { useDeletion, type DeletionRequest } from '@/shared/composables/deletion';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { isRefusal, readAgainAfterLostAnswer } from '@/shared/composables/lostAnswer';
import { TRY_AGAIN, useStoredMessages, type StoredFieldMessage, type StoredText } from '@/shared/form';
import { textKey, useText, type TextKey } from '@/shared/i18n';

/** The records are no longer those the order named (one was added or deleted meanwhile). */
const ORDER_MISMATCH = 'ORDER_MISMATCH';

export interface RecordChangesOptions {
  /** Reads the records again after a refusal or a lost answer, so that the page shows the real state. */
  refresh: () => Promise<unknown>;
  /** What is said when someone else changed the records meanwhile; default: a text for any list. */
  conflict?: TextKey;
  /** Further codes that mean the same as `CONCURRENT_MODIFICATION` and `ORDER_MISMATCH`. */
  conflictCodes?: readonly string[];
  /** A 404: says what is gone and reads again; default: "this entry no longer exists" and `refresh`. */
  notFound?: () => Promise<void>;
  /** Hears of every refusal said in `message`, for one that must be said elsewhere once the page is gone. */
  refused?: (message: StoredText) => void;
}

/** The field a change outside a form takes its value from (a file to upload). */
export interface FieldChange {
  /**
   * The messages of a refusal that belong at the field (`language`: that of the server's texts); none when it is about
   * something else. They are said there instead of in `message`, and the records are not read again: the value was
   * wrong, not their state.
   */
  messagesOf(error: ApiError, language: string): readonly StoredFieldMessage[];
  /** Shows them at the field; none when a change starts. */
  show(messages: readonly StoredFieldMessage[]): void;
}

export interface RecordChanges {
  /**
   * Changes are blocked: one of these runs, or something else holds them (`blockedBy`). Show the controls as blocked.
   */
  readonly busy: ComputedRef<boolean>;
  /** One of these changes or a deletion (its question included) runs. */
  readonly running: ComputedRef<boolean>;
  /** Why the last change or deletion did not happen; `undefined` when there is nothing to say. */
  readonly message: ComputedRef<string | undefined>;
  /** The same as it is kept, for who shows it longer than this does (Q-I18N-3). */
  readonly stored: ComputedRef<StoredText | undefined>;
  show(message: StoredText): void;
  dismiss(): void;
  /**
   * Something else that writes or reads the same records (the form beside the list): while `holds()` (reactive) these
   * changes are blocked, or they would send a version that is outdated a moment later. Returns the removal.
   */
  blockedBy(holds: () => boolean): () => void;
  /** Resolves (never rejects) once the change running now has its answer and what follows from it is done. */
  settled(): Promise<void>;
  /**
   * Runs one change; one that comes while another runs is dropped. A refusal (4xx) says why, and the records are read
   * again; anything else goes on to the global handler, and after a lost answer (network, timeout, 5xx) the records are
   * read again, too, once. The focus stays with the control that started it. With `field`, a refusal of the value of
   * that field is said there.
   */
  run(change: () => Promise<void>, field?: FieldChange): Promise<void>;
  /** `useDeletion().remove`, one at a time with the other changes. */
  remove(request: DeletionRequest): Promise<boolean>;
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
  const holders = shallowReactive(new Set<() => boolean>());
  const running = computed(() => changing.value || deletion.busy.value);
  const busy = computed(() => running.value || [...holders].some((holds) => holds()));
  const stored = computed(() => own.value ?? deletion.stored.value);
  let latest: Promise<unknown> = Promise.resolve();
  const conflictCodes: readonly string[] = [ErrorCode.CONCURRENT_MODIFICATION, ORDER_MISMATCH,
    ...options.conflictCodes ?? []];

  function dismiss(): void {
    own.value = undefined;
    deletion.dismiss();
  }

  /** `language`: that of the page when the request was sent (Q-I18N-3). */
  async function refused(error: ApiError, language: string, field?: FieldChange): Promise<void> {
    const [first, ...further] = field?.messagesOf(error, language) ?? [];
    if (first !== undefined) {
      field?.show([first, ...further]);
      options.refused?.(first);
      return;
    }
    if (error.code === ErrorCode.NOT_FOUND && options.notFound !== undefined) {
      await options.notFound();
      return;
    }
    const message = reasonOf(error, language);
    own.value = message;
    options.refused?.(message);
    await options.refresh();
  }

  function reasonOf(error: ApiError, language: string): StoredText {
    if (error.code === ErrorCode.NOT_FOUND) {
      return { key: textKey('web.record.change.gone') };
    }
    return conflictCodes.includes(error.code) ? { key: options.conflict ?? textKey('web.record.change.conflict') }
      : { text: error.detail, language };
  }

  async function send(change: () => Promise<void>, field?: FieldChange): Promise<void> {
    changing.value = true;
    dismiss();
    field?.show([]);
    const language = locale.value;
    try {
      await change();
    } catch (error) {
      if (!isRefusal(error)) {
        throw error;
      }
      await refused(error, language, field);
    } finally {
      changing.value = false;
    }
  }

  /** What `settled` waits for; whoever started it handles its failure. */
  function follow<T>(action: Promise<T>): Promise<T> {
    latest = action.catch(() => undefined);
    return action;
  }

  return {
    busy,
    running,
    message: computed(() => (stored.value === undefined ? undefined : messages.text(stored.value, TRY_AGAIN))),
    stored,
    show(message) {
      own.value = message;
    },
    dismiss,
    blockedBy(holds) {
      holders.add(holds);
      return () => holders.delete(holds);
    },
    async settled() {
      await latest;
    },
    async run(change, field) {
      if (busy.value) {
        return;
      }
      try {
        await follow(keepingFocus(() => send(change, field)));
      } catch (error) {
        readAgainAfterLostAnswer(error, options.refresh);
        throw error;
      }
    },
    async remove(request) {
      if (busy.value) {
        return false;
      }
      own.value = undefined;
      return follow(deletion.remove(request));
    },
  };
}
