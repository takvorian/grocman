import { shallowRef, type ShallowRef } from 'vue';
import { textKey, type TextArgument, type TextKey } from '@/shared/i18n';

/**
 * W00.7: a question the user answers before something happens (delete, discard changes). The texts are keys, so the
 * open question follows a language switch; `args` fill `{0}` (the name of the thing, already formatted).
 */
export interface ConfirmationRequest {
  title: TextKey;
  message: TextKey;
  args?: readonly TextArgument[];
  confirm: TextKey;
  cancel: TextKey;
  /** The action destroys something: the confirm button says so by its look. */
  destructive?: boolean;
}

interface OpenQuestion {
  request: ConfirmationRequest;
  answer: (confirmed: boolean) => void;
}

const open = shallowRef<OpenQuestion | null>(null);
let queue: Promise<unknown> = Promise.resolve();

/**
 * Asks the user; resolves `true` for "confirm", `false` for "cancel", Escape or closing. Questions asked while one is
 * open wait for it. The dialog is shown by the confirmation host of the application (App.vue).
 */
export function confirm(request: ConfirmationRequest): Promise<boolean> {
  const answered = queue.then(() => new Promise<boolean>((resolve) => {
    open.value = {
      request,
      answer: (confirmed) => {
        open.value = null;
        resolve(confirmed);
      },
    };
  }));
  queue = answered;
  return answered;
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

/** For the confirmation host: the question shown now. */
export function openConfirmation(): Readonly<ShallowRef<OpenQuestion | null>> {
  return open;
}

/** For tests: answers an open question with "cancel" and forgets the queue. */
export function resetConfirmation(): void {
  open.value?.answer(false);
  queue = Promise.resolve();
}
