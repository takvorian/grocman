import { computed, onScopeDispose, shallowRef, watch } from 'vue';
import { api, call, type ImportRunResponse } from '@/api';
import { isFocusLost, rememberFocus } from '@/shared/composables/focusReturn';
import { PROGRESS_REFRESH_MS, startRegularRefresh } from '@/shared/composables/regularRefresh';
import { useReading } from '@/shared/composables/useReading';

/**
 * W26.4: an import run as the page shows it, read again every few seconds as long as it is under way and the tab is seen.
 * A reading that fails keeps what is shown (`outdated`), and the next one follows. `ended` is told once for a run that ended
 * while it was followed, or had already ended when it was first shown.
 */
export function useFollowedRun(ended: (run: ImportRunResponse) => void = () => undefined) {
  const run = shallowRef<ImportRunResponse>();
  const reading = useReading(async (signal) => {
    const id = run.value?.id;
    return id === undefined ? undefined : call(api.getImportRun({ path: { id }, signal }));
  });
  watch(reading.value, (answer) => {
    if (answer !== undefined && answer.id === run.value?.id) {
      show(answer);
    }
  });

  const isRunning = computed(() => run.value?.status === 'RUNNING');
  let stop = (): void => undefined;
  watch(isRunning, (running) => {
    stop();
    stop = running ? startRegularRefresh(() => (reading.loading.value ? undefined : reading.load({ background: true })),
      PROGRESS_REFRESH_MS) : () => undefined;
  }, { flush: 'sync' });
  onScopeDispose(() => stop());

  function show(next: ImportRunResponse | undefined): void {
    const before = run.value;
    // What shows a run under way and one that has ended is replaced as a whole: a focus in it must not fall to the page (Q-UX-1).
    const restoreFocus = next?.status === before?.status || isFocusLost() ? undefined : rememberFocus();
    run.value = next;
    if (next !== undefined && next.status !== 'RUNNING' && !(before?.id === next.id && before.status === next.status)) {
      ended(next);
    }
    void restoreFocus?.();
  }

  return {
    run: computed(() => run.value), isRunning,
    /** The latest reading failed: what is shown may be older than the state of the run. */
    outdated: computed(() => isRunning.value && (reading.failed.value || reading.outdated.value)),
    /** Shows this run, or none, from now on. */
    show,
  };
}
export type FollowedRun = ReturnType<typeof useFollowedRun>;

/** The newest run of all, as the list tells it; `undefined` before the first import. */
export async function latestRun(signal?: AbortSignal): Promise<ImportRunResponse | undefined> {
  const { content: [newest] } = await call(api.listImportRuns({ query: { page: 0, size: 1 }, ...(signal === undefined ? {} : { signal }) }));
  return newest === undefined ? undefined : call(api.getImportRun({ path: { id: newest.id }, ...(signal === undefined ? {} : { signal }) }));
}
