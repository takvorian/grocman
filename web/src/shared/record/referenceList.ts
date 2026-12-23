import { onScopeDispose, readonly, ref, shallowRef, type Ref } from 'vue';
import { isApiError } from '@/api';

/** The records a form offers as choices (units, states). */
export interface ReferenceList<T> {
  /** `undefined` until loaded: then only the choices the edited record already has can be named. */
  readonly records: Readonly<Ref<readonly T[] | undefined>>;
  readonly loading: Readonly<Ref<boolean>>;
  /** Stays set until the records are there, so that "try again" keeps the focus while it loads. */
  readonly failed: Readonly<Ref<boolean>>;
  /** Loads them (again); a call while it loads is dropped. */
  load(): Promise<void>;
  /**
   * The records changed on the page (W09.1): reads them again. While a read runs, which may have been answered before
   * the change, once more after it.
   */
  refresh(): Promise<void>;
}

/**
 * W07.2, W08.4: loads all records of a reference list for the choices of a form, starting at once; `<ReferenceFailure>`
 * says that it failed. Closing the form cancels it. `loaded` runs before the failure goes. For a list a user chooses from;
 * a single value a page only shows is a `useReading` (`@/shared/composables/useReading`).
 */
export function useReferenceList<T>(loadAll: (signal: AbortSignal) => Promise<T[]>, loaded?: () => void):
  ReferenceList<T> {
  const records = shallowRef<readonly T[]>();
  const loading = ref(false);
  const failed = ref(false);
  const closed = new AbortController();
  onScopeDispose(() => closed.abort());

  async function read(): Promise<void> {
    loading.value = true;
    try {
      records.value = await loadAll(closed.signal);
      loaded?.();
      failed.value = false;
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      failed.value = true;
    } finally {
      loading.value = false;
    }
  }

  /** The read a `refresh` waits for or runs; one asked for before it starts serves every caller. */
  let current: Promise<void> = Promise.resolve();
  let waiting: Promise<void> | undefined;

  function start(): Promise<void> {
    if (!loading.value) {
      current = read();
    }
    return current;
  }

  function refresh(): Promise<void> {
    waiting ??= current.catch(() => undefined).then(() => {
      waiting = undefined;
      return start();
    });
    return waiting;
  }

  void start();
  return { records, loading: readonly(loading), failed: readonly(failed), load: start, refresh };
}
