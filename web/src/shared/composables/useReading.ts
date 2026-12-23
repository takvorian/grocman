import { onScopeDispose, readonly, ref, shallowRef, type Ref, type ShallowRef } from 'vue';
import { ErrorCode, isApiError } from '@/api';

/** One thing a part of a page shows and reads again when something changes; `<ReferenceFailure :list>` says it failed. */
export interface Reading<T> {
  /** What was read last; stays while it is read again, and goes when that fails. */
  readonly value: Readonly<ShallowRef<T | undefined>>;
  readonly loading: Readonly<Ref<boolean>>;
  /** Stays set until it is there, so that "try again" keeps the focus while it loads. */
  readonly failed: Readonly<Ref<boolean>>;
  /** Reads it (again): a reading before it is cancelled, only the latest counts. */
  load(): Promise<void>;
}

/**
 * Reads something small beside the main content of a page: its failure is shown in place, not by the global handler. For a
 * value that is shown and replaced as a whole, read when the caller says so; the choices of a form are a
 * `useReferenceList` (`@/shared/record`), which starts at once and never drops a read that runs.
 */
export function useReading<T>(read: (signal: AbortSignal) => Promise<T>): Reading<T> {
  const value = shallowRef<T>();
  const loading = ref(false);
  const failed = ref(false);
  let latest = new AbortController();
  onScopeDispose(() => latest.abort());

  async function load(): Promise<void> {
    latest.abort();
    const current = new AbortController();
    latest = current;
    loading.value = true;
    try {
      const answer = await read(current.signal);
      if (current === latest) {
        value.value = answer;
        failed.value = false;
      }
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      if (current === latest && error.code !== ErrorCode.ABORTED) {
        value.value = undefined;
        failed.value = true;
      }
    } finally {
      if (current === latest) {
        loading.value = false;
      }
    }
  }
  return { value, loading: readonly(loading), failed: readonly(failed), load };
}
