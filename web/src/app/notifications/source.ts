import { defineStore } from 'pinia';
import { computed, onScopeDispose, readonly, ref, shallowReactive, shallowRef, watch } from 'vue';
import { api, call, ErrorCode, isApiError, requestTimeout, type NotificationResponse } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import { useStockRevision } from '@/shared/booking';
import { isPageVisible, startRegularRefresh } from '@/shared/composables/regularRefresh';

/** The newest notifications a page shows; how many more there are the server says. */
export const LIST_SIZE = 100;
/** As many as one request may name, and as one page can hold. */
const MAX_MARKED = 500;
/**
 * The server compares the stock with the notifications after a booking has been answered, in a thread of its own. So a change
 * of the stock is followed by a reading at once, for what the notifications say of their entries, and by these two for what
 * came and went; more changes meanwhile start them anew, so there are never more than two waiting.
 */
export const FOLLOW_UPS_MS: readonly number[] = [1_000, 5_000];
/** A reading nobody waits for must not hold up the next one for long. */
const READ_TIMEOUT_MS = 10_000;

export type Notification = NotificationResponse;

interface Answer {
  readonly content: readonly Notification[];
  readonly total: number;
  readonly unread: number;
}

/**
 * What the server says of the entry and the product now shows that the matter is settled (used up, moved to where it is
 * chilled, not below the minimum any more); its next run resolves the notification, a moment later. Until then it is neither
 * shown nor counted, so that what the user has just dealt with goes at once.
 */
function isSettled({ type, stockEntry, targetLocation, minimumStock }: Notification): boolean {
  return stockEntry?.closedAt !== undefined || (type === 'BELOW_MIN' && minimumStock === undefined)
    || (type === 'TO_CHILL' && targetLocation !== undefined && stockEntry?.location.id === targetLocation.id);
}

const reportedAt = ({ createdAt }: Notification): number => Date.parse(createdAt);
/** The order of the server; those of one run stay as they are. */
const newestFirst = (left: Notification, right: Notification): number => reportedAt(right) - reportedAt(left);

/** Beyond a list that ends with `last`; the server puts those of one time in the order of their ids. */
const isBeyond = (one: Notification, last: Notification): boolean =>
  (newestFirst(one, last) || one.id - last.id) > 0;

/**
 * FM-N-1, FM-N-2, W00.5, W02.3: the open notifications of the signed-in user, once for the bell and the start page. They are
 * read while one of the two is on the page (`useNotifications`): when the first comes, after every change of the stock this
 * browser knows of, when the tab is seen again, and at an interval (`regularRefresh`). A hidden tab and an ended session read
 * nothing.
 *
 * A reading nobody asked for that fails is no message to the user: what was read before stays, `failed` says it where the
 * notifications are shown, and the next reading tries again at its time.
 */
