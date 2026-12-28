import { screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { FOLLOW_UPS_MS, REFRESH_INTERVAL_MS } from '@/app/notifications/source';
import { stockChanged } from '@/shared/booking';
import { BOOKING_TYPES, loseAnswers } from '@/test/booking/bookingServer';
import { confirmation, openedDialog } from '@/test/booking/bookingPages';
import { withBookings } from '@/test/booking/testBookings';
import { onPage, pageBecomes, removed } from '@/test/events';
import { switchLanguage } from '@/test/languageSwitch';
import { invalid, problem, serverText } from '@/test/masterData/masterDataServer';
import { bell, homeList, HOLDER, itemOf, itemsOf, renderNotified } from '@/test/notifications/notificationPages';
import { move, NOTIFICATIONS, readOf, run, TRANSFERS } from '@/test/notifications/notificationsServer';
import { expectBusyWithFocus, expectReady, holdAnswers, sent } from '@/test/pageActions';
import { removeEntry, STOCK_PATH, stockedEntry } from '@/test/stock/stockServer';

const toFridge = (list: HTMLElement): HTMLElement => within(itemOf(list, 'Cheese')).getByRole('button', { name: 'To Fridge: Cheese' });
const cheeseOf = (list: HTMLElement): string[] => itemsOf(list).filter((text) => text.startsWith('Cheese'));
const goneText = (text: string) => onPage(() => screen.queryByText((shown) => shown.startsWith('Cheese: ') && shown.includes(text)));

async function home(options: Parameters<typeof renderNotified>[0] = {}) {
  const app = await renderNotified(options);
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

  it('FM-N-2: when marking fails the user is told, and can try again', async () => {
    const { user, list, server } = await home();
    server.on('POST', readOf(1), () => Promise.reject(new TypeError('offline')));
    await user.click(within(list).getByRole('button', { name: 'Mark all as read' }));
    expect(await onPage(() => screen.queryByRole('alert'))).toBeInTheDocument();
    await pageBecomes(() => expectReady(within(list).getByRole('button', { name: 'Mark all as read' })));
  });

  it('W02.3: shows the first six, all on demand, and says how many older ones there are beyond the hundred read', async () => {
    const { list, user } = await home({ stock: ({ booking }) => {
      const [milk] = booking.stock.products;
      for (let id = 200; id < 300; id += 1) {
        milk?.entries.push(stockedEntry(id, { id: 1, name: 'Milk' }, 'Fridge', { amount: 1, unit: milk.unit }, {}, { statuses: ['EXPIRED'] }));
      }
    } });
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
    await vi.advanceTimersByTimeAsync(REFRESH_INTERVAL_MS + 500);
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
    const message = await within(list).findByText(/not known whether this was booked/);
    await pageBecomes(() => expect(message.closest('[tabindex="-1"]')).toHaveFocus());
    await user.click(toFridge(list));
    await confirmation('Moved: 200 g Cheese');
    const [first, second] = server.requestsTo('POST', TRANSFERS);
    expect(second?.headers.get('Idempotency-Key')).toBe(first?.headers.get('Idempotency-Key'));
    expect(await sent(second)).toEqual(await sent(first));
    expect(server.requestsTo('GET', BOOKING_TYPES)).toHaveLength(1);
    expect(state.booking.transactions).toHaveLength(1);
  });

  it('FM-BK-6: a lost answer of a move that was booked: the list read again has the notification no more', async () => {
    const { user, list } = await home({ arrange: (_state, server) => loseAnswers(server, TRANSFERS) });
    await user.click(toFridge(list));
    await pageBecomes(() => expect(cheeseOf(list)).toEqual([]));
    expect(within(list).queryByRole('alert')).toBeNull();
    await pageBecomes(() => expect(list).toHaveFocus());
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

  it('FM-CH-4: without a target the dialog of transfers opens with the entry; the focus comes back', async () => {
    withBookings(['transfer']);
    const { user, list, server } = await home({ stock: (state) => {
      state.chillAt = {};
    } });
    const button = within(itemOf(list, 'Cheese')).getByRole('button', { name: 'Move: Cheese' });
    await user.click(button);
    const dialog = await openedDialog('transfer');
    expect(JSON.parse(within(dialog).getByRole('status').textContent ?? '')).toMatchObject({ kind: 'transfer', entry: { entry: { id: 105 }, kind: 'FOOD' } });
    expect(new URL(server.requestsTo('GET', STOCK_PATH).at(-1)?.url ?? '').search).toBe('?q=Cheese&status=TO_CHILL&grouped=false&size=500');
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
