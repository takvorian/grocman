import { screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { FOLLOW_UPS_MS } from '@/app/notifications/source';
import { REGULAR_REFRESH_MS } from '@/shared/composables/regularRefresh';
import { stockChanged } from '@/shared/booking';
import { BOOKING_TYPES, loseAnswers } from '@/test/booking/bookingServer';
import { confirmation, openedDialog } from '@/test/booking/bookingPages';
import { withBookings } from '@/test/booking/testBookings';
import { onPage, pageBecomes, removed, routeIs } from '@/test/events';
import { noContent, type FakeServer } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import { invalid, problem, serverText } from '@/test/masterData/masterDataServer';
import {
  bell, endSession, homeList, HOLDER, itemOf, itemsOf, nextUser, panel, QUIET, renderNotified, signOut,
} from '@/test/notifications/notificationPages';
import { move, NOTIFICATIONS, READ, run, TRANSFERS, type NotificationState } from '@/test/notifications/notificationsServer';
import { expectBusyWithFocus, expectReady, holdAnswers, sent } from '@/test/pageActions';
import { SUMMARY } from '@/test/stock/stockListsServer';
import { removeEntry, STOCK_PATH, stockedEntry } from '@/test/stock/stockServer';

const toFridge = (list: HTMLElement): HTMLElement => within(itemOf(list, 'Cheese')).getByRole('button', { name: 'To Fridge: Cheese' });
const cheeseOf = (list: HTMLElement): string[] => itemsOf(list).filter((text) => text.startsWith('Cheese'));
const goneText = (text: string) => onPage(() => screen.queryByText((shown) => shown.startsWith('Cheese: ') && shown.includes(text)));

const many = (count: number) => ({ booking }: NotificationState): void => {
  const [milk] = booking.stock.products;
  for (let id = 200; id < 200 + count; id += 1) {
    milk?.entries.push(stockedEntry(id, { id: 1, name: 'Milk' }, 'Fridge', { amount: 1, unit: milk.unit }, {}, { statuses: ['EXPIRED'] }));
  }
};

const markAll = (list: HTMLElement): HTMLElement => within(list).getByRole('button', { name: 'Mark all as read' });
/** How many ids each request to mark named. */
const marked = async (server: FakeServer): Promise<number[]> => (await Promise.all(
  server.requestsTo('POST', READ).map((request) => sent(request) as Promise<{ ids: number[] }>))).map(({ ids }) => ids.length);
/** Something new is reported, and this browser has not read it yet. */
function reportLater(state: NotificationState): void {
  many(1)(state);
  const [milk] = state.booking.stock.products;
  const added = milk?.entries.at(-1);
  if (added !== undefined) {
    added.entry = { ...added.entry, id: 5000 };
  }
  state.now = '2026-12-26T09:00:00Z';
  run(state);
}

async function home({ inBell = false, ...options }: Parameters<typeof renderNotified>[0] & { inBell?: boolean } = {}) {
  const app = await renderNotified(options);
  if (inBell) {
    await app.user.click(await bell(4));
    return { ...app, list: await panel() };
  }
  return { ...app, list: await homeList() };
}

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'], shouldAdvanceTime: true });
});
afterEach(() => {
  vi.useRealTimers();
});

