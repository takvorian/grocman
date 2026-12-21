import { computed, readonly, ref, type ComputedRef, type Ref } from 'vue';
import { ErrorCode, isApiError } from '@/api';

/** The record of an edit page: being loaded, shown, or gone (it does not exist, or someone else deleted it). */
export type RecordState = 'loading' | 'ready' | 'gone';

export interface RoutedRecord {
  readonly state: Readonly<Ref<RecordState>>;
  /** The record does not exist (any more): the page shows `<RecordGone>` instead of its form. */
  readonly gone: ComputedRef<boolean>;
  /** Loads the record: `ready` once answered; a 404 `NOT_FOUND` makes it gone and resolves to `undefined`. */
  load<T>(request: () => Promise<T>): Promise<T | undefined>;
  /** Another request about the record (an action); a 404 `NOT_FOUND` makes it gone and resolves to `undefined`. */
  run<T>(request: () => Promise<T>): Promise<T | undefined>;
  /** For `useForm`'s `save`: a 404 `NOT_FOUND` makes the record gone and is thrown on, so the form does not save. */
  guard<T>(request: () => Promise<T>): Promise<T>;
  /** Another part of the page learnt that the record is gone (a dialog's request answered 404). */
  markGone(): void;
}

/**
 * W00.7: the routed record of an edit page (`/settings/users/7`). A record that does not exist – a stale link, or
 * deleted by someone else while the page is open – is no error: every request about it goes through here, and a 404
 * `NOT_FOUND` turns the page into `<RecordGone>` (heading, one sentence, the way back) instead of a page that keeps
 * loading or a form that cannot save. Every other failure is thrown on as before. `onGone` runs once, when it becomes
 * gone (reset the form, so that leaving does not ask about changes that can no longer be saved).
 */
export function useRoutedRecord(onGone?: () => void): RoutedRecord {
  const state = ref<RecordState>('loading');

  function markGone(): void {
    if (state.value !== 'gone') {
      state.value = 'gone';
      onGone?.();
    }
  }

  async function guard<T>(request: () => Promise<T>): Promise<T> {
    try {
      return await request();
    } catch (error) {
      if (isApiError(error, ErrorCode.NOT_FOUND)) {
        markGone();
      }
      throw error;
    }
  }

  async function run<T>(request: () => Promise<T>): Promise<T | undefined> {
    try {
      return await guard(request);
    } catch (error) {
      if (isApiError(error, ErrorCode.NOT_FOUND)) {
        return undefined;
      }
      throw error;
    }
  }

  async function load<T>(request: () => Promise<T>): Promise<T | undefined> {
    const result = await run(request);
    if (state.value !== 'gone') {
      state.value = 'ready';
    }
    return result;
  }

  return { state: readonly(state), gone: computed(() => state.value === 'gone'), load, run, guard, markGone };
}
