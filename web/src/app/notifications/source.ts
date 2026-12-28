import { defineStore } from 'pinia';
import { computed, onScopeDispose, readonly, ref, shallowRef, watch } from 'vue';
import { api, call, ErrorCode, isApiError, requestTimeout, type NotificationResponse } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { useStockRevision } from '@/shared/booking';

/** The newest notifications a page shows; how many more there are the server says. */
export const LIST_SIZE = 100;
/**
 * How often they are read again while the page is seen: the server looks for what a new day brings once an hour, but another
 * device of the household books at any time.
 */
export const REFRESH_INTERVAL_MS = 5 * 60_000;
/**
 * The server compares the stock with the notifications after a booking has been answered, in a thread of its own. So a change
 * of the stock is followed by a reading at once, for what the notifications say of their entries, and by these two for what
 * came and went; more changes meanwhile start them anew, so there are never more than two waiting.
 */
export const FOLLOW_UPS_MS: readonly number[] = [1_000, 5_000];
/** A reading nobody waits for must not hold up the next one for long. */
const READ_TIMEOUT_MS = 10_000;

export type Notification = NotificationResponse;

/**
 * What the server says of the entry and the product now shows that the matter is settled (used up, moved to where it is
 * chilled, not below the minimum any more); its next run resolves the notification, a moment later. Until then it is neither
 * shown nor counted, so that what the user has just dealt with goes at once.
 */
function isSettled({ type, stockEntry, targetLocation, minimumStock }: Notification): boolean {
  return stockEntry?.closedAt !== undefined || (type === 'BELOW_MIN' && minimumStock === undefined)
    || (type === 'TO_CHILL' && targetLocation !== undefined && stockEntry?.location.id === targetLocation.id);
}

const isVisible = (): boolean => document.visibilityState === 'visible';

/**
 * FM-N-1, FM-N-2, W00.5, W02.3: the open notifications of the signed-in user, once for the bell and the start page. They are
 * read while one of the two is on the page (`useNotifications`): when the first comes, after every change of the stock this
 * browser knows of, when the tab is seen again, and at an interval. A hidden tab and an ended session read nothing.
 *
 * A reading nobody asked for that fails is no message to the user: what was read before stays, `failed` says it where the
 * notifications are shown, and the next reading tries again at its time.
 */