describe('notifications on the start page (W02.3)', () => {
  it('W02.3, FM-N-1: shows the same as the bell, read once for both', async () => {
    const { server, list } = await home();
    expect(itemsOf(list)).toHaveLength(4);
    expect(await bell(4)).toBeInTheDocument();
    expect(server.requestsTo('GET', NOTIFICATIONS)).toHaveLength(2);
  });

  it('FM-N-2: looking at the start page reads nothing; "mark all as read" does, and the number goes', async () => {
    const { state, user, list } = await home();
    await vi.advanceTimersByTimeAsync(10_000);
    expect(state.read.size).toBe(0);
    await user.click(within(list).getByRole('button', { name: 'Mark all as read' }));
    await bell(0);
    expect(state.read.size).toBe(4);
    await pageBecomes(() => expect(within(list).queryByRole('button', { name: 'Mark all as read' })).toBeNull());
    expect(within(list).queryByText('new')).toBeNull();
    await pageBecomes(() => expect(list).toHaveFocus());
  });

  it('W00.5, D70 (a): "mark all as read" names the ids of the list and of those beyond its hundred', async () => {
    const { state, user, list, server } = await home({ stock: many(130) });
    await bell(134);
    await user.click(markAll(list));
    await bell(0);
    expect(state.read.size).toBe(134);
    expect(await marked(server)).toEqual([134]);
  });

  it('W00.5, D70 (a): what was reported after the list was read stays unread', async () => {
    const { state, user, list } = await home();
    reportLater(state);
    await user.click(markAll(list));
    await bell(1);
    expect(state.read).toEqual(new Set([1, 2, 3, 4]));
  });

  it('W00.5, D70 (a): so it does when there are more than the list holds', async () => {
    const { state, user, list, server } = await home({ stock: many(130) });
    await bell(134);
    reportLater(state);
    await user.click(markAll(list));
    await bell(1);
    expect(state.read.size).toBe(134);
    expect(state.read.has(135)).toBe(false);
    expect(await marked(server)).toEqual([134]);
  });

  it('W00.5, D70 (d): one that is settled is neither shown nor counted, and not marked', async () => {
    const { state, user, list } = await home({ arrange: (state) => move(state, 105, 1) });
    const settled = state.stored.find(({ type }) => type === 'TO_CHILL')?.id ?? 0;
    await bell(3);
    await user.click(markAll(list));
    await bell(0);
    expect(state.read.size).toBe(3);
    expect(state.read.has(settled)).toBe(false);
  });

  it('W00.5: more than 500 go in several requests; when one fails, the rest stays unread, is counted, and can be marked', async () => {
    const { state, user, list, server } = await home({ stock: many(700) });
    await bell(704);
    const answer = server.handlerFor('POST', READ);
    let requests = 0;
    server.on('POST', READ, (request) => {
      requests += 1;
      return requests === 2 ? problem(409, 'CONCURRENT_MODIFICATION') : answer(request);
    });
    await user.click(markAll(list));
    expect(await onPage(() => screen.queryByRole('alert'))).toBeInTheDocument();
    await bell(204);
    expect(state.read.size).toBe(500);
    expect(await marked(server)).toEqual([500, 204]);
    await pageBecomes(() => expectReady(markAll(list)));
    await user.click(markAll(list));
    await bell(0);
    expect(await marked(server)).toEqual([500, 204, 204]);
    expect(state.read.size).toBe(704);
  });

  /** What a user started who is gone: held at its request while the session ends, then answered. */
  type Leaving = (app: Awaited<ReturnType<typeof home>>) => Promise<unknown>;
  const leavings: [string, Leaving][] = [
    ['the session ends', endSession],
    ['the user signs out', ({ user, router }) => signOut(user).then(() => routeIs(router, (route) => expect(route.name).toBe('login')))],
    ['somebody else signs in', async (app) => {
      await endSession(app);
      await nextUser(app, '/');
      await homeList();
    }],
  ];
  const isSearch = ({ url }: Request): boolean => new URL(url).searchParams.get('size') === '500';

  it.each(leavings)('W00.5, D70 (a): %s while the first ids are marked: the others are not, and nobody is told', async (_name, leave) => {
    const held = holdAnswers('POST', READ);
    const app = await home({ stock: many(700), arrange: (_state, server) => held.before(server) });
    const { server, user, list, notices } = app;
    await bell(704);
    await user.click(markAll(list));
    await pageBecomes(() => expect(server.requestsTo('POST', READ)).toHaveLength(1));
    await leave(app);
    expect(server.requestsTo('POST', READ)[0]?.signal.aborted).toBe(true);
    const asked = server.requestsTo('GET', NOTIFICATIONS).length;
    held.open();
    await vi.advanceTimersByTimeAsync(1000);
    expect(await marked(server)).toEqual([500]);
    expect(server.requestsTo('GET', NOTIFICATIONS)).toHaveLength(asked);
    expect(notices.notices).toEqual([]);
  });

  it.each(leavings)('W00.5, D70 (a): %s while those beyond the list are looked for: none is marked, and nobody is told', async (_name, leave) => {
    const held = holdAnswers('GET', NOTIFICATIONS, isSearch);
    const app = await home({ stock: many(700), arrange: (_state, server) => held.before(server) });
    const { server, user, list, notices, state } = app;
    await bell(704);
    await user.click(markAll(list));
    await pageBecomes(() => expect(server.requestsTo('GET', NOTIFICATIONS).filter(isSearch)).toHaveLength(1));
    await leave(app);
    const asked = server.requestsTo('GET', NOTIFICATIONS).length;
    held.open();
    await vi.advanceTimersByTimeAsync(1000);
    expect(server.requestsTo('POST', READ)).toHaveLength(0);
    expect(state.read.size).toBe(0);
    expect(server.requestsTo('GET', NOTIFICATIONS)).toHaveLength(asked);
    expect(notices.notices).toEqual([]);
  });

  it('FM-N-2: two presses in the same moment mark once', async () => {
    const { list, server } = await home();
    const button = markAll(list);
    button.click();
    button.click();
    await bell(0);
    await vi.advanceTimersByTimeAsync(500);
    expect(await marked(server)).toEqual([4]);
  });

  it('FM-N-2: it ends also when the server goes on calling them unread', async () => {
    const { user, list, server } = await home({ arrange: (_state, server) => server.on('POST', READ, () => noContent()) });
    await user.click(markAll(list));
    await pageBecomes(() => expect(server.requestsTo('POST', READ)).toHaveLength(1));
    await pageBecomes(() => expectReady(markAll(list)));
    expect(server.requestsTo('POST', READ)).toHaveLength(1);
  });

  it('W00.5: after a lost answer the list is read again and says what was marked', async () => {
    const { user, list, server, state } = await home();
    const answer = server.handlerFor('POST', READ);
    server.on('POST', READ, async (request) => {
      await answer(request);
      throw new TypeError('offline');
    });
    await user.click(markAll(list));
    expect(await onPage(() => screen.queryByRole('alert'))).toBeInTheDocument();
    await bell(0);
    expect(state.read.size).toBe(4);
  });

  it('FM-N-2: when marking fails the user is told, and can try again', async () => {
    const { user, list, server } = await home();
    const answer = server.handlerFor('POST', READ);
    server.on('POST', READ, () => Promise.reject(new TypeError('offline')));
    await user.click(markAll(list));
    expect(await onPage(() => screen.queryByRole('alert'))).toBeInTheDocument();
    await pageBecomes(() => expectReady(markAll(list)));
    await bell(4);
    server.on('POST', READ, answer);
    await user.click(markAll(list));
    await bell(0);
  });

  it('W02.3: shows the first six, all on demand, and says how many older ones there are beyond the hundred read', async () => {
    const { list, user } = await home({ stock: many(100) });
    expect(itemsOf(list)).toHaveLength(6);
    const all = within(list).getByRole('button', { name: 'Show all (100)' });
    await user.click(all);
    expect(itemsOf(list)).toHaveLength(100);
    expect(within(list).getByText('There are 4 older ones that are not shown here.')).toBeInTheDocument();
    await user.click(within(list).getByRole('button', { name: 'Show fewer' }));
    expect(itemsOf(list)).toHaveLength(6);
  });

  it('W02.3: says that they are loaded, that there are none, and that they could not be read', async () => {
    const hold = holdAnswers('GET', NOTIFICATIONS);
    const { server, user } = await renderNotified({ stock: ({ booking }) => {
      booking.stock.products = booking.stock.products.slice(4);
    }, arrange: (_state, server) => hold.before(server) });
    expect(screen.getByText('The notifications are being loaded.')).toBeInTheDocument();
    hold.open();
    expect(await onPage(() => screen.queryByText('There is nothing to report.'))).toBeInTheDocument();
    const answer = server.handlerFor('GET', NOTIFICATIONS);
    server.on('GET', NOTIFICATIONS, () => problem(503, 'INTERNAL_ERROR'));
    await vi.advanceTimersByTimeAsync(REGULAR_REFRESH_MS + 500);
    const retry = await onPage(() => screen.queryByRole('button', { name: 'Try again' }));
    server.on('GET', NOTIFICATIONS, answer);
    await user.click(retry);
    await removed(retry);
  });
});