export const useNotificationSource = defineStore('notifications', () => {
  const session = useSessionStore();
  const revision = useStockRevision();
  /** What was read last; `undefined` until something was. */
  const answer = shallowRef<Answer>();
  /** Kept in the list whatever is read ({@link keep}), as they were then. */
  const kept = shallowReactive(new Map<number, Notification>());
  const failed = ref(false);
  const loading = ref(false);
  /** Those the latest reading brought that are newer than all before; empty for the first reading. */
  const arrived = shallowRef<readonly Notification[]>([]);

  const isHidden = (notification: Notification): boolean => isSettled(notification) && !kept.has(notification.id);
  /** Kept ones the server does not name any more; there is nothing left to mark as read. */
  const missing = computed(() => [...kept.values()].filter(({ id }) => answer.value?.content.some((one) => one.id === id) !== true)
    .map((notification) => ({ ...notification, read: true })));
  const list = computed<readonly Notification[] | undefined>(() => (answer.value === undefined ? undefined
    : [...answer.value.content.filter((notification) => !isHidden(notification)), ...missing.value].sort(newestFirst)));
  const hidden = computed(() => answer.value?.content.filter(isHidden) ?? []);
  /** The server has no more than those read; else one that is missing can be among the others. */
  const isComplete = computed(() => answer.value !== undefined && answer.value.content.length >= answer.value.total);
  /** A kept one that is missing is counted by the server already unless it named all it has. */
  const total = computed(() => (answer.value?.total ?? 0) - hidden.value.length + (isComplete.value ? missing.value.length : 0));
  /** `undefined` while nobody knows. */
  const unread = computed(() => (answer.value === undefined ? undefined
    : Math.max(0, answer.value.unread - hidden.value.filter(({ read }) => !read).length)));

  let users = 0;
  /**
   * When the newest one seen was reported. One that is older only came into the list because others have gone; the numbers do
   * not tell, because the last of a run have the highest and are beyond the list all the same.
   */
  let newest = 0;
  let life = new AbortController();
  let stopRegular = (): void => undefined;
  let followUps: ReturnType<typeof setTimeout>[] = [];
  let running: Promise<void> | undefined;
  let next: Promise<void> | undefined;
  /**
   * What the user has just done in this tab is not announced: from a change of the stock to the end of the reading that its
   * last follow-up causes, or to that follow-up if it reads nothing because the tab is hidden. Each change has its own.
   */
  let ownChange: symbol | undefined;

  const mayRead = (): boolean => users > 0 && session.holdsAny(['STOCK_READ']);

  function stopFollowUps(): void {
    followUps.forEach(clearTimeout);
    followUps = [];
  }

  function take(read: Answer): void {
    const isFirst = answer.value === undefined;
    arrived.value = isFirst || ownChange !== undefined ? []
      : read.content.filter((notification) => !notification.read && reportedAt(notification) > newest && !isSettled(notification));
    newest = Math.max(newest, ...read.content.map(reportedAt));
    answer.value = read;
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
      const [open, news] = await Promise.all([
        call(api.listNotifications({ query: { size: LIST_SIZE }, signal, headers })),
        call(api.listNotifications({ query: { unread: true, size: 1 }, signal, headers })),
      ]);
      if (!signal.aborted) {
        take({ content: open.content, total: open.totalElements, unread: news.totalElements });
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
      }
    }
  }

  /**
   * Reads them again. Done when a reading that began after this call has ended: one that runs already may have missed what the
   * caller has done, so one more follows it, however many ask for it meanwhile.
   */
  function refresh(): Promise<void> {
    const { signal } = life;
    if (running === undefined) {
      const reading = read().finally(() => {
        if (running === reading) {
          running = undefined;
        }
      });
      running = reading;
      return reading;
    }
    const again = (): Promise<void> => {
      if (signal.aborted) {
        return Promise.resolve();
      }
      next = undefined;
      return refresh();
    };
    next ??= running.then(again, again);
    return next;
  }

  /** Done when the readings asked for so far have ended. */
  const settled = (): Promise<void> => next ?? running ?? Promise.resolve();

  const refreshSeen = (): Promise<void> => (isPageVisible() ? refresh() : Promise.resolve());

  /** At once, so that `settled` of whoever caused the change waits for the reading that shows it. */
  watch(revision, () => {
    if (users === 0) {
      return;
    }
    stopFollowUps();
    const change = Symbol('change of the stock');
    ownChange = change;
    void refreshSeen();
    const endSilence = (): void => {
      if (ownChange === change) {
        ownChange = undefined;
      }
    };
    followUps = FOLLOW_UPS_MS.map((delay, index) => setTimeout(() => {
      const reading = refreshSeen();
      void (index === FOLLOW_UPS_MS.length - 1 ? reading.finally(endSilence) : reading);
    }, delay));
  }, { flush: 'sync' });

  function start(): void {
    life = new AbortController();
    stopRegular = startRegularRefresh(refresh);
    void refresh();
  }

  /** Nobody shows them any more, or the session ended: nothing goes on, and nothing is left for the next user. */
  function stop(): void {
    stopRegular();
    stopFollowUps();
    life.abort();
    running = undefined;
    next = undefined;
    newest = 0;
    ownChange = undefined;
    answer.value = undefined;
    arrived.value = [];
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

  /** Each request all or nothing; one that does not exist any more is no error. */
  async function mark(ids: readonly number[], signal: AbortSignal): Promise<void> {
    for (let start = 0; start < ids.length; start += MAX_MARKED) {
      await call(api.markNotificationsRead({ body: { ids: ids.slice(start, start + MAX_MARKED) }, signal }));
    }
  }

  /** The unread ones that are counted but not in the list: only what stands behind its last one, never what came since. */
  async function unreadBeyond(last: Notification, signal: AbortSignal): Promise<number[]> {
    const ids: number[] = [];
    for (let page = 0; ; page += 1) {
      const { content, totalElements } = await call(api.listNotifications({ query: { unread: true, page, size: MAX_MARKED }, signal }));
      ids.push(...content.filter((one) => isBeyond(one, last)).map(({ id }) => id));
      if (content.length === 0 || (page + 1) * MAX_MARKED >= totalElements) {
        return ids;
      }
    }
  }

  /** Marks, then reads the counter again, also after a failure, which is thrown afterwards. */
  async function marking(run: (signal: AbortSignal) => Promise<void>): Promise<void> {
    const { signal } = life;
    try {
      await run(signal);
    } finally {
      if (!signal.aborted) {
        await refresh();
      }
    }
  }

  /** FM-N-2: marks exactly these as read. */
  const markRead = (ids: readonly number[]): Promise<void> => marking((signal) => mark(ids, signal));

  /**
   * FM-N-2, W00.5, D70 (a): marks all that were shown or counted when it was called, also those beyond the list; what was
   * reported after the list was read stays unread. They are all looked for before the first is marked, because the pages of
   * the unread ones move up with every mark. When a request fails, those of the requests before it stay read.
   */
  const markAllRead = (): Promise<void> => marking(async (signal) => {
    const content = answer.value?.content ?? [];
    const last = isComplete.value ? undefined : content.at(-1);
    const listed = content.filter((one) => !one.read && !isHidden(one)).map(({ id }) => id);
    await mark([...listed, ...(last === undefined ? [] : await unreadBeyond(last, signal))], signal);
  });

  /**
   * FM-BK-6: this one stays in the list, whatever is read, until {@link release}: nobody knows what became of its action, and
   * only here the user can find out.
   */
  const keep = (notification: Notification): unknown => kept.set(notification.id, notification);
  const release = (id: number): boolean => kept.delete(id);
  const isKept = (id: number): boolean => kept.has(id);
  /** Whether the server has said that its matter is settled; not so while it may be among those that were not read. */
  function isKnownSettled(id: number): boolean {
    const found = answer.value?.content.find((one) => one.id === id);
    return found === undefined ? isComplete.value : isSettled(found);
  }

  return {
    use, refresh, settled, markRead, markAllRead, keep, release, isKept, isKnownSettled,
    list, arrived: readonly(arrived), total, unread, failed: readonly(failed), loading: readonly(loading),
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
