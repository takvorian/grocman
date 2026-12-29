import { computed, readonly, ref, shallowReactive, watch } from 'vue';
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
const settles = new Set<() => Promise<unknown> | undefined>();
/** Every request to leave so far ({@link confirmLeave}); the latest one decides, earlier ones waiting give way. */
let leaveRequests = 0;
/** How often the user was asked and stayed. */
let stays = 0;
let waitingRequests = 0;
const waiting = ref(false);
/**
 * M1-W0 (5): a request to leave (a link, Back, signing out) is waiting for a running save. The notice area says so,
 * since nothing else changes on the page until the save has its answer.
 */
export const leaveWaitsForSave = readonly(waiting);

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
 * (optional) resolves when the saves running now have their answer, `undefined` when none runs: leaving waits for it
 * before it decides whether there is anything to ask, so a change being saved is never offered for discarding.
 */
export function trackUnsavedChanges(hasChanges: () => boolean, settle?: () => Promise<unknown> | undefined): () => void {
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
 * The number of requests to leave so far: a page compares it before and after a save to see whether the user went
 * elsewhere meanwhile (M1-W0 (4), `Form.leaveRequested`).
 */
export function leaveRequestCount(): number {
  return leaveRequests;
}

/**
 * Whether the user may leave now: no unsaved changes, or the user chose to discard them. Waits first for the saves
 * that are running (see {@link trackUnsavedChanges}; shown by {@link leaveWaitsForSave}). M1-W0 (5): a second request
 * while the first waits (another click) replaces it: the first answers `false` without a question, so only the latest
 * leads anywhere and the user is asked at most once.
 */
export async function confirmLeave(): Promise<boolean> {
  leaveRequests += 1;
  const request = leaveRequests;
  const running = [...settles].map((settle) => settle()).filter((save) => save !== undefined);
  if (running.length > 0) {
    waitingRequests += 1;
    waiting.value = true;
    await Promise.allSettled(running);
    waitingRequests -= 1;
    waiting.value = waitingRequests > 0;
  }
  if (request !== leaveRequests) {
    return false;
  }
  const goes = !hasUnsavedChanges() || await confirmDiscard();
  stays += goes ? 0 : 1;
  return goes;
}

/** The number of times the user stayed to keep editing: what the page then shows need not be said elsewhere. */
export function stayCount(): number {
  return stays;
}

/**
 * The router guard: asks before a route change leaves unsaved changes behind (not on the way to sign-in, and not
 * when only the query or hash changes: the shell keeps the page, and its input, for the same path).
 */
export function guardUnsavedChanges(router: Router): void {
  router.beforeEach((to, from) => (to.meta.bare === true || to.path === from.path ? true : confirmLeave()));
}
