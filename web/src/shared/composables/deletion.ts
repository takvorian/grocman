import { computed, readonly, ref, shallowRef, type Ref } from 'vue';
import { ErrorCode, ifMatch, isApiError } from '@/api';
import { confirm } from '@/shared/composables/confirmation';
import { rememberFocus } from '@/shared/composables/focusReturn';
import { readAgainAfterLostAnswer } from '@/shared/composables/lostAnswer';
import type { StoredArgument } from '@/shared/form/storedArguments';
import { TRY_AGAIN, useStoredMessages, type StoredText } from '@/shared/form/storedMessages';
import { textKey, useText, type TextKey } from '@/shared/i18n';

/** W00.7: one deletion, as `useDeletion().remove` takes it. */
export interface DeletionRequest {
  /** The name of the thing, for the question ("Delete “Milk”?") and the messages. */
  name: string;
  /**
   * A question of its own instead of "Delete “{name}”?", when deleting takes more with it than the name says (a
   * language takes its translations); title and buttons stay the usual ones.
   */
  question?: { message: TextKey; args: readonly StoredArgument[] };
  /** The version the user saw: sent as `If-Match` (API-C-6). */
  version: number;
  /** Sends the DELETE with the headers given: `(headers) => call(api.deleteRole({ path: { id }, headers }))`. */
  send: (headers: Record<string, string>) => Promise<unknown>;
  /** After the deletion (and when it was gone already): reload the list or navigate away. */
  done: () => unknown;
  /** Runs after a refused deletion (409, 422) with the code of the refusal, before `refresh`. */
  refused?: (code: string) => void;
  /**
   * After a refused deletion (409, 422): show the current state, which someone else changed (pass `list.reload`);
   * the message stays. After a lost answer (network, timeout, 5xx), too: the thing may be gone.
   */
  refresh?: () => unknown;
}

export interface Deletion {
  /** A deletion is running: disable its buttons. */
  readonly busy: Readonly<Ref<boolean>>;
  /** Why the last deletion did not happen, for a message on the page; `undefined` when there is none. */
  readonly message: Readonly<Ref<string | undefined>>;
  /** The same as it is kept, for who shows it longer than this does (Q-I18N-3). */
  readonly stored: Readonly<Ref<StoredText | undefined>>;
  dismiss(): void;
  /** Asks, deletes, then calls `done`; `true` when the thing is gone. */
  remove(request: DeletionRequest): Promise<boolean>;
}

/** The usual delete question: "Delete “{name}”?" (or a message of its own) with a destructive "Delete" button. */
export function confirmDelete(name: string, question?: DeletionRequest['question']): Promise<boolean> {
  return confirm({
    title: textKey('web.confirm.deleteTitle'),
    message: question?.message ?? textKey('web.confirm.deleteMessage'),
    args: question?.args ?? [name],
    confirm: textKey('web.confirm.delete'),
    cancel: textKey('web.confirm.cancel'),
    destructive: true,
  });
}

const CONFLICT = 409;
const UNPROCESSABLE = 422;

/**
 * W00.7: deleting with the usual question. A 409 `CONCURRENT_MODIFICATION` (someone changed it meanwhile) becomes a
 * message that says so; a business refusal (409/422, such as `KEY_IN_USE`) shows the server's `detail`; a 404 means
 * it is gone already: `done` runs as after a deletion. The focus stays with the row, or goes to the list once the row
 * is gone (Q-UX-1). After a refusal `refresh` runs (pass `list.reload`), so the page shows what someone else changed.
 * Everything else is thrown on to the global handler, and after a lost answer `refresh` runs as well. One deletion at a
 * time.
 */
export function useDeletion(): Deletion {
  const { locale } = useText();
  const stored = useStoredMessages();
  const busy = ref(false);
  const message = shallowRef<StoredText>();

  /** Sends the DELETE; `false` when the server refused it (the message says why). */
  async function send(request: DeletionRequest): Promise<boolean> {
    const language = locale.value; // of the server's message in the answer
    try {
      await request.send(ifMatch(request.version));
    } catch (error) {
      if (isApiError(error) && (error.status === CONFLICT || error.status === UNPROCESSABLE)) {
        message.value = error.code === ErrorCode.CONCURRENT_MODIFICATION
          ? { key: textKey('web.delete.changed'), args: [request.name] } : { text: error.detail, language };
        request.refused?.(error.code);
        return false;
      }
      if (!isApiError(error, ErrorCode.NOT_FOUND)) {
        throw error;
      }
    }
    return true;
  }

  async function askAndSend(request: DeletionRequest): Promise<boolean> {
    busy.value = true;
    const restoreFocus = rememberFocus();
    try {
      if (!(await confirmDelete(request.name, request.question))) {
        return false;
      }
      message.value = undefined;
      const deleted = await send(request);
      await (deleted ? request.done() : request.refresh?.());
      return deleted;
    } finally {
      busy.value = false;
      await restoreFocus();
    }
  }

  async function remove(request: DeletionRequest): Promise<boolean> {
    if (busy.value) {
      return false; // a second click while the question is open or the request runs
    }
    try {
      return await askAndSend(request);
    } catch (error) {
      readAgainAfterLostAnswer(error, () => request.refresh?.());
      throw error;
    }
  }

  return {
    busy: readonly(busy),
    message: computed(() => (message.value === undefined ? undefined : stored.text(message.value, TRY_AGAIN))),
    stored: computed(() => message.value),
    dismiss: () => {
      message.value = undefined;
    },
    remove,
  };
}
