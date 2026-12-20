import { readonly, ref, type Ref } from 'vue';
import { ErrorCode, ifMatch, isApiError } from '@/api';
import { confirm } from '@/shared/composables/confirmation';
import { textKey, useText } from '@/shared/i18n';

/** W00.7: one deletion, as `useDeletion().remove` takes it. */
export interface DeletionRequest {
  /** The name of the thing, for the question ("Delete “Milk”?") and the messages. */
  name: string;
  /** The version the user saw: sent as `If-Match` (API-C-6). */
  version: number;
  /** Sends the DELETE with the headers given: `(headers) => call(api.deleteRole({ path: { id }, headers }))`. */
  send: (headers: Record<string, string>) => Promise<unknown>;
  /** After the deletion (and when it was gone already): reload the list or navigate away. */
  done: () => unknown;
}

export interface Deletion {
  /** A deletion is running: disable its buttons. */
  readonly busy: Readonly<Ref<boolean>>;
  /** Why the last deletion did not happen, for a message on the page; `undefined` when there is none. */
  readonly message: Readonly<Ref<string | undefined>>;
  dismiss(): void;
  /** Asks, deletes, then calls `done`; `true` when the thing is gone. */
  remove(request: DeletionRequest): Promise<boolean>;
}

/** The usual delete question: "Delete “{name}”?" with a destructive "Delete" button. */
export function confirmDelete(name: string): Promise<boolean> {
  return confirm({
    title: textKey('web.confirm.deleteTitle'),
    message: textKey('web.confirm.deleteMessage'),
    args: [name],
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
 * it is gone already: `done` runs as after a deletion. Everything else is thrown on to the global handler.
 */
export function useDeletion(): Deletion {
  const { t } = useText();
  const busy = ref(false);
  const message = ref<string>();

  async function remove(request: DeletionRequest): Promise<boolean> {
    if (busy.value || !(await confirmDelete(request.name))) {
      return false;
    }
    busy.value = true;
    message.value = undefined;
    try {
      await request.send(ifMatch(request.version));
    } catch (error) {
      if (isApiError(error, ErrorCode.CONCURRENT_MODIFICATION)) {
        message.value = t('web.delete.changed', [request.name]);
        return false;
      }
      if (isApiError(error) && (error.status === CONFLICT || error.status === UNPROCESSABLE)) {
        message.value = error.detail;
        return false;
      }
      if (!isApiError(error, ErrorCode.NOT_FOUND)) {
        throw error;
      }
    } finally {
      busy.value = false;
    }
    await request.done();
    return true;
  }

  return {
    busy: readonly(busy),
    message: readonly(message),
    dismiss: () => {
      message.value = undefined;
    },
    remove,
  };
}
