import { readonly, ref, type Ref } from 'vue';
import { isFocusLost, keepingFocus } from '@/shared/composables/focusReturn';

export interface DialogRequestOptions {
  /** The id of the element (`tabindex="-1"`) around the message that says why the request was refused. */
  messageId: string;
  /** Whether that message is shown. */
  refused: () => boolean;
  /** Closes the dialog (`() => emit('close')`). */
  close: () => void;
  /**
   * The request changes nothing on the server: closing the dialog aborts it (its action passes the `signal` on). Else
   * the dialog stays open until the answer, as an aborted change may have been applied or not.
   */
  abortable?: boolean;
}

export interface DialogRequest {
  readonly busy: Readonly<Ref<boolean>>;
  /** Runs the request; a second one while it runs is dropped. */
  readonly run: (action: (signal: AbortSignal) => Promise<void>) => Promise<void>;
  /** For the dialog's `close` event and its "cancel": while the request runs it aborts it (`abortable`) or does nothing. */
  readonly close: () => void;
}

/**
 * W00.7, Q-UX-1: the request of a dialog whose input is no form of `useForm` (a file to upload, a download), with the
 * same behaviour: the dialog does not close while the request runs, so its answer is always seen (`abortable`: it closes
 * and the request ends without a trace), and after a refusal the message has the focus.
 */
export function useDialogRequest(options: DialogRequestOptions): DialogRequest {
  const busy = ref(false);
  let running = new AbortController();
  /** The button that started the request is disabled now, so the dialog hears no key until something takes the focus. */
  const onKeydown = (event: KeyboardEvent): void => {
    if (event.key === 'Escape' && isFocusLost()) {
      close();
    }
  };

  function close(): void {
    if (busy.value && options.abortable !== true) {
      return;
    }
    running.abort();
    options.close();
  }

  return {
    busy: readonly(busy),
    async run(action) {
      if (busy.value) {
        return;
      }
      await keepingFocus(async () => {
        busy.value = true;
        const current = new AbortController();
        running = current;
        if (options.abortable === true) {
          document.addEventListener('keydown', onKeydown);
        }
        try {
          await action(current.signal);
        } catch (error) {
          if (!current.signal.aborted) {
            throw error;
          }
        } finally {
          document.removeEventListener('keydown', onKeydown);
          busy.value = false;
        }
      }, () => (options.refused() ? options.messageId : undefined));
    },
    close,
  };
}
