import { screen, within } from '@testing-library/vue';
import { describe, expect, it, onTestFinished, vi } from 'vitest';
import type { Permission } from '@/api';
import { defineFeature } from '@/app/features/feature';
import { FEATURES } from '@/app/features/registry';
import { stockChanged } from '@/shared/booking';
import { confirmation, openedDialog } from '@/test/booking/bookingPages';
import { withBookings } from '@/test/booking/testBookings';
import { appeared, onPage, pageBecomes, removed, routeIs } from '@/test/events';
import { REGULAR_REFRESH_MS } from '@/shared/composables/regularRefresh';
import { jsonResponse, withPermissions, type FakeServer } from '@/test/fakeServer';
import { problem } from '@/test/masterData/masterDataServer';
import { homeList, HOLDER, itemOf, readText, renderNotified } from '@/test/notifications/notificationPages';
import { lastQuery } from '@/test/pageActions';
import { renderProducts } from '@/test/products/productPages';
import { defaultSettings } from '@/test/products/productsServer';
import { LEFTOVERS, SUMMARY, TRANSACTIONS } from '@/test/stock/stockListsServer';
import { STOCK_PATH } from '@/test/stock/stockServer';

const TYPES_OFF = ['TO_CHILL', 'EXPIRING', 'EXPIRED', 'BELOW_MIN'] as const;
type Options = NonNullable<Parameters<typeof renderNotified>[0]>;
const tiles = (): string[] => [...document.querySelectorAll('#home-tiles a')].map(readText);
const tile = (name: RegExp): Promise<HTMLElement> => onPage(() => document.querySelector<HTMLElement>('#home-tiles') === null ? null
  : within(document.querySelector<HTMLElement>('#home-tiles') as HTMLElement).queryByRole('link', { name }));
const part = (id: string): Promise<HTMLElement> => onPage(() => document.querySelector<HTMLElement>(`#home-${id}:has(li, p)`));
const lines = (place: HTMLElement): string[] => within(place).queryAllByRole('listitem').map(readText);
const actions = (): string[] => [...document.querySelectorAll('.ui-page-header__actions button')].map(readText);
const statusesAsked = (server: FakeServer): string[] =>
  new URL(server.requestsTo('GET', STOCK_PATH).at(-1)?.url ?? '').searchParams.getAll('status');
const without = (...left: Permission[]): Permission[] => HOLDER.filter((permission) => !left.includes(permission));
const emptied: Options['stock'] = ({ booking }) => {
  booking.stock.products = [];
};

describe('tiles (W02.1, FM-S-3)', () => {
  it('W02.1: show what the server has counted, not what the page could count itself', async () => {
    await renderNotified({ arrange: (_state, server) => server.on('GET', SUMMARY, () =>
      jsonResponse({ expired: 3, expiring: 1200, toChill: 0, belowMinimum: 7 })) });
    await tile(/Expired/);
    expect(tiles()).toEqual(['3 Expired', '1,200 Expiring soon', '0 To chill', '7 Below minimum stock']);
  });

  it('W02.1: are in German', async () => {
    await renderNotified({ german: true });
    await tile(/Abgelaufen/);
    expect(tiles()).toHaveLength(4);
    expect(tiles()[0]).toBe('1 Abgelaufen');
  });

  it.each([[/Expired/, 'EXPIRED'], [/Expiring/, 'EXPIRING'], [/To chill/, 'TO_CHILL'], [/Below/, 'BELOW_MIN']])(
    'W02.1: %s leads to the stock with this status', async (name, status) => {
      const { server, user, router } = await renderNotified();
      await user.click(await tile(name));
      await routeIs(router, (route) => expect(route.fullPath).toBe(`/stock?status=${status}`));
      expect(await onPage(() => screen.queryByText(/^A link has opened this list with filters of its own/))).toBeInTheDocument();
      await pageBecomes(() => expect(statusesAsked(server)).toEqual([status]));
    });

  it('W02.1: a failure is said, and trying again reads them', async () => {
    const { server, user } = await renderNotified({ arrange: (_state, server) => server.on('GET', SUMMARY, () => problem(503, 'INTERNAL_ERROR')) });
    await onPage(() => screen.queryByText('The numbers of the stock could not be loaded.'));
    expect(tiles()).toEqual([]);
    server.on('GET', SUMMARY, () => jsonResponse({ expired: 0, expiring: 0, toChill: 0, belowMinimum: 1 }));
    await user.click(within(document.querySelector('#home-tiles') as HTMLElement).getByRole('button', { name: 'Try again' }));
    await tile(/1 Below/);
  });
});