describe('quick actions on the start page (FM-CH-4, FM-BK-6)', () => {
  it('FM-CH-4: "to the fridge" is busy while it books, keeps the focus, and the notification goes', async () => {
    const hold = holdAnswers('POST', TRANSFERS);
    const { state, user, list, server } = await home({ arrange: (_state, server) => hold.before(server) });
    await user.click(toFridge(list));
    expectBusyWithFocus(toFridge(list));
    await user.click(toFridge(list)); // takes no press
    hold.open();
    await confirmation('Moved: 200 g Cheese');
    expect(server.requestsTo('POST', TRANSFERS)).toHaveLength(1);
    await pageBecomes(() => expect(cheeseOf(list)).toEqual([]));
    await pageBecomes(() => expect(list).toHaveFocus());
    run(state);
    await vi.advanceTimersByTimeAsync((FOLLOW_UPS_MS.at(-1) ?? 0) + 500);
    expect(cheeseOf(list)).toEqual([]);
  });

  it('FM-BK-6, D54: after a lost answer the same request goes again with the same key', async () => {
    const { user, list, server, state } = await home({ arrange: (_state, server) => loseAnswers(server, TRANSFERS) });
    server.on('GET', NOTIFICATIONS, () => Promise.reject(new TypeError('offline'))); // the whole connection is gone
    await user.click(toFridge(list));
    const message = await within(list).findByText(/not known whether this was moved/);
    await pageBecomes(() => expect(message.closest('[tabindex="-1"]')).toHaveFocus());
    await user.click(toFridge(list));
    await confirmation('Moved: 200 g Cheese');
    const [first, second] = server.requestsTo('POST', TRANSFERS);
    expect(second?.headers.get('Idempotency-Key')).toBe(first?.headers.get('Idempotency-Key'));
    expect(await sent(second)).toEqual(await sent(first));
    expect(server.requestsTo('GET', BOOKING_TYPES)).toHaveLength(1);
    expect(state.booking.transactions).toHaveLength(1);
  });

  it('FM-BK-6: a lost answer of a move that was booked: the notification stays until the request is answered, then "undo" comes', async () => {
    const { user, list, server, state } = await home({ arrange: (_state, server) => loseAnswers(server, TRANSFERS) });
    await user.click(toFridge(list));
    await within(list).findByText(/not as reported any more, so it was probably moved/);
    run(state); // the server has resolved it
    await vi.advanceTimersByTimeAsync((FOLLOW_UPS_MS.at(-1) ?? 0) + REGULAR_REFRESH_MS);
    expect(cheeseOf(list)).toHaveLength(1);
    expect(itemsOf(list)).toHaveLength(4);
    await user.click(toFridge(list));
    const confirmed = await confirmation('Moved: 200 g Cheese');
    expect(within(confirmed).getByRole('button', { name: 'Undo' })).toBeInTheDocument();
    const [first, second] = server.requestsTo('POST', TRANSFERS);
    expect(second?.headers.get('Idempotency-Key')).toBe(first?.headers.get('Idempotency-Key'));
    expect(await sent(second)).toEqual(await sent(first));
    expect(state.booking.transactions).toHaveLength(1);
    await pageBecomes(() => expect(cheeseOf(list)).toEqual([]));
  });

  it('FM-BK-6: one that newer ones have pushed out of the hundred read is not said to be moved, nor counted twice', async () => {
    const { user, list, state } = await home({ arrange: (_state, server) =>
      server.on('POST', TRANSFERS, () => Promise.reject(new TypeError('offline'))) });
    await user.click(toFridge(list));
    await within(list).findByText(/not known whether/);
    many(105)(state);
    state.now = '2026-12-26T10:00:00Z';
    run(state);
    await vi.advanceTimersByTimeAsync(REGULAR_REFRESH_MS);
    await user.click(await within(list).findByRole('button', { name: 'Show all (101)' }));
    expect(within(itemOf(list, 'Cheese')).getByText(/^It is not known whether this was moved/)).toBeInTheDocument();
    expect(within(list).queryByText(/probably moved/)).toBeNull();
    expect(within(list).getByText('There are 8 older ones that are not shown here.')).toBeInTheDocument();
  });

  it('FM-BK-6: with more than a hundred, one the server names as moved is said to be probably moved', async () => {
    const { user, list } = await home({ stock: many(110), arrange: (state, server) => {
      const cheese = state.stored.find(({ type }) => type === 'TO_CHILL');
      Object.assign(cheese ?? {}, { createdAt: '2026-12-26T10:00:00Z' }); // the newest
      loseAnswers(server, TRANSFERS);
    } });
    await user.click(toFridge(list));
    expect(await within(list).findByText(/probably moved/)).toBeInTheDocument();
  });

  it('FM-BK-6: a repetition that the booking itself refuses ends it: the notification follows the server, the reason stays', async () => {
    const { user, list, server, state } = await home({ arrange: (_state, server) => loseAnswers(server, TRANSFERS) });
    await user.click(toFridge(list));
    await within(list).findByText(/probably moved/);
    run(state);
    server.on('POST', TRANSFERS, () => invalid({ field: 'lines[0].locationId', code: 'UNKNOWN_ID' }));
    await user.click(toFridge(list));
    expect(await goneText(serverText('server.validation.UNKNOWN_ID'))).toBeInTheDocument();
    expect(cheeseOf(list)).toEqual([]);
  });

  it.each(['found', 'gone', 'failed'])('W00.8: a dialog that was being opened when the session ended (entry %s) is not for the next user',
    async (outcome) => {
      withBookings(['spoilage']);
      const hold = holdAnswers('GET', STOCK_PATH);
      const { server, user, list, router, state } = await home({ arrange: (_state, server) => {
        if (outcome === 'failed') {
          server.on('GET', STOCK_PATH, () => problem(503, 'INTERNAL_ERROR'));
        }
        hold.before(server);
      } });
      await user.click(within(itemOf(list, 'Milk', 'Expired')).getByRole('button', { name: 'Spoiled: Milk' }));
      await pageBecomes(() => expect(server.requestsTo('GET', STOCK_PATH)).toHaveLength(1));
      await endSession({ server, router });
      await nextUser({ server, router, user }, '/');
      await homeList();
      if (outcome === 'gone') {
        removeEntry(state.booking.stock, 101);
      }
      hold.open();
      await vi.advanceTimersByTimeAsync(1000);
      expect(screen.queryByRole('dialog')).toBeNull();
      expect(document.body).not.toHaveTextContent(/Nothing was booked|INTERNAL|not dealt with/);
      expect(screen.queryByRole('alert')).toBeNull();
    });

  it('FM-BK-6: the user can give a request without an answer up; then the list says what the server says', async () => {
    const { user, list, server } = await home({ arrange: (_state, server) => loseAnswers(server, TRANSFERS) });
    await user.click(toFridge(list));
    await user.click(await within(list).findByRole('button', { name: 'Do not repeat: Cheese' }));
    await pageBecomes(() => expect(cheeseOf(list)).toEqual([]));
    await pageBecomes(() => expect(list).toHaveFocus());
    expect(server.requestsTo('POST', TRANSFERS)).toHaveLength(1);
  });

  it('FM-BK-6: a request given up is not repeated: the next press is a request of its own', async () => {
    const { user, list, server } = await home({ arrange: (_state, server) => server.on('POST', TRANSFERS, () =>
      Promise.reject(new TypeError('offline'))) });
    await user.click(toFridge(list));
    await user.click(await within(list).findByRole('button', { name: 'Do not repeat: Cheese' }));
    expect(cheeseOf(list)).toHaveLength(1);
    await user.click(toFridge(list));
    await within(list).findByText(/not known whether/);
    const [first, second] = server.requestsTo('POST', TRANSFERS);
    expect(second?.headers.get('Idempotency-Key')).not.toBe(first?.headers.get('Idempotency-Key'));
  });

  it('FM-BK-6: after a lost answer the button says and books where the request went, whatever is proposed meanwhile', async () => {
    const { user, list, server, state } = await home({ arrange: (state, server) => {
      state.locations.push({ id: 4, name: 'Cellar', type: 'COOLING' });
      server.on('POST', TRANSFERS, () => Promise.reject(new TypeError('offline')));
    } });
    await user.click(toFridge(list));
    await within(list).findByText(/not known whether/);
    state.chillAt[3] = 4;
    await vi.advanceTimersByTimeAsync(REGULAR_REFRESH_MS);
    await user.click(toFridge(list));
    await pageBecomes(() => expect(server.requestsTo('POST', TRANSFERS)).toHaveLength(2));
    const [first, second] = server.requestsTo('POST', TRANSFERS);
    expect(await sent(second)).toEqual(await sent(first));
    await user.click(await within(list).findByRole('button', { name: 'Do not repeat: Cheese' }));
    await user.click(await within(itemOf(list, 'Cheese')).findByRole('button', { name: 'To Cellar: Cheese' }));
    await pageBecomes(() => expect(server.requestsTo('POST', TRANSFERS)).toHaveLength(3));
    const third = server.requestsTo('POST', TRANSFERS)[2];
    expect(await sent(third)).toEqual({ lines: [{ stockEntryId: 105, locationId: 4 }] });
    expect(third?.headers.get('Idempotency-Key')).not.toBe(first?.headers.get('Idempotency-Key'));
  });

  it('FM-BK-6: a repetition that is refused without deciding about the first request says so and can go again', async () => {
    const { user, list, server } = await home({ arrange: (_state, server) => loseAnswers(server, TRANSFERS) });
    const answer = server.handlerFor('POST', TRANSFERS);
    await user.click(toFridge(list));
    await within(list).findByText(/probably moved/);
    server.on('POST', TRANSFERS, () => problem(409, 'CONCURRENT_MODIFICATION'));
    await user.click(toFridge(list));
    const reason = serverText('server.error.CONCURRENT_MODIFICATION');
    expect(await within(list).findByText((text) => text.startsWith(reason) && text.includes('probably moved'))).toBeInTheDocument();
    server.on('POST', TRANSFERS, answer);
    await user.click(toFridge(list));
    await confirmation('Moved: 200 g Cheese');
  });

  it('W00.8: signing out waits for a running move, and nothing is asked', async () => {
    const hold = holdAnswers('POST', TRANSFERS);
    const { server, user, list, router } = await home({ arrange: (_state, server) => hold.before(server) });
    await user.click(toFridge(list));
    await pageBecomes(() => expect(server.requestsTo('POST', TRANSFERS)).toHaveLength(1));
    await signOut(user);
    expect(await onPage(() => screen.queryByText(/^Saving\. The page changes/))).toBeInTheDocument();
    expect(server.requestsTo('POST', '/api/v1/auth/logout')).toHaveLength(0);
    hold.open();
    await routeIs(router, (route) => expect(route.name).toBe('login'));
    expect(document.body).not.toHaveTextContent(/Moved|web\./);
  });

  it.each([['booked', false], ['lost', true]])(
    'W00.8, FM-BK-6: an answer after the session has ended (%s) is told to nobody, also not to the next user', async (_name, isLost) => {
      const hold = holdAnswers('POST', TRANSFERS);
      const { server, user, list, router } = await home({ arrange: (_state, server) => {
        if (isLost) {
          loseAnswers(server, TRANSFERS);
        }
        hold.before(server);
      } });
      await user.click(toFridge(list));
      await pageBecomes(() => expect(server.requestsTo('POST', TRANSFERS)).toHaveLength(1));
      await endSession({ server, router });
      await nextUser({ server, router, user }, '/');
      const next = await homeList();
      expectReady(toFridge(next)); // nothing of theirs is running
      const asked = server.requestsTo('GET', NOTIFICATIONS).length;
      hold.open();
      await vi.advanceTimersByTimeAsync(1000);
      expect(document.body).not.toHaveTextContent(/Moved|not known|Nothing was booked|web\./);
      expect(server.requestsTo('GET', NOTIFICATIONS)).toHaveLength(asked);
    });

  it('W00.8: a lost answer the user did not deal with is not left for the next user', async () => {
    const { server, user, list, router } = await home({ arrange: (_state, server) => loseAnswers(server, TRANSFERS) });
    await user.click(toFridge(list));
    await within(list).findByText(/probably moved/);
    await signOut(user);
    await routeIs(router, (route) => expect(route.name).toBe('login'));
    await nextUser({ server, router, user }, '/');
    expect(cheeseOf(await homeList())).toEqual([]);
  });

  it('W00.8: a move that had not been sent when the session ended is never sent', async () => {
    const hold = holdAnswers('GET', BOOKING_TYPES);
    const { server, user, list, router } = await home({ arrange: (_state, server) => hold.before(server) });
    await user.click(toFridge(list));
    await pageBecomes(() => expect(server.requestsTo('GET', BOOKING_TYPES)).toHaveLength(1));
    await endSession({ server, router });
    await nextUser({ server, router, user }, '/');
    await homeList();
    hold.open();
    await vi.advanceTimersByTimeAsync(1000);
    expect(server.requestsTo('POST', TRANSFERS)).toHaveLength(0);
    expect(document.body).not.toHaveTextContent(/Nothing was booked/);
  });

  it('FM-BK-6: a lost answer is said in the notice area when the user has left the page, and the bell can repeat it', async () => {
    const hold = holdAnswers('POST', TRANSFERS);
    const { user, router } = await home({ path: QUIET, arrange: (_state, server) => {
      loseAnswers(server, TRANSFERS);
      hold.before(server);
    }, inBell: true });
    await user.click(toFridge(await panel()));
    await user.keyboard('{Escape}');
    hold.open();
    expect(await onPage(() => screen.queryByText(/^It is not known whether Cheese was moved/))).toBeInTheDocument();
    expect(router.currentRoute.value.path).toBe(QUIET);
    await user.click(await bell());
    await user.click(toFridge(await panel()));
    await confirmation('Moved: 200 g Cheese');
  });

  it('W00.8: one quick action is one change of the stock, booked or refused', async () => {
    const { user, list, server } = await home();
    const count = (): number => server.requestsTo('GET', SUMMARY).length;
    await pageBecomes(() => expect(count()).toBe(1));
    await user.click(toFridge(list));
    await confirmation('Moved: 200 g Cheese');
    await vi.advanceTimersByTimeAsync((FOLLOW_UPS_MS.at(-1) ?? 0) + 500);
    expect(count()).toBe(2);
    expect(server.requestsTo('GET', NOTIFICATIONS)).toHaveLength(2 * (1 + 1 + FOLLOW_UPS_MS.length));
  });

  it('FM-BK-6: two presses in the same moment book once', async () => {
    const { list, server } = await home();
    const button = toFridge(list);
    button.click();
    button.click();
    await confirmation('Moved: 200 g Cheese');
    await vi.advanceTimersByTimeAsync(500);
    expect(server.requestsTo('POST', TRANSFERS)).toHaveLength(1);
    expect(server.requestsTo('GET', BOOKING_TYPES)).toHaveLength(1);
  });

  it('Q-UX-1: the button is busy until the list shows what became of it', async () => {
    const { user, list, server } = await home();
    const hold = holdAnswers('GET', NOTIFICATIONS);
    hold.before(server);
    await user.click(toFridge(list));
    await confirmation('Moved: 200 g Cheese');
    await vi.advanceTimersByTimeAsync(200);
    expect(document.activeElement).toBe(toFridge(list)); // not returned anywhere yet
    hold.open();
    await pageBecomes(() => expect(cheeseOf(list)).toEqual([]));
    await pageBecomes(() => expect(list).toHaveFocus());
  });

  it('W02.3: a refusal is said where the user pressed, not in the other place too', async () => {
    const { user, list } = await home({ arrange: (_state, server) => server.on('POST', TRANSFERS, () =>
      invalid({ field: 'lines[0].confirmNotFreezable', code: 'NOT_FREEZABLE' })) });
    await user.click(toFridge(list));
    const reason = serverText('server.validation.NOT_FREEZABLE');
    await within(list).findByText(reason);
    await user.click(await bell());
    expect(within(await panel()).queryByText(reason)).toBeNull();
    expect(screen.getAllByText(reason)).toHaveLength(1);
  });

  it('W02.3: an entry somebody else has moved: the reason is said above the list, which is read again', async () => {
    const { user, list, state } = await home();
    move(state, 105, 1);
    await user.click(toFridge(list));
    const message = await goneText(serverText('server.validation.SAME_LOCATION'));
    expect(cheeseOf(list)).toEqual([]);
    await pageBecomes(() => expect(message.closest('[tabindex="-1"]')).toHaveFocus());
    await user.click(within(list).getByRole('button', { name: 'Dismiss message' }));
    await removed(message);
    expect(document.activeElement).not.toBe(document.body);
  });

  it('W02.3, FM-S-2: an entry used up meanwhile: the same', async () => {
    const { user, list, state } = await home();
    const cheese = state.booking.stock.products[2];
    const [entry] = cheese?.entries ?? [];
    removeEntry(state.booking.stock, 105);
    state.booking.closed.set(105, { of: cheese as never, entry: entry as never });
    await user.click(toFridge(list));
    expect(await goneText(serverText('server.error.STOCK_ENTRY_CLOSED'))).toBeInTheDocument();
    expect(cheeseOf(list)).toEqual([]);
  });

  it('FM-BK-12: a refusal that leaves the notification stands at it and can be dismissed', async () => {
    const { user, list, server } = await home({ arrange: (_state, server) => server.on('POST', TRANSFERS, () =>
      invalid({ field: 'lines[0].confirmNotFreezable', code: 'NOT_FREEZABLE' })) });
    const reads = server.requestsTo('GET', NOTIFICATIONS).length;
    await user.click(toFridge(list));
    const reason = serverText('server.validation.NOT_FREEZABLE');
    expect(await within(itemOf(list, 'Cheese')).findByText(reason)).toBeInTheDocument();
    await pageBecomes(() => expect(server.requestsTo('GET', NOTIFICATIONS).length).toBeGreaterThan(reads));
    await switchLanguage(server, user, 'Deutsch');
    expect(within(list).queryByText(reason)).toBeNull();
    const dismiss = within(itemOf(list, 'Cheese')).getByRole('button', { name: 'Meldung schließen' });
    await user.click(dismiss);
    await removed(dismiss);
    expect(document.activeElement).not.toBe(document.body);
  });

  it('FM-BK-4: takes the default key of transfers; without one where it is required, nothing is booked', async () => {
    withBookings([]); // without a dialog for transfers; with one, the next test
    const keys = [{ id: 71, name: 'Tidying', color: '#112233', isDefault: true }];
    const { user, list, server, state } = await home({ arrange: ({ booking }) => {
      Object.assign(booking.types.find(({ bookingType }) => bookingType === 'TRANSFER') ?? {}, { required: true, keys });
    } });
    Object.assign(keys[0] ?? {}, { isDefault: false });
    await user.click(toFridge(list));
    expect(await within(itemOf(list, 'Cheese')).findByText(/needs a key here/)).toBeInTheDocument();
    expect(server.requestsTo('POST', TRANSFERS)).toHaveLength(0);
    Object.assign(keys[0] ?? {}, { isDefault: true });
    await user.click(toFridge(list));
    await confirmation('Moved: 200 g Cheese');
    expect(await sent(server.requestsTo('POST', TRANSFERS)[0])).toMatchObject({ keyId: 71 });
    expect(state.booking.transactions).toHaveLength(1);
  });

  it('FM-BK-4: with a dialog for transfers, a missing key is chosen there', async () => {
    withBookings(['transfer']);
    const { user, list } = await home({ arrange: ({ booking }) => {
      Object.assign(booking.types.find(({ bookingType }) => bookingType === 'TRANSFER') ?? {}, { required: true });
    } });
    await user.click(toFridge(list));
    expect(await openedDialog('transfer')).toBeInTheDocument();
  });

  it('W02.3: without an answer before the booking, nothing was booked', async () => {
    const { user, list, server } = await home({ arrange: (_state, server) =>
      server.on('GET', BOOKING_TYPES, () => Promise.reject(new TypeError('offline'))) });
    await user.click(toFridge(list));
    expect(await within(list).findByText('The server did not answer. Nothing was booked.')).toBeInTheDocument();
    expect(server.requestsTo('POST', TRANSFERS)).toHaveLength(0);
  });

  it('FM-CH-4, W03.6: without a target the dialog of transfers opens with the entry; the focus comes back',
    async () => {
    withBookings(['transfer']);
    const { user, list, server } = await home({ stock: (state) => {
      state.chillAt = {};
    } });
    const button = within(itemOf(list, 'Cheese')).getByRole('button', { name: 'Move: Cheese' });
    await user.click(button);
    const dialog = await openedDialog('transfer');
    expect(JSON.parse(within(dialog).getByRole('status').textContent ?? '')).toMatchObject({ kind: 'transfer', entry: { entry: { id: 105 }, kind: 'FOOD' } });
    expect(new URL(server.requestsTo('GET', STOCK_PATH).at(-1)?.url ?? '').search)
      .toBe('?stockEntryId=105&status=TO_CHILL&grouped=false');
    await user.keyboard('{Escape}');
    await removed(dialog);
    await pageBecomes(() => expect(button).toHaveFocus());
  });

  it('FM-CH-4: without a target and a dialog there is the way to the entry in the stock only', async () => {
    withBookings([]);
    const { list } = await home({ stock: (state) => {
      state.chillAt = {};
    } });
    const cheese = within(itemOf(list, 'Cheese'));
    expect(cheese.queryByRole('button')).toBeNull();
    expect(cheese.getByRole('link', { name: 'Show in stock: Cheese' })).toHaveAttribute('href', '/stock?status=TO_CHILL&search=Cheese');
  });

  it('W02.3: an entry that is not in the stock any more opens no dialog', async () => {
    withBookings(['spoilage']);
    const { user, list, state } = await home();
    removeEntry(state.booking.stock, 101);
    await user.click(within(itemOf(list, 'Milk', 'Expired')).getByRole('button', { name: 'Spoiled: Milk' }));
    expect(await onPage(() => screen.queryByText('Milk: The stock entry is not as reported any more. Nothing was booked.'))).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).toBeNull();
  });

  it('W02.3: a notification that disappears while its action runs takes the focus nowhere', async () => {
    const hold = holdAnswers('POST', TRANSFERS);
    const { user, list, state } = await home({ arrange: (_state, server) => hold.before(server) });
    await user.click(toFridge(list));
    move(state, 105, 1);
    run(state);
    stockChanged();
    await pageBecomes(() => expect(cheeseOf(list)).toEqual([]));
    hold.open();
    await goneText(serverText('server.validation.SAME_LOCATION'));
    await pageBecomes(() => expect(document.activeElement).not.toBe(document.body));
  });

  it('W02.3: without STOCK_BOOK there is no quick action', async () => {
    const { list } = await home({ permissions: HOLDER.filter((permission) => permission !== 'STOCK_BOOK') });
    expect(within(list).getAllByRole('button').map((button) => button.textContent)).toEqual(['Mark all as read']);
  });
});
