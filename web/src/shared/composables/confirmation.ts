import { shallowRef, type ShallowRef } from 'vue';
import type { StoredArgument } from '@/shared/form/storedArguments';
import type { TextKey } from '@/shared/i18n';

/**
 * W00.7: a question the user answers before something happens (delete, discard changes). The texts are keys, so the
 * open question follows a language switch; `args` fill `{0}` (the name of the thing; a number or
 * date as `{ number }`, `{ date }`, written when drawn). This module
 * has no texts of its own (the session store imports it, and pages before sign-in use only their own texts, H10);
 * the delete question is `confirmDelete` in deletion.ts.
 */
export interface ConfirmationRequest {
  title: TextKey;
  message: TextKey;
  args?: readonly StoredArgument[];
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
/** Raised by `dismissQuestions`: questions asked before are answered "cancel" without being shown. */
let generation = 0;

/**
 * Asks the user; resolves `true` for "confirm", `false` for "cancel", Escape or closing. Questions asked while one is
 * open wait for it. The dialog is shown by the confirmation host of the application (App.vue).
 */
export function confirm(request: ConfirmationRequest): Promise<boolean> {
  const asked = generation;
  const answered = queue.then(() => new Promise<boolean>((resolve) => {
    if (asked !== generation) {
      resolve(false);
      return;
    }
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

/** For the confirmation host: the question shown now. */
export function openConfirmation(): Readonly<ShallowRef<OpenQuestion | null>> {
  return open;
}

/**
 * The session ended: the open question and those waiting are answered "cancel" (a route guard waiting for one goes on,
 * and nothing asks again on the way to the sign-in page).
 */
export function dismissQuestions(): void {
  generation += 1;
  open.value?.answer(false);
}

/** For tests: answers an open question with "cancel" and forgets the queue. */
export function resetConfirmation(): void {
  dismissQuestions();
  queue = Promise.resolve();
}
