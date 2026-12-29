import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { stockChanged } from '@/shared/booking';
import { loseAnswers } from '@/test/booking/bookingServer';
import { confirmation, openedDialog } from '@/test/booking/bookingPages';
import { withBookings } from '@/test/booking/testBookings';
import { onPage, pageBecomes, removed, routeIs } from '@/test/events';
import { jsonResponse, problemResponse, type FakeServer } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import { problem } from '@/test/masterData/masterDataServer';
import {
  announced, bell, endSession, HOLDER, homeList, itemOf, itemsOf, nextUser, panel, QUIET, readText, renderNotified,
} from '@/test/notifications/notificationPages';
import { move, NOTIFICATIONS, READ, run, TRANSFERS, type NotificationState } from '@/test/notifications/notificationsServer';
import { expectBusyWithFocus, holdAnswers, plain, sent } from '@/test/pageActions';
import { removeEntry, stockedEntry } from '@/test/stock/stockServer';
import { REGULAR_REFRESH_MS } from '@/shared/composables/regularRefresh';
import { FOLLOW_UPS_MS } from './source';

const OPEN = 4;
const reads = (server: FakeServer): number => server.requestsTo('GET', NOTIFICATIONS).length;
const show = (state: DocumentVisibilityState): void => {
  vi.spyOn(document, 'visibilityState', 'get').mockReturnValue(state);
  document.dispatchEvent(new Event('visibilitychange'));
};

/** Cheese that lies too warm; the next run reports it. */
function addCheese(state: NotificationState, id = 120): void {
  state.now = `2026-12-26T09:${id - 100}:00Z`;
  const cheese = state.booking.stock.products[2];
  cheese?.entries.push(stockedEntry(id, { id: 3, name: 'Cheese' }, 'Pantry', { amount: 50, unit: cheese.unit }, { chillFrom: '2026-12-26' },
    { statuses: ['TO_CHILL'] }));
}

const reported = (id: number, name: string, createdAt: string) => ({ id, type: 'TO_CHILL', createdAt, read: false, product: { id: 3, name } });

