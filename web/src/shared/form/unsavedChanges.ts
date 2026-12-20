import { computed, shallowReactive, watch } from 'vue';
import type { Router } from 'vue-router';
import { confirm } from '@/shared/composables/confirmation';
import { textKey } from '@/shared/i18n';

/**
 * W00.7: the question about unsaved changes. Every mounted form registers whether it has changes; leaving the page
 * (route change), closing the browser tab or reloading (`beforeunload`) and signing out ask once, whatever number of
 * forms has changes. Pages without the shell (sign-in, password change) are reached without a question: the session
 * has ended or must change first, nothing could be saved, and asking there would trap the user.
 */
const checks = shallowReactive(new Set<() => boolean>());
/** Optional waits of the trackers: saves running now, which decide whether their changes are still unsaved. */
const settles = new Set<() => Promise<unknown>>();

function onBeforeUnload(event: BeforeUnloadEvent): void {
  if (hasUnsavedChanges()) {
    event.preventDefault();
    // Older browsers show the question only with a return value; its text is the browser's own.
    event.returnValue = '';
  }
}

/** The browser asks before leaving only while a form has changes (a `beforeunload` listener costs the page its cache). */
const anyChanges = computed(() => [...checks].some((check) => check()));
watch(anyChanges, (changed) => {
  if (changed) {
    window.addEventListener('beforeunload', onBeforeUnload);
  } else {
    window.removeEventListener('beforeunload', onBeforeUnload);
  }
});

/**
 * Registers a form's "has changes" (reactive); returns the removal (call it when the form goes away). `settle`
 * (optional) resolves when the saves running now have their answer: leaving waits for it before it decides whether
 * there is anything to ask, so a change being saved is never offered for discarding.
 */
export function trackUnsavedChanges(hasChanges: () => boolean, settle?: () => Promise<unknown>): () => void {
  checks.add(hasChanges);
  if (settle !== undefined) {
    settles.add(settle);
  }
  return () => {
    checks.delete(hasChanges);
    if (settle !== undefined) {
      settles.delete(settle);
    }
  };
}

export function hasUnsavedChanges(): boolean {
  return [...checks].some((check) => check());
}

/** The question "discard changes?"; resolves `true` to go on. */
export function confirmDiscard(): Promise<boolean> {
  return confirm({
    title: textKey('web.form.unsavedTitle'),
    message: textKey('web.form.unsavedMessage'),
    confirm: textKey('web.form.discard'),
    cancel: textKey('web.form.keepEditing'),
    destructive: true,
  });
}

/**
 * Whether the user may leave now: no unsaved changes, or the user chose to discard them. Waits first for the saves
 * that are running (see {@link trackUnsavedChanges}).
 */
export async function confirmLeave(): Promise<boolean> {
  await Promise.allSettled([...settles].map((settle) => settle()));
  return !hasUnsavedChanges() || confirmDiscard();
}

/**
 * The router guard: asks before a route change leaves unsaved changes behind (not on the way to sign-in, and not
 * when only the query or hash changes: the shell keeps the page, and its input, for the same path).
 */
export function guardUnsavedChanges(router: Router): void {
  router.beforeEach((to, from) => (to.meta.bare === true || to.path === from.path ? true : confirmLeave()));
}