describe('leftovers and latest bookings (W02.4)', () => {
  it('W02.4, FM-S-6: the leftovers in the order of the server, with amount and due date; five of them, and the way to all', async () => {
    const { server, router, user } = await renderNotified({ arrange: (_state, server) => {
      const answer = server.handlerFor('GET', LEFTOVERS);
      server.on('GET', LEFTOVERS, async (request) => jsonResponse({
        ...await (await answer(request)).json() as object, totalElements: 12 }));
    } });
    const list = await part('leftovers');
    expect(lines(list)[0]).toContain('Milk 1,000 ml');
    expect(lines(list)[0]).toContain('12/20/2026');
    expect(lastQuery(server, LEFTOVERS)).toEqual({ size: '5' });
    await user.click(within(list).getByRole('link', { name: 'All in cooled locations (12)' }));
    await routeIs(router, (route) => expect(route.fullPath).toBe('/stock?locationType=COOLING'));
    await pageBecomes(() => expect(lastQuery(server, STOCK_PATH)).toMatchObject({ locationType: 'COOLING' }));
  });

  it('W02.4, FM-S-6: the leftovers say what is expired, opened, in which state, and by which date; what is to be thrown away', async () => {
    await renderNotified({ stock: ({ booking: { stock: { products: [milk, flour, cheese] } } }) => {
      const [expired, soon] = milk?.entries ?? [];
      Object.assign(expired ?? {}, { dueType: 'USE_BY', discard: true, statuses: ['EXPIRED', 'OPENED'] });
      Object.assign(soon?.entry ?? {}, { state: { id: 1, name: 'cooked', color: '#7A3E8E' } });
      Object.assign(soon ?? {}, { dueType: 'BEST_BEFORE', discard: false, statuses: ['EXPIRING'] });
      delete flour?.entries.find(({ locationType }) => locationType === 'COOLING')?.entry.dueDate;
      Object.assign(cheese?.entries.find(({ locationType }) => locationType === 'COOLING') ?? {}, { statuses: ['TO_CHILL'] });
    } });
    const [expired, soon, ...others] = lines(await part('leftovers'));
    expect(expired).toBe('Milk 1,000 ml Use by 12/20/2026 Expired Opened Throw away');
    expect(soon).toBe('Milk 500 ml Best before 12/29/2026 cooked Expiring soon');
    expect(others.find((line) => line.startsWith('Flour'))).toBe('Flour 250 g Without due date cooked');
    expect(others.join()).not.toContain('Throw away');
  });

  it('W02.4: the latest bookings first; a reversed one says so; without the journal page there is no link to it', async () => {
    const { user, server } = await renderNotified();
    await user.click(within(itemOf(await homeList(), 'Cheese')).getByRole('button', { name: 'To Fridge: Cheese' }));
    const confirmed = await confirmation('Moved: 200 g Cheese');
    const list = await part('bookings');
    await pageBecomes(() => expect(lines(list)).toHaveLength(1));
    expect(lines(list)[0]).toMatch(/Transfer.* Cheese 200 g$/);
    await user.click(within(confirmed).getByRole('button', { name: /^Undo/ }));
    await pageBecomes(() => expect(lines(list)).toHaveLength(2));
    expect(lines(list)[0]).toContain('Reversal');
    expect(lines(list)[1]).toMatch(/reversed$/);
    expect(lastQuery(server, TRANSACTIONS)).toEqual({ size: '5' });
    expect(within(list).queryByRole('link')).toBeNull();
  });

  it('W02.4: with the journal page there is a link, for who may open it', async () => {
    const journal = defineFeature({ name: 'journalPage', routes: [
      { path: 'journal', name: 'journal', component: () => import('@/test/booking/TestBookingDialog.vue') }] });
    const others = FEATURES.filter(({ routes }) => routes.every(({ name }) => name !== 'journal'));
    await renderNotified({ features: [...others, journal], permissions: [...HOLDER, 'JOURNAL_READ'] });
    expect(within(await part('bookings')).getByRole('link', { name: 'To the journal' })).toHaveAttribute('href', '/journal');
  });

  it('W02.4: nothing left over and nothing booked is said; each failure is said in its place', async () => {
    const { server } = await renderNotified({ stock: ({ booking }) => {
      for (const product of booking.stock.products) {
        product.entries = product.entries.filter(({ locationType }) => locationType !== 'COOLING');
      }
    } });
    expect(await part('leftovers')).toHaveTextContent('There is nothing in the cooled locations.');
    expect(await part('bookings')).toHaveTextContent('Nothing has been booked yet.');
    server.on('GET', LEFTOVERS, () => problem(503, 'INTERNAL_ERROR')).on('GET', TRANSACTIONS, () => problem(503, 'INTERNAL_ERROR'));
    stockChanged();
    expect(await onPage(() => screen.queryByText('The leftovers could not be loaded.'))).toBeInTheDocument();
    expect(await onPage(() => screen.queryByText('The latest bookings could not be loaded.'))).toBeInTheDocument();
  });

  it('W02.1, W02.4: everything follows a change of the stock', async () => {
    const { server } = await renderNotified();
    await part('leftovers');
    const before = [SUMMARY, LEFTOVERS, TRANSACTIONS].map((path) => server.requestsTo('GET', path).length);
    stockChanged();
    await pageBecomes(() => expect([SUMMARY, LEFTOVERS, TRANSACTIONS].map((path) => server.requestsTo('GET', path).length))
      .toEqual(before.map((count) => count + 1)));
  });
});