async function openedBell(options: Parameters<typeof renderNotified>[0] = {}) {
  const app = await renderNotified({ path: QUIET, ...options });
  const button = await bell();
  await pageBecomes(() => expect(plain(button.getAttribute('aria-label'))).not.toMatch(/none|keine/));
  await app.user.click(button);
  return { ...app, button, list: await panel() };
}

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'], shouldAdvanceTime: true });
});
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe('bell (W00.5, FM-N-1, FM-N-2)', () => {
  it('W00.5: says how many notifications are unread, as the server counts them', async () => {
    const { server } = await renderNotified({ path: QUIET });
    expect(await bell(OPEN)).toHaveAttribute('aria-expanded', 'false');
    expect(document.querySelector('.notification-bell__count')).toHaveTextContent('4');
    const [list, unread] = server.requestsTo('GET', NOTIFICATIONS).map(({ url }) => new URL(url).search);
    expect(list).toBe('?size=100');
    expect(new URLSearchParams(unread).get('unread')).toBe('true');
    expect(unread).not.toContain('since');
  });

  it('W00.5: is not there without STOCK_READ, and nothing is asked', async () => {
    const { server } = await renderNotified({ path: QUIET, permissions: ['MASTERDATA_READ'] });
    expect(document.querySelector('[data-reserved="W00.5"]')).toBeEmptyDOMElement();
    expect(reads(server)).toBe(0);
  });

  it('FM-N-1: tells each type in words, with links to the product and its stock', async () => {
    const { list } = await openedBell();
    const texts = itemsOf(list);
    expect(texts).toHaveLength(OPEN);
    expect(texts).toEqual(expect.arrayContaining([
      expect.stringContaining('Milk Expired new 1,000 ml, Fridge Expired, use by 12/20/2026 Reported 12/26/2026'),
      expect.stringContaining('Milk Expiring soon new 500 ml, Fridge Expires soon, use by 12/29/2026'),
      expect.stringContaining('Milk Below minimum stock new 1,500 ml missing: 500 ml in stock, minimum 2,000 ml'),
      expect.stringContaining('Cheese To chill new 200 g, Pantry To be chilled since 12/26/2026'),
    ]));
    const cheese = within(itemOf(list, 'Cheese'));
    expect(cheese.getByRole('link', { name: 'Cheese' })).toHaveAttribute('href', '/products/3');
    expect(cheese.getByRole('link', { name: 'Show in stock: Cheese' })).toHaveAttribute('href', '/stock?status=TO_CHILL&search=Cheese');
  });

  it('FM-N-1: tells them in German; a best-before date is not called a use-by date', async () => {
    const { list } = await openedBell({ german: true, stock: ({ booking }) => {
      booking.stock.products[0]?.entries.forEach((entry) => Object.assign(entry, { dueType: 'BEST_BEFORE' }));
      Object.assign(booking.stock.products[0]?.minimumStock ?? {}, { incomplete: true });
    } });
    expect(itemsOf(list)).toEqual(expect.arrayContaining([
      expect.stringContaining(
        'Milk Abgelaufen neu 1.000 ml, Fridge Abgelaufen, mindestens haltbar bis 20.12.2026 Gemeldet 26.12.2026'),
      expect.stringContaining('500 ml, Fridge Läuft bald ab, mindestens haltbar bis 29.12.2026'),
      expect.stringContaining('Es fehlen 1.500 ml, vielleicht weniger: 500 ml vorrätig, Mindestbestand 2.000 ml.'),
      expect.stringContaining('Zu kühlen neu 200 g, Pantry Zu kühlen seit 26.12.2026'),
    ]));
  });

  it('FM-S-6: says that less may be missing when stock of a related product could not be converted', async () => {
    const { list } = await openedBell({ stock: ({ booking }) => {
      Object.assign(booking.stock.products[0]?.minimumStock ?? {}, { incomplete: true });
    } });
    expect(plain(itemOf(list, 'Below minimum').textContent)).toContain('1,500 ml missing, perhaps less');
  });

  it('FM-N-1: a notification without details, or of a type of a later version, is called what it is', async () => {
    const { list } = await openedBell({ arrange: (_state, server) => server.on('GET', NOTIFICATIONS, () => new Response(JSON.stringify({
      content: [{ id: 9, type: 'UNMAPPED_INGREDIENTS', createdAt: '2026-12-26T08:00:00Z', read: false },
        { id: 8, type: 'TO_CHILL', createdAt: '2026-12-26T08:00:00Z', read: false, product: { id: 3, name: 'Cheese' } }],
      page: 0, size: 100, totalElements: 2 }), { headers: { 'Content-Type': 'application/json' } })) });
    expect(itemsOf(list)[0]).toContain('Ingredients without product new Reported');
    expect(itemsOf(list)[1]).toContain('Cheese To chill new Reported');
    expect(within(list).queryByRole('button')).toBeNull();
  });

  it('FM-N-2: what the panel shows is read, stays marked as new until it closes, and the number goes down', async () => {
    const { server, state, user, button, list } = await openedBell();
    await bell(0);
    expect(state.read).toEqual(new Set([1, 2, 3, 4]));
    expect(within(list).getAllByText('new')).toHaveLength(OPEN);
    expect(document.querySelector('.notification-bell__count')).toBeNull();
    await user.click(button);
    await removed(list);
    const marks = server.requests.filter(({ method }) => method === 'POST').length;
    await user.click(button);
    expect(within(await panel()).queryByText('new')).toBeNull();
    expect(server.requests.filter(({ method }) => method === 'POST')).toHaveLength(marks);
  });

  it('FM-N-2: a mark that fails leaves the number, is no message and is made once per opening', async () => {
    const { server, user, button } = await openedBell({ arrange: (_state, server) =>
      server.on('POST', READ, () => problemResponse(500, 'INTERNAL_ERROR', 'Internal error.')) });
    await pageBecomes(() => expect(server.requestsTo('POST', READ)).toHaveLength(1));
    await pageBecomes(() => expect(reads(server)).toBe(4));
    expect(await bell(OPEN)).toBe(button);
    expect(screen.queryByRole('alert')).toBeNull();
    await user.click(button);
    await user.click(button);
    await pageBecomes(() => expect(server.requestsTo('POST', READ)).toHaveLength(2));
  });

  it('W00.5, D70 (a): what the panel shows is marked by its ids in one request; the others are not', async () => {
    const { server, state } = await openedBell({ stock: ({ booking }) => {
      const [milk] = booking.stock.products;
      for (let id = 200; id < 206; id += 1) {
        milk?.entries.push(stockedEntry(id, { id: 1, name: 'Milk' }, 'Fridge', { amount: 1, unit: milk.unit }, {}, { statuses: ['EXPIRED'] }));
      }
    } });
    expect(await bell(2)).toBeInTheDocument();
    expect(server.requestsTo('POST', READ)).toHaveLength(1);
    expect(state.read).toEqual(new Set([1, 2, 3, 4, 5, 6, 7, 8]));
  });

  it('W00.5: marks refused because of another request of the same user (409) leave the number, too', async () => {
    const { server } = await openedBell({ arrange: (_state, server) =>
      server.on('POST', READ, () => problem(409, 'CONCURRENT_MODIFICATION')) });
    await pageBecomes(() => expect(reads(server)).toBe(4));
    expect(await bell(OPEN)).toBeInTheDocument();
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('W00.5: shows the newest eight and leads to the start page for the others', async () => {
    const { list, router, user } = await openedBell({ stock: ({ booking }) => {
      const [milk] = booking.stock.products;
      for (let id = 200; id < 206; id += 1) {
        milk?.entries.push(stockedEntry(id, { id: 1, name: 'Milk' }, 'Fridge', { amount: 1, unit: milk.unit }, { dueDate: '2026-12-01' },
          { statuses: ['EXPIRED'] }));
      }
    } });
    expect(itemsOf(list)).toHaveLength(8);
    expect(await bell(2)).toBeInTheDocument();
    await user.click(within(list).getByRole('link', { name: 'On the start page: 2 more' }));
    await routeIs(router, (route) => expect(route.name).toBe('home'));
    expect(document.querySelector('#notifications-panel')).toBeNull();
    expect(document.activeElement).not.toBe(document.body);
  });

  it('W00.5: says that there is nothing to report', async () => {
    const { user } = await renderNotified({ path: QUIET, stock: ({ booking }) => {
      booking.stock.products = [];
    } });
    await user.click(await bell(0));
    expect(await panel()).toHaveTextContent('There is nothing to report.');
  });

  it('Q-UX-1: works with the keyboard alone: Enter opens, Escape and leaving close, the focus returns', async () => {
    const { user } = await renderNotified({ path: QUIET });
    const button = await bell(OPEN);
    button.focus();
    await user.keyboard('{Enter}');
    const list = await panel();
    expect(list).toHaveFocus();
    expect(button).toHaveAttribute('aria-controls', list.id);
    await user.tab();
    expect(list).toContainElement(document.activeElement as HTMLElement);
    await user.keyboard('{Escape}');
    await removed(list);
    expect(button).toHaveFocus();
    await user.keyboard('{Enter}');
    const again = await panel();
    screen.getByRole('button', { name: /User menu/ }).focus();
    await removed(again);
  });

  it('W00.5: a link to the page that is open already keeps the focus on the bell', async () => {
    const { list, router, user, button } = await openedBell({ path: '/stock' });
    await user.click(within(itemOf(list, 'Cheese')).getByRole('link', { name: /Show in stock/ }));
    await routeIs(router, (route) => expect(route.query.status).toBe('TO_CHILL'));
    expect(document.querySelector('#notifications-panel')).toBeNull();
    expect(button).toHaveFocus();
  });
});

/** The two requests of the next reading are answered as things are when they come, but only once this is called. */
function holdNextReading(server: FakeServer): () => void {
  const answer = server.handlerFor('GET', NOTIFICATIONS);
  let open = (): void => undefined;
  const gate = new Promise<void>((resolve) => {
    open = resolve;
  });
  let held = 2;
  server.on('GET', NOTIFICATIONS, async (request) => {
    const response = await answer(request);
    held -= 1;
    if (held >= 0) {
      await gate;
    }
    return response;
  });
  return () => open();
}

describe('when the notifications are read again (W00.5)', () => {
  it('FM-N-1: after a change of the stock at once and twice shortly after, however many changes there were', async () => {
    const { server } = await renderNotified({ path: QUIET });
    await bell(OPEN);
    const before = reads(server);
    stockChanged();
    await pageBecomes(() => expect(reads(server)).toBe(before + 2));
    stockChanged();
    await pageBecomes(() => expect(reads(server)).toBe(before + 4));
    await vi.advanceTimersByTimeAsync((FOLLOW_UPS_MS.at(-1) ?? 0) + 500);
    await pageBecomes(() => expect(reads(server)).toBe(before + 8));
    await vi.advanceTimersByTimeAsync(30_000);
    expect(reads(server)).toBe(before + 8);
  });

  it('W00.5: a change during a reading is followed by exactly one more', async () => {
    const hold = holdAnswers('GET', NOTIFICATIONS);
    const { server } = await renderNotified({ path: QUIET, arrange: (_state, server) => hold.before(server) });
    await pageBecomes(() => expect(reads(server)).toBe(2));
    stockChanged();
    stockChanged();
    expect(reads(server)).toBe(2);
    hold.open();
    await pageBecomes(() => expect(reads(server)).toBe(4));
  });

  it('W00.5: new ones are announced politely and once, not those of the first reading', async () => {
    const { server, state } = await renderNotified({ path: QUIET, stock: ({ booking }) => removeEntry(booking.stock, 105) });
    await bell(3);
    await vi.advanceTimersByTimeAsync(500);
    expect(announced()).toBe('');
    addCheese(state);
    run(state);
    await vi.advanceTimersByTimeAsync(REGULAR_REFRESH_MS);
    await bell(4);
    await pageBecomes(() => expect(announced()).toBe('New notification: Cheese, 50 g, Pantry: To be chilled since 12/26/2026'));
    const region = document.querySelector('.notification-bell [aria-live]');
    expect(region).toHaveAttribute('aria-live', 'polite');
    let changes = 0;
    const observer = new MutationObserver(() => {
      changes += 1;
    });
    observer.observe(region as Element, { childList: true, characterData: true, subtree: true });
    const before = reads(server);
    await vi.advanceTimersByTimeAsync(REGULAR_REFRESH_MS + 1000);
    await pageBecomes(() => expect(reads(server)).toBeGreaterThan(before));
    observer.disconnect();
    expect(changes).toBe(0);
  });

  it('W00.5: several new ones are announced by their number, and read when the panel is open', async () => {
    const { state } = await openedBell({ stock: ({ booking }) => {
      booking.stock.products = booking.stock.products.slice(0, 2);
    } });
    await bell(0);
    state.now = '2026-12-26T09:00:00Z';
    const [milk] = state.booking.stock.products;
    for (const id of [130, 131]) {
      milk?.entries.push(stockedEntry(id, { id: 1, name: 'Milk' }, 'Fridge', { amount: 5, unit: milk.unit }, {}, { statuses: ['EXPIRED'] }));
    }
    run(state);
    await vi.advanceTimersByTimeAsync(REGULAR_REFRESH_MS);
    await pageBecomes(() => expect(announced()).toBe('New notifications: 2'));
    await pageBecomes(() => expect(state.read.size).toBe(5));
    await bell(0);
  });

  it('W00.5: reads nothing while the tab is hidden, and at once when it is seen again', async () => {
    const { server } = await renderNotified({ path: QUIET });
    await bell(OPEN);
    const before = reads(server);
    show('hidden');
    stockChanged();
    await vi.advanceTimersByTimeAsync(2 * REGULAR_REFRESH_MS);
    expect(reads(server)).toBe(before);
    show('visible');
    await pageBecomes(() => expect(reads(server)).toBe(before + 2));
  });

  it('W00.5: reads nothing after the session has ended', async () => {
    const { server, router } = await renderNotified({ path: QUIET });
    await bell(OPEN);
    await endSession({ server, router });
    const after = reads(server);
    stockChanged();
    show('visible');
    await vi.advanceTimersByTimeAsync(2 * REGULAR_REFRESH_MS);
    expect(reads(server)).toBe(after);
  });

  it('W00.5: leaves nothing for the next user, not even a reading that is still running', async () => {
    const { server, session, router, user } = await openedBell({ path: '/' });
    await bell(0);
    const hold = holdAnswers('GET', NOTIFICATIONS);
    const seen = server.handlerFor('GET', NOTIFICATIONS);
    hold.before(server);
    const before = reads(server);
    stockChanged(); // a reading that is still running when the session ends
    await pageBecomes(() => expect(reads(server)).toBe(before + 2));
    server.user = null;
    await session.expire();
    await router.push('/login');

    // what the next user gets is held: nothing of the user before is there meanwhile
    const next = holdAnswers('GET', NOTIFICATIONS);
    const found = [reported(50, 'Cheese', '2026-12-25T09:00:00Z')];
    server.on('GET', NOTIFICATIONS, async (request) => jsonResponse({ ...await (await seen(request)).json() as object,
      content: found, totalElements: found.length }));
    next.before(server);
    await nextUser({ server, router, user }, QUIET);
    const button = await onPage(() => screen.queryByRole('button', { name: 'Notifications' }));
    await pageBecomes(() => expect(reads(server)).toBe(before + 4)); // does not wait for the reading of the user before
    hold.open();
    await vi.advanceTimersByTimeAsync(500);
    expect(button).toHaveAccessibleName('Notifications');
    await user.click(button);
    expect(itemsOf(await panel())).toEqual([]);
    next.open();
    await pageBecomes(() => expect(itemsOf(document.body).filter((text) => text.startsWith('Cheese'))).toHaveLength(1));
    await vi.advanceTimersByTimeAsync(500);
    expect(announced()).toBe(''); // the first reading of this user
    found.unshift(reported(51, 'Flour', '2026-12-25T10:00:00Z')); // new, though older than what the user before has seen
    await vi.advanceTimersByTimeAsync(REGULAR_REFRESH_MS);
    await pageBecomes(() => expect(announced()).toMatch(/^New notification: Flour/));
  });

  it('W00.5: as long as nothing has been read, the bell names no number, also after a failure', async () => {
    const hold = holdAnswers('GET', NOTIFICATIONS);
    const { server } = await renderNotified({ path: QUIET, arrange: (_state, server) => {
      server.on('GET', NOTIFICATIONS, () => problem(503, 'INTERNAL_ERROR'));
      hold.before(server);
    } });
    const button = await onPage(() => screen.queryByRole('button', { name: 'Notifications' }));
    hold.open();
    await vi.advanceTimersByTimeAsync(1000);
    expect(button).toHaveAccessibleName('Notifications');
    await switchLanguage(server, userEvent.setup({ delay: null }), 'Deutsch');
    expect(button).toHaveAccessibleName('Benachrichtigungen');
  });

  it('W00.5: an old one that comes into the hundred read because a newer one has gone is not announced', async () => {
    const { state } = await renderNotified({ path: QUIET, stock: ({ booking }) => {
      const [milk] = booking.stock.products;
      for (let id = 200; id < 300; id += 1) {
        milk?.entries.push(stockedEntry(id, { id: 1, name: 'Milk' }, 'Fridge', { amount: 1, unit: milk.unit }, {}, { statuses: ['EXPIRED'] }));
      }
    } });
    await bell(104);
    for (const id of [200, 201, 202]) {
      removeEntry(state.booking.stock, id);
    }
    run(state);
    await vi.advanceTimersByTimeAsync(REGULAR_REFRESH_MS);
    await bell(101);
    await vi.advanceTimersByTimeAsync(500);
    expect(announced()).toBe('');
  });

  it('W00.5: one that was read elsewhere is not announced', async () => {
    const { state, server } = await renderNotified({ path: QUIET, stock: ({ booking }) => removeEntry(booking.stock, 105) });
    await bell(3);
    addCheese(state);
    run(state);
    state.read.add(4);
    const before = reads(server);
    await vi.advanceTimersByTimeAsync(REGULAR_REFRESH_MS + 500);
    await pageBecomes(() => expect(reads(server)).toBe(before + 2));
    await vi.advanceTimersByTimeAsync(500);
    expect(announced()).toBe('');
  });

  it('W00.5: what follows a change of the stock in this tab is not announced; what comes later is', async () => {
    const { state } = await renderNotified({ path: QUIET, stock: ({ booking }) => removeEntry(booking.stock, 105) });
    await bell(3);
    addCheese(state);
    stockChanged();
    await vi.advanceTimersByTimeAsync((FOLLOW_UPS_MS[0] ?? 0) + 500);
    run(state);
    await vi.advanceTimersByTimeAsync(FOLLOW_UPS_MS.at(-1) ?? 0);
    await bell(4);
    await vi.advanceTimersByTimeAsync(500);
    expect(announced()).toBe('');
    addCheese(state, 121);
    run(state);
    await vi.advanceTimersByTimeAsync(REGULAR_REFRESH_MS);
    await pageBecomes(() => expect(announced()).toMatch(/^New notification: Cheese/));
  });

  it('W00.5: the usual order: the server has compared before the first follow-up, and what it found is not announced', async () => {
    const { state } = await renderNotified({ path: QUIET, stock: ({ booking }) => removeEntry(booking.stock, 105) });
    await bell(3);
    stockChanged();
    await vi.advanceTimersByTimeAsync(300);
    addCheese(state);
    run(state);
    await bell(4);
    await vi.advanceTimersByTimeAsync((FOLLOW_UPS_MS.at(-1) ?? 0) + 500);
    expect(announced()).toBe('');
  });

  it('W00.5: what others caused while the tab was hidden is announced, also when it was hidden right after an own change', async () => {
    const { state } = await renderNotified({ path: QUIET, stock: ({ booking }) => removeEntry(booking.stock, 105) });
    await bell(3);
    stockChanged();
    await vi.advanceTimersByTimeAsync((FOLLOW_UPS_MS[0] ?? 0) + 500);
    show('hidden');
    await vi.advanceTimersByTimeAsync(60 * 60_000);
    addCheese(state);
    addCheese(state, 121);
    run(state);
    show('visible');
    await pageBecomes(() => expect(announced()).toBe('New notifications: 2'));
  });

  it('W00.5: a last follow-up that fails ends the silence, too', async () => {
    const { state, server } = await renderNotified({ path: QUIET, stock: ({ booking }) => removeEntry(booking.stock, 105) });
    await bell(3);
    stockChanged();
    await vi.advanceTimersByTimeAsync((FOLLOW_UPS_MS[0] ?? 0) + 500);
    const answer = server.handlerFor('GET', NOTIFICATIONS);
    const before = reads(server);
    server.on('GET', NOTIFICATIONS, () => problem(503, 'INTERNAL_ERROR'));
    await vi.advanceTimersByTimeAsync(FOLLOW_UPS_MS.at(-1) ?? 0);
    expect(reads(server)).toBe(before + 2);
    server.on('GET', NOTIFICATIONS, answer);
    addCheese(state);
    run(state);
    await vi.advanceTimersByTimeAsync(REGULAR_REFRESH_MS);
    await pageBecomes(() => expect(announced()).toMatch(/^New notification: Cheese/));
  });

  it('W00.5: a reading that is still running at the last follow-up does not end the silence before the one after it', async () => {
    const { state, server } = await renderNotified({ path: QUIET, stock: ({ booking }) => removeEntry(booking.stock, 105) });
    await bell(3);
    stockChanged();
    await vi.advanceTimersByTimeAsync(300);
    const open = holdNextReading(server);
    const before = reads(server);
    await vi.advanceTimersByTimeAsync(FOLLOW_UPS_MS[0] ?? 0);
    expect(reads(server)).toBe(before + 2);
    addCheese(state);
    run(state);
    await vi.advanceTimersByTimeAsync(FOLLOW_UPS_MS.at(-1) ?? 0);
    expect(reads(server)).toBe(before + 2);
    open();
    await bell(4);
    await vi.advanceTimersByTimeAsync(500);
    expect(announced()).toBe('');
  });

  it('W00.5: the end of the silence of one change does not end that of the next', async () => {
    const { state, server } = await renderNotified({ path: QUIET, stock: ({ booking }) => removeEntry(booking.stock, 105) });
    await bell(3);
    stockChanged();
    await vi.advanceTimersByTimeAsync((FOLLOW_UPS_MS[0] ?? 0) + 500);
    const open = holdNextReading(server);
    const before = reads(server);
    await vi.advanceTimersByTimeAsync((FOLLOW_UPS_MS.at(-1) ?? 0) - 1000);
    expect(reads(server)).toBe(before + 2); // the last follow-up of the first change runs
    stockChanged();
    addCheese(state);
    run(state);
    open();
    await bell(4);
    await vi.advanceTimersByTimeAsync(500);
    expect(announced()).toBe('');
  });

  it('W00.5: a reading that fails is said in the panel only; what was read stays, and "try again" reads it', async () => {
    const { server, user, button } = await renderNotified({ path: QUIET }).then(async (app) => ({ ...app, button: await bell(OPEN) }));
    const answer = server.handlerFor('GET', NOTIFICATIONS);
    server.on('GET', NOTIFICATIONS, () => Promise.reject(new TypeError('offline')));
    for (let round = 0; round < 3; round += 1) {
      const before = reads(server);
      await vi.advanceTimersByTimeAsync(REGULAR_REFRESH_MS + 500);
      await pageBecomes(() => expect(reads(server)).toBe(before + 2));
    }
    expect(screen.queryByRole('alert')).toBeNull();
    await user.click(button);
    const list = await panel();
    expect(within(list).getByRole('alert')).toHaveTextContent('The notifications could not be loaded.');
    expect(itemsOf(list)).toHaveLength(OPEN);
    server.on('GET', NOTIFICATIONS, answer);
    await user.click(within(list).getByRole('button', { name: 'Try again' }));
    await pageBecomes(() => expect(within(list).queryByRole('alert')).toBeNull());
    await pageBecomes(() => expect(list).toHaveFocus());
  });
});

describe('quick actions of the bell (W00.5, FM-CH-4)', () => {
  const move105 = (list: HTMLElement): HTMLElement => within(itemOf(list, 'Cheese')).getByRole('button', { name: 'To Fridge: Cheese' });

  it('FM-CH-4, FM-BK-6: "to the fridge" moves the whole entry at once, and the notification goes', async () => {
    const { server, state, user, list } = await openedBell();
    await user.click(move105(list));
    await confirmation('Moved: 200 g Cheese');
    const [request] = server.requestsTo('POST', TRANSFERS);
    expect(await sent(request)).toEqual({ lines: [{ stockEntryId: 105, locationId: 1 }] });
    expect(request?.headers.get('Idempotency-Key')).toMatch(/^[0-9a-f-]{36}$/);
    await pageBecomes(() => expect(itemsOf(list)).toHaveLength(OPEN - 1));
    expect(list).toHaveFocus();
    run(state);
    await vi.advanceTimersByTimeAsync((FOLLOW_UPS_MS.at(-1) ?? 0) + 500);
    expect(itemsOf(list)).toHaveLength(OPEN - 1);
  });

  it('Q-UX-5: undone, the notification is back', async () => {
    const { state, user, list } = await openedBell();
    await user.click(move105(list));
    await confirmation('Moved: 200 g Cheese');
    run(state);
    await user.click(screen.getByRole('button', { name: 'Undo' }));
    await confirmation('Undone.');
    run(state);
    await vi.advanceTimersByTimeAsync((FOLLOW_UPS_MS.at(-1) ?? 0) + 500);
    await user.click(await bell(1));
    expect(itemsOf(await panel()).filter((text) => text.startsWith('Cheese'))).toHaveLength(1);
  });

  it('W00.5, FM-CH-4: until the server resolves it, what the user has dealt with is neither shown nor counted', async () => {
    const { user } = await renderNotified({ path: '/' });
    await bell(OPEN);
    await user.click(within(itemOf(await homeList(), 'Cheese')).getByRole('button', { name: 'To Fridge: Cheese' }));
    expect(await bell(OPEN - 1)).toBeInTheDocument(); // no run of the server yet
  });

  it('W00.5: what the user has dealt with does not count among those the panel does not show, either', async () => {
    const { user } = await openedBell({ stock: ({ booking }) => {
      const [milk] = booking.stock.products;
      for (let id = 200; id < 206; id += 1) {
        milk?.entries.unshift(stockedEntry(id, { id: 1, name: 'Milk' }, 'Fridge', { amount: 1, unit: milk.unit }, {}, { statuses: ['EXPIRED'] }));
      }
    }, path: '/' });
    expect(within(await panel()).getByText('On the start page: 2 more')).toBeInTheDocument();
    await user.click(within(document.querySelector('#home-notifications') as HTMLElement).getByRole('button', { name: 'Show all (10)' }));
    await user.click(within(itemOf(await homeList(), 'Cheese')).getByRole('button', { name: 'To Fridge: Cheese' }));
    await confirmation('Moved: 200 g Cheese');
    await user.click(await bell());
    await pageBecomes(() => expect(screen.getByText('On the start page: 1 more')).toBeInTheDocument());
  });

  it('FM-N-1: a minimum stock that is reached again: its notification is neither shown nor counted before the next run', async () => {
    const { state } = await renderNotified({ path: '/' });
    await bell(OPEN);
    Object.assign(state.booking.stock.products[0] ?? {}, { statuses: [] });
    stockChanged();
    await bell(OPEN - 1);
    expect(itemsOf(await homeList()).filter((text) => text.includes('Below minimum'))).toEqual([]);
  });

  it('W19: with its dialog, an expired entry is spoiled and an expiring one consumed; afterwards the focus is on the bell', async () => {
    withBookings(['spoilage', 'consumption'], () => undefined);
    const { user, list, button } = await openedBell();
    expect(within(itemOf(list, 'Expiring soon')).getByRole('button')).toHaveAccessibleName('Consume: Milk');
    expect(within(itemOf(list, 'Below minimum')).queryByRole('button')).toBeNull();
    await user.click(within(itemOf(list, 'Expired')).getByRole('button', { name: 'Spoiled: Milk' }));
    const dialog = await openedDialog('spoilage');
    expect(JSON.parse(within(dialog).getByRole('status').textContent ?? '')).toMatchObject({ kind: 'spoilage', entry: { entry: { id: 101 } } });
    expect(document.querySelector('#notifications-panel')).toBeNull();
    await user.keyboard('{Escape}');
    await removed(dialog);
    await pageBecomes(() => expect(button).toHaveFocus());
  });

  it('W00.5: when the user has left the panel, a refusal is said in the notice area', async () => {
    const hold = holdAnswers('POST', TRANSFERS);
    const { user, list, state } = await openedBell({ arrange: (_state, server) => hold.before(server) });
    await user.click(move105(list));
    const running = await onPage(() => within(list).queryByRole('button', { name: 'To Fridge: Cheese' }));
    await pageBecomes(() => expectBusyWithFocus(running));
    await user.keyboard('{Escape}');
    removeEntry(state.booking.stock, 105);
    hold.open();
    expect(await onPage(() => screen.queryByText(/^The notification for Cheese was not dealt with: ./))).toBeInTheDocument();
  });

  it('FM-BK-6: after a lost answer the closed bell keeps the key for the same request', async () => {
    const { server, user, list, button } = await openedBell({ arrange: (_state, server) => loseAnswers(server, TRANSFERS) });
    server.on('GET', NOTIFICATIONS, () => Promise.reject(new TypeError('offline')));
    await user.click(move105(list));
    expect(await within(list).findByText(/it is booked only once/)).toBeInTheDocument();
    await user.keyboard('{Escape}');
    await user.click(button);
    const again = await panel();
    expect(within(again).getByText(/it is booked only once/)).toBeInTheDocument();
    await user.click(move105(again));
    await confirmation('Moved: 200 g Cheese');
    const [first, second] = server.requestsTo('POST', TRANSFERS);
    expect(second?.headers.get('Idempotency-Key')).toBe(first?.headers.get('Idempotency-Key'));
    expect(await sent(second)).toEqual(await sent(first));
  });

  it('FM-BK-6: one kept after a lost answer is shown beyond the newest eight, is not new, and counts among the others', async () => {
    const { state, user, list } = await openedBell({ path: '/', stock: ({ booking }) => {
      const [milk] = booking.stock.products;
      for (let id = 200; id < 210; id += 1) {
        milk?.entries.push(stockedEntry(id, { id: 1, name: 'Milk' }, 'Fridge', { amount: 1, unit: milk.unit }, {}, { statuses: ['EXPIRED'] }));
      }
    }, arrange: (_state, server) => loseAnswers(server, TRANSFERS) });
    expect(within(list).getByText('On the start page: 6 more')).toBeInTheDocument();
    const page = await homeList();
    await user.click(within(page).getByRole('button', { name: 'Show all (14)' }));
    await user.click(move105(page));
    await within(page).findByText(/probably moved/);
    run(state);
    stockChanged();
    await vi.advanceTimersByTimeAsync(500);
    await user.click(await bell());
    const again = await panel();
    expect(itemsOf(again)).toHaveLength(9);
    expect(readText(itemOf(again, 'Cheese'))).not.toContain(' new ');
    expect(within(again).getByText('On the start page: 5 more')).toBeInTheDocument();
    await user.keyboard('{Escape}');
    await user.click(within(page).getByRole('button', { name: 'Show fewer' }));
    expect(itemsOf(page)).toHaveLength(7);
    expect(itemOf(page, 'Cheese')).toBeInTheDocument();
  });

  it('W00.5: without STOCK_BOOK there is no quick action', async () => {
    const { list } = await openedBell({ permissions: HOLDER.filter((permission) => permission !== 'STOCK_BOOK') });
    expect(within(list).queryByRole('button')).toBeNull();
    expect(itemsOf(list)).toHaveLength(OPEN);
  });

  it('Q-I18N-3: a refusal of the server is said above the list once its notification is gone', async () => {
    const { server, user, list, button, state } = await openedBell();
    move(state, 105, 1); // somebody else was faster
    await user.click(move105(list));
    // gone from the list, which says it above it
    await within(list).findByText(/^Cheese: /);
    expect(itemsOf(list)).toHaveLength(OPEN - 1);
    await pageBecomes(() => expect(document.activeElement?.textContent).toMatch(/^Cheese: /));
    await user.keyboard('{Escape}');
    expect(button).toHaveFocus();
    await user.click(button);
    expect(within(await panel()).queryByText(/^Cheese: /)).toBeNull(); // read, and gone with the panel
    await switchLanguage(server, user, 'Deutsch');
    expect(await bell(0)).toHaveAccessibleName('Benachrichtigungen, keine ungelesen');
  });
});