export const useNotificationSource = defineStore('notifications', () => {
  const session = useSessionStore();
  const revision = useStockRevision();
  /** Open ones, newest first; `undefined` until they have been read. */
  const list = shallowRef<readonly Notification[]>();
  const total = ref(0);
  const unread = ref(0);
  const failed = ref(false);
  const loading = ref(false);
  /** Those the latest reading brought that none before had; empty for the first reading, which brings nothing new. */
  const arrived = shallowRef<readonly Notification[]>([]);

  let users = 0;
  let known = new Set<number>();
  let life = new AbortController();
  let interval: ReturnType<typeof setTimeout> | undefined;
  let followUps: ReturnType<typeof setTimeout>[] = [];
  let running: Promise<void> | undefined;
  let next: Promise<void> | undefined;

  const mayRead = (): boolean => users > 0 && session.holdsAny(['STOCK_READ']);

  function stopTimers(): void {
    clearTimeout(interval);
    followUps.forEach(clearTimeout);
    followUps = [];
  }

  function take(answer: { content: readonly Notification[]; totalElements: number }, unreadTotal: number): void {
    const open = answer.content.filter((notification) => !isSettled(notification));
    const gone = answer.content.filter(isSettled);
    arrived.value = list.value === undefined ? [] : open.filter(({ id, read }) => !read && !known.has(id));
    known = new Set([...known, ...answer.content.map(({ id }) => id)]);
    list.value = open;
    total.value = answer.totalElements - gone.length;
    unread.value = Math.max(0, unreadTotal - gone.filter(({ read }) => !read).length);
    failed.value = false;
  }

  async function read(): Promise<void> {
    const { signal } = life;
    if (!mayRead()) {
      return;
    }
    loading.value = true;
    try {
      const headers = requestTimeout(READ_TIMEOUT_MS);
      const [answer, news] = await Promise.all([
        call(api.listNotifications({ query: { size: LIST_SIZE }, signal, headers })),
        call(api.listNotifications({ query: { unread: true, size: 1 }, signal, headers })),
      ]);
      if (!signal.aborted) {
        take(answer, news.totalElements);
      }
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      if (!signal.aborted && error.code !== ErrorCode.ABORTED) {
        failed.value = true;
      }
    } finally {
      if (!signal.aborted) {
        loading.value = false;
        clearTimeout(interval);
        if (isVisible()) {
          interval = setTimeout(() => void refresh(), REFRESH_INTERVAL_MS);
        }
      }
    }
  }

  /**
   * Reads them again. Done when a reading that began after this call has ended: one that runs already may have missed what the
   * caller has done, so one more follows it, however many ask for it meanwhile.
   */
  function refresh(): Promise<void> {
    if (running === undefined) {
      running = read().finally(() => {
        running = undefined;
      });
      return running;
    }
    const again = (): Promise<void> => {
      next = undefined;
      return refresh();
    };
    next ??= running.then(again, again);
    return next;
  }

  /** Done when the readings asked for so far have ended. */
  const settled = (): Promise<void> => next ?? running ?? Promise.resolve();

  function followStock(): void {
    stopTimers();
    if (isVisible()) {
      void refresh();
      followUps = FOLLOW_UPS_MS.map((delay) => setTimeout(() => void refresh(), delay));
    }
  }

  function followVisibility(): void {
    stopTimers();
    if (isVisible()) {
      void refresh();
    }
  }

  /** At once, so that `settled` of whoever caused the change waits for the reading that shows it. */
  watch(revision, () => {
    if (users > 0) {
      followStock();
    }
  }, { flush: 'sync' });

  function start(): void {
    life = new AbortController();
    document.addEventListener('visibilitychange', followVisibility);
    void refresh();
  }

  /** Nobody shows them any more, or the session ended: nothing goes on, and nothing is left for the next user. */
  function stop(): void {
    document.removeEventListener('visibilitychange', followVisibility);
    stopTimers();
    life.abort();
    known = new Set();
    list.value = undefined;
    arrived.value = [];
    total.value = 0;
    unread.value = 0;
    failed.value = false;
    loading.value = false;
  }

  function use(): void {
    users += 1;
    if (users === 1) {
      start();
    }
    onScopeDispose(() => {
      users -= 1;
      if (users === 0) {
        stop();
      }
    });
  }

  /**
   * FM-N-2: marks them as read, one after the other, and reads the counter again. A failure is thrown after that; a
   * notification that does not exist any more needs no mark.
   */
  async function markRead(ids: readonly number[]): Promise<void> {
    const { signal } = life;
    try {
      for (const id of ids) {
        try {
          await call(api.markNotificationRead({ path: { id }, signal }));
        } catch (error) {
          if (!isApiError(error, ErrorCode.NOT_FOUND)) {
            throw error;
          }
        }
      }
    } finally {
      if (!signal.aborted) {
        await refresh();
      }
    }
  }

  return {
    use, refresh, settled, markRead,
    list: readonly(list),
    arrived: readonly(arrived),
    total: readonly(total), unread: readonly(unread), failed: readonly(failed), loading: readonly(loading),
    /** How many open ones there are beyond those of the list. */
    beyond: computed(() => Math.max(0, total.value - (list.value?.length ?? 0))),
  };
});

/** In the setup of whatever shows notifications: keeps them read as long as the component is there. */
export function useNotifications(): ReturnType<typeof useNotificationSource> {
  const source = useNotificationSource();
  source.use();
  return source;
}
