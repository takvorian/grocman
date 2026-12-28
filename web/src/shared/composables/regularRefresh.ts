import { onMounted, onScopeDispose } from 'vue';

/**
 * How often a page that shows what others change reads again while it is seen: another device of the household books at any
 * time, and a new day brings what is due.
 */
export const REGULAR_REFRESH_MS = 5 * 60_000;

const readers = new Set<() => unknown>();
let timer: ReturnType<typeof setTimeout> | undefined;

export const isPageVisible = (): boolean => document.visibilityState === 'visible';

function restart(): void {
  clearTimeout(timer);
  if (readers.size > 0 && isPageVisible()) {
    timer = setTimeout(readAll, REGULAR_REFRESH_MS);
  }
}

function readAll(): void {
  restart();
  readers.forEach((read) => void read());
}

const onVisibility = (): void => (isPageVisible() ? readAll() : restart());

/**
 * W00.5, W02: calls `read` at an interval while the tab is seen, and at once when it is seen again; a hidden tab reads
 * nothing. All parts of the application share one timer, so what they show is of the same moment. Returns the removal.
 */
export function startRegularRefresh(read: () => unknown): () => void {
  readers.add(read);
  if (readers.size === 1) {
    document.addEventListener('visibilitychange', onVisibility);
    restart();
  }
  return () => {
    readers.delete(read);
    if (readers.size === 0) {
      document.removeEventListener('visibilitychange', onVisibility);
      restart();
    }
  };
}

/** {@link startRegularRefresh} for the setup of a component, as long as it is there. */
export function useRegularRefresh(read: () => unknown): void {
  let stop = (): void => undefined;
  onMounted(() => {
    stop = startRegularRefresh(read);
  });
  onScopeDispose(() => stop());
}