describe('quick access (W02.5)', () => {
  it('W02.5: opens the dialogs of consumption and purchase, and the focus comes back', async () => {
    withBookings(['consumption', 'purchase']);
    const { user } = await renderNotified({ permissions: [...HOLDER, 'MASTERDATA_WRITE'] });
    expect(actions()).toEqual(['Consume', 'Purchase', 'Create product']);
    for (const [name, kind] of [['Consume', 'consumption'], ['Purchase', 'purchase']] as const) {
      const button = screen.getByRole('button', { name });
      await user.click(button);
      const dialog = await openedDialog(kind);
      expect(JSON.parse(within(dialog).getByRole('status').textContent ?? '')).toEqual({ kind });
      await user.keyboard('{Escape}');
      await removed(dialog);
      await pageBecomes(() => expect(button).toHaveFocus());
    }
  });

  it('W02.5: the purchase of the application itself opens above the start page', async () => {
    const { user } = await renderNotified();
    const button = await onPage(() => screen.queryByRole('button', { name: 'Purchase' }));
    await user.click(button);
    const dialog = await onPage(() => screen.queryByRole('dialog'));
    expect(within(dialog).getByRole('heading', { name: 'Purchase' })).toBeInTheDocument();
    await user.keyboard('{Escape}');
    await removed(dialog);
    await pageBecomes(() => expect(button).toHaveFocus());
  });

  it('W02.5, W05.6: creates a product in the dialog of the application, says so, and the focus comes back', async () => {
    const { user, router } = await renderProducts('/', { permissions: ['MASTERDATA_READ', 'MASTERDATA_WRITE'], arrange: (_state, server) => {
      server.settings.push(...defaultSettings(1, 1));
    } });
    const button = await onPage(() => screen.queryByRole('button', { name: 'Create product' }));
    await user.click(button);
    await appeared('[role="dialog"] .product-creation');
    const dialog = screen.getByRole('dialog', { name: 'New product' });
    await onPage(() => within(dialog).queryAllByRole('option', { name: 'Gram' })[0] ?? null);
    await user.type(within(dialog).getByRole('textbox', { name: 'Name' }), 'Rice');
    await user.selectOptions(within(dialog).getByRole('combobox', { name: 'Stock unit' }), 'Gram');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    expect(await onPage(() => screen.queryByText('The product Rice is in the master data.'))).toBeInTheDocument();
    expect(router.currentRoute.value.path).toBe('/');
    await pageBecomes(() => expect(button).toHaveFocus());
  });

  it('W02.5: only what the user may do and what has a dialog', async () => {
    withBookings(['consumption']);
    await renderNotified();
    expect(actions()).toEqual(['Consume']);
  });

  it('W02.5: nothing without the permissions', async () => {
    withBookings();
    await renderNotified({ permissions: without('STOCK_BOOK') });
    await homeList();
    expect(actions()).toEqual([]);
  });
});

