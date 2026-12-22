import { readonly, ref, type Ref } from 'vue';
import { keepingFocus } from '@/shared/composables/focusReturn';

export interface DialogRequestOptions {
  /** The id of the element (`tabindex="-1"`) around the message that says why the request was refused. */
  messageId: string;
  /** Whether that message is shown. */
  refused: () => boolean;
  /** Closes the dialog (`() => emit('close')`). */
  close: () => void;
}

export interface DialogRequest {
  readonly busy: Readonly<Ref<boolean>>;
  /** Runs the request; a second one while it runs is dropped. */
  readonly run: (action: () => Promise<void>) => Promise<void>;
  /** For the dialog's `close` event and its "cancel": does nothing while the request runs. */
  readonly close: () => void;
}

/**
 * W00.7, Q-UX-1: the request of a dialog whose input is no form of `useForm` (a file to upload, a download), with the
 * same behaviour: the dialog does not close while the request runs, so its answer is always seen, and after a refusal
 * the message has the focus.
 */
export function useDialogRequest(options: DialogRequestOptions): DialogRequest {
  const busy = ref(false);
  return {
    busy: readonly(busy),
    async run(action) {
      if (busy.value) {
        return;
      }
      await keepingFocus(async () => {
        busy.value = true;
        try {
          await action();
        } finally {
          busy.value = false;
        }
      }, () => (options.refused() ? options.messageId : undefined));
    },
    close() {
      if (!busy.value) {
        options.close();
      }
    },
  };
}
