import { onMounted, onScopeDispose } from 'vue';

/**
 * How often a page that shows what others change reads again while it is seen: another device of the household books at any
 * time, and a new day brings what is due.
 */
export const REGULAR_REFRESH_MS = 5 * 60_000;

/** W26.4: how often the progress of something that runs on the server is read while the user watches it. */
export const PROGRESS_REFRESH_MS = 2_000;

export const isPageVisible = (): boolean => document.visibilityState === 'visible';

interface Schedule {
  add(read: () => unknown): void;
  remove(read: () => unknown): void;
}

/** One timer for everything that is read at this interval. */
function scheduleOf(interval: number): Schedule {
  const readers = new Set<() => unknown>();
  let timer: ReturnType<typeof setTimeout> | undefined;

  function restart(): void {
    clearTimeout(timer);
    if (readers.size > 0 && isPageVisible()) {
      timer = setTimeout(readAll, interval);
    }
  }

  function readAll(): void {
    restart();
    readers.forEach((read) => void read());
  }

  const onVisibility = (): void => (isPageVisible() ? readAll() : restart());

  return {
    add(read) {
      readers.add(read);
      if (readers.size === 1) {
        document.addEventListener('visibilitychange', onVisibility);
        restart();
      }
    },
    remove(read) {
      readers.delete(read);
      if (readers.size === 0) {
        document.removeEventListener('visibilitychange', onVisibility);
        restart();
      }
    },
  };
}

const schedules = new Map<number, Schedule>();

/**
 * W00.5, W02: calls `read` at an interval while the tab is seen, and at once when it is seen again; a hidden tab reads
 * nothing. All parts of the application that read at the same interval share one timer, so what they show is of the same
 * moment. `interval`: `PROGRESS_REFRESH_MS` for something that is under way. Returns the removal.
 */
export function startRegularRefresh(read: () => unknown, interval = REGULAR_REFRESH_MS): () => void {
  const schedule = schedules.get(interval) ?? scheduleOf(interval);
  schedules.set(interval, schedule);
  schedule.add(read);
  return () => schedule.remove(read);
}

/** {@link startRegularRefresh} for the setup of a component, as long as it is there. */
export function useRegularRefresh(read: () => unknown): void {
  let stop = (): void => undefined;
  onMounted(() => {
    stop = startRegularRefresh(read);
  });
  onScopeDispose(() => stop());
}