describe('who sees what (W02, Q-SEC-7)', () => {
  it('W02: a new installation says that there is no stock yet and leads to the first steps, instead of zeros', async () => {
    withBookings(['purchase']);
    const { server, user } = await renderNotified({ stock: emptied, permissions: [...HOLDER, 'MASTERDATA_WRITE'] });
    const steps = await part('first-steps');
    expect(within(steps).getByRole('heading')).toHaveTextContent('There is no stock yet');
    expect(within(steps).getAllByRole('link').map((link) => link.getAttribute('href'))).toEqual(['/locations', '/products']);
    expect(tiles()).toEqual([]);
    expect(document.querySelector('#home-leftovers')).toBeNull();
    expect(lastQuery(server, STOCK_PATH)).toEqual({ size: '1' });
    await user.click(within(steps).getByRole('button', { name: 'Book the first purchase' }));
    expect(await openedDialog('purchase')).toBeInTheDocument();
  });

  it('W02: who can neither create nor book is told what will be here', async () => {
    withBookings([]);
    await renderNotified({ stock: emptied, permissions: ['STOCK_READ'] });
    const steps = await part('first-steps');
    expect(steps).toHaveTextContent('As soon as something has been booked');
    expect(within(steps).queryByRole('listitem')).toBeNull();
  });

  it('W02.1: a stock in good order is not taken for an empty one', async () => {
    const { server } = await renderNotified({ stock: ({ booking }) => {
      for (const product of booking.stock.products) {
        product.statuses = [];
        for (const entry of product.entries) {
          entry.statuses = [];
        }
        product.entries = product.entries.filter(({ locationType }) => locationType !== 'COOLING');
      }
    } });
    await tile(/^0 Expired/);
    await pageBecomes(() => expect(server.requestsTo('GET', STOCK_PATH)).toHaveLength(1));
    expect(document.querySelector('#home-first-steps')).toBeNull();
  });

  it('Q-SEC-7: without STOCK_READ the page says why nothing is shown, and asks the server for nothing of it', async () => {
    const { server } = await renderNotified({ permissions: ['MASTERDATA_READ'] });
    expect(await onPage(() => screen.queryByText(/^Your roles do not include the stock/))).toBeInTheDocument();
    expect(document.querySelector('#home-tiles, #home-notifications, #home-leftovers, #home-bookings')).toBeNull();
    expect([SUMMARY, LEFTOVERS, TRANSACTIONS, STOCK_PATH].flatMap((path) => server.requestsTo('GET', path))).toEqual([]);
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('W02.4: with JOURNAL_READ alone the latest bookings are there', async () => {
    await renderNotified({ permissions: ['JOURNAL_READ'] });
    expect(await part('bookings')).toBeInTheDocument();
    expect(document.querySelector('#home-tiles, #home-leftovers')).toBeNull();
  });

  it('W02: another permission is followed: what it opens is read', async () => {
    const { server, session } = await renderNotified({ permissions: ['JOURNAL_READ'] });
    await part('bookings');
    server.user = withPermissions(...HOLDER);
    await session.refresh();
    expect(await tile(/Expired/)).toBeInTheDocument();
    expect(await part('leftovers')).toBeInTheDocument();
  });

  it.each([[HOLDER, [SUMMARY, LEFTOVERS, TRANSACTIONS]], [['JOURNAL_READ'] as Permission[], [TRANSACTIONS]]])(
    'W02: numbers and lists are read again at the interval and when the tab is seen again, whatever the notifications say (%s)',
    async (permissions, paths) => {
      vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'], shouldAdvanceTime: true });
      onTestFinished(() => {
        vi.useRealTimers();
        vi.restoreAllMocks();
      });
      const { server } = await renderNotified({ permissions, arrange: (state) => {
        TYPES_OFF.forEach((type) => state.off.add(type)); // unsubscribed from everything
      } });
      const counts = (): number[] => paths.map((path) => server.requestsTo('GET', path).length);
      await part('bookings');
      await pageBecomes(() => expect(counts()).toEqual(paths.map(() => 1)));
      await vi.advanceTimersByTimeAsync(REGULAR_REFRESH_MS);
      await pageBecomes(() => expect(counts()).toEqual(paths.map(() => 2)));
      const visibility = vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('hidden');
      document.dispatchEvent(new Event('visibilitychange'));
      await vi.advanceTimersByTimeAsync(2 * REGULAR_REFRESH_MS);
      expect(counts()).toEqual(paths.map(() => 2));
      visibility.mockReturnValue('visible');
      document.dispatchEvent(new Event('visibilitychange'));
      await pageBecomes(() => expect(counts()).toEqual(paths.map(() => 3)));
    });

  it('W02.1, W02.4: a regular reading that fails keeps what is shown and says quietly that it may be old, until the next', async () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'], shouldAdvanceTime: true });
    onTestFinished(() => {
      vi.useRealTimers();
    });
    const { server } = await renderNotified();
    await tile(/1 Expired/);
    const leftovers = lines(await part('leftovers'));
    await part('bookings');
    const paths = [SUMMARY, LEFTOVERS, TRANSACTIONS];
    const answers = paths.map((path) => server.handlerFor('GET', path));
    paths.forEach((path) => server.on('GET', path, () => problem(503, 'INTERNAL_ERROR')));
    await vi.advanceTimersByTimeAsync(REGULAR_REFRESH_MS);
    const note = await onPage(() => screen.queryByText(/could not be read again just now and may be out of date/));
    expect(note.closest('[role="status"]')).not.toBeNull();
    expect(tiles()).toHaveLength(4);
    expect(lines(await part('leftovers'))).toEqual(leftovers);
    expect(screen.queryByRole('alert')).toBeNull();
    paths.forEach((path, index) => server.on('GET', path, (request) => answers[index]?.(request) ?? problem(404, 'NOT_FOUND')));
    await vi.advanceTimersByTimeAsync(REGULAR_REFRESH_MS);
    await removed(note);
  });
});
