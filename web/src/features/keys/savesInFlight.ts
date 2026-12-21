import { onScopeDispose, watch, type Ref } from 'vue';
import { trackUnsavedChanges } from '@/shared/form';

/** Resolves once `busy` is false (at once when it is). */
function idle(busy: Readonly<Ref<boolean>>): Promise<void> {
  if (!busy.value) {
    return Promise.resolve();
  }
  return new Promise((resolve) => {
    const stop = watch(busy, (running) => {
      if (!running) {
        stop();
        resolve();
      }
    });
  });
}

/**
 * W00.7: leaving the page or signing out while a form of this feature is saving waits for the answer first, so the
 * question about unsaved changes is asked only if the save failed (`trackUnsavedChanges` with a `settle`; the form
 * itself registers its changes). Call it in the setup of the component that owns the form.
 */
export function waitForSavesBeforeLeaving(busy: Readonly<Ref<boolean>>): void {
  onScopeDispose(trackUnsavedChanges(() => false, () => idle(busy)));
}
