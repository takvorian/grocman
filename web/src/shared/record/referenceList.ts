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
  /** After a change of these records on the same page: loads them again, once a loading that runs already is done. */
  reload(): Promise<void>;
}

/**
 * W07.2, W08.4: loads all records of a reference list for the choices of a form, starting at once; `<ReferenceFailure>`
 * says that it failed. Closing the form cancels it. `loaded` runs before the failure goes.
 */
export function useReferenceList<T>(loadAll: (signal: AbortSignal) => Promise<T[]>, loaded?: () => void):
  ReferenceList<T> {
  const records = shallowRef<readonly T[]>();
  const loading = ref(false);
  const failed = ref(false);
  const closed = new AbortController();
  onScopeDispose(() => closed.abort());

  let latest: Promise<unknown> = Promise.resolve();

  function load(): Promise<void> {
    if (loading.value) {
      return Promise.resolve();
    }
    const started = read();
    latest = started.catch(() => undefined);
    return started;
  }

  async function reload(): Promise<void> {
    await latest;
    await load();
  }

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

  void load();
  return { records, loading: readonly(loading), failed: readonly(failed), load, reload };
}
