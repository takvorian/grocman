import { onScopeDispose, readonly, ref, shallowRef, type Ref, type ShallowRef } from 'vue';
import { ErrorCode, isApiError } from '@/api';

export interface ReadingOptions {
  /**
   * The user has not asked for it (`useRegularRefresh`): when it fails, what is shown stays and is only `outdated`. Without
   * anything to show, or in place of a reading the user waits for, it fails as every other.
   */
  readonly background?: boolean;
}

/** One thing a part of a page shows and reads again when something changes; `<ReferenceFailure :list>` says it failed. */
export interface Reading<T> {
  /** What was read last; stays while it is read again, and goes when that fails (not in the `background`). */
  readonly value: Readonly<ShallowRef<T | undefined>>;
  readonly loading: Readonly<Ref<boolean>>;
  /** Stays set until it is there, so that "try again" keeps the focus while it loads. */
  readonly failed: Readonly<Ref<boolean>>;
  /** What is shown is older than it should be: reading it again in the background failed; until it is read again. */
  readonly outdated: Readonly<Ref<boolean>>;
  /** Reads it (again): a reading before it is cancelled, only the latest counts. */
  load(options?: ReadingOptions): Promise<void>;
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
  const outdated = ref(false);
  /** Somebody waits for the reading that runs. */
  let isAwaited = false;
  let latest = new AbortController();
  onScopeDispose(() => latest.abort());

  async function load({ background = false }: ReadingOptions = {}): Promise<void> {
    isAwaited = !background || (loading.value && isAwaited);
    latest.abort();
    const current = new AbortController();
    latest = current;
    loading.value = true;
    try {
      const answer = await read(current.signal);
      if (current === latest) {
        value.value = answer;
        failed.value = false;
        outdated.value = false;
      }
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      if (current === latest && error.code !== ErrorCode.ABORTED) {
        outdated.value = !isAwaited && value.value !== undefined;
        if (!outdated.value) {
          value.value = undefined;
          failed.value = true;
        }
      }
    } finally {
      if (current === latest) {
        loading.value = false;
      }
    }
  }
  return { value, loading: readonly(loading), failed: readonly(failed), outdated: readonly(outdated), load };
}
