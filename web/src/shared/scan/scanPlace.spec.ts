import { render, screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { defineComponent, h, ref } from 'vue';
import { FEATURES } from '@/app/features/registry';
import { bookingDone } from '@/shared/booking';
import { clearPageNotices, pageNotices } from '@/shared/composables/pageNotices';
import { contentOf, putBack } from '@/shared/composables/scannerInput';
import { settle } from '@/test/app';
import { reversalOf } from '@/test/booking/bookingServer';
import { confirmation, findProduct, openedDialog, renderBooking, renderStockForBooking, said } from '@/test/booking/bookingPages';
import { holdBookings, type HeldRequests } from '@/test/booking/heldBookings';
import { installStockInServer, PURCHASES } from '@/test/booking/stockInServer';
import { onPage, pageBecomes, routeIs } from '@/test/events';
import { listRows, renderLabels, renderPrint, scan } from '@/test/labels/labelPages';
import { SCAN_PATH } from '@/test/labels/labelsServer';
import { panel, renderNotified } from '@/test/notifications/notificationPages';
import { openMenu } from '@/test/pageActions';
import { simulateKeys } from '@/test/products/scannerKeys';
import { placeAround, usePlaceScanner } from './scanPlace';

const keys = simulateKeys();
const MILK = '4001234567893';
const navigation = () => within(screen.getByRole('navigation', { name: 'Navigation' }));
const link = (name: string) => navigation().getByRole('link', { name });
const focus = (element: HTMLElement): void => {
  element.focus();
  expect(element).toHaveFocus();
};

/** The page with the default format of the labels, which only guards against scans, as the first tab of the settings. */
async function openGuardedPage() {
  const features = FEATURES.filter(({ name }) => ['labels', 'settings'].includes(name)).map((feature) => (feature.name === 'labels' ? feature
    : { ...feature, routes: feature.routes.filter(({ path }) => path === 'settings') }));
  const app = await renderLabels('/labels/formats', { features, permissions: ['MASTERDATA_READ', 'MASTERDATA_WRITE', 'SETTINGS_ADMIN'] });
  await app.user.click(link('Settings'));
  await routeIs(app.router, (route) => expect(route.path).toBe('/settings/labels'));
  await onPage(() => screen.queryByRole('combobox', { name: /format/i }));
  expect(document.body).not.toHaveFocus();
  return app;
}

async function openPrintList() {
  const app = await renderLabels('/labels/formats');
  await app.user.click(link('Labels'));
  await routeIs(app.router, (route) => expect(route.path).toBe('/labels'));
  await onPage(() => screen.queryByRole('table', { name: 'Print list' }));
  expect(link('Labels')).toHaveFocus();
  return app;
}

async function openPurchase() {
  const app = await renderBooking('/bookings/consumption');
  await app.user.click(link('Book purchase'));
  await routeIs(app.router, (route) => expect(route.path).toBe('/bookings/purchase'));
  await onPage(() => screen.queryByRole('heading', { level: 1, name: 'Book purchase' }));
  await onPage(() => screen.queryByRole('searchbox'));
  expect(link('Book purchase')).toHaveFocus();
  return app;
}

const FRAME: [string, () => HTMLElement][] = [
  ['the navigation entry just clicked', () => document.activeElement as HTMLElement],
  ['another navigation entry', () => (link('Labels') === document.activeElement
    ? link('Units') : link('Labels'))],
  ['the menu of the user', () => screen.getByRole('button', { name: /^User menu/ })],
  ['the skip link', () => screen.getByRole('link', { name: 'Skip to content' })],
];

describe('a scan with the focus in the frame of the application (W27.1, W04.4, Q-UX-1)', () => {
  it.each(FRAME)('W27.1: the page of the labels, opened from the navigation, takes a scan with the focus on %s', async (_place, target) => {
    const { user, router } = await openPrintList();
    const element = target();
    focus(element);
    await scan(user, MILK);
    await onPage(() => screen.queryByText('Added: Milk. Labels: 1.'));
    await settle();
    expect(router.currentRoute.value.path).toBe('/labels');
    expect(element).toHaveFocus();
    expect(screen.queryByRole('menu')).toBeNull();
  });

  it.each(FRAME)('W19, W04.4: so does the page of a purchase, with the focus on %s', async (_place, target) => {
    const { user, router } = await openPurchase();
    focus(target());
    await scan(user, MILK);
    await onPage(() => screen.queryByText('Milk', { selector: 'strong' }));
    await pageBecomes(() => expect(screen.getByRole('textbox', { name: 'Amount' })).toHaveValue('1'));
    expect(router.currentRoute.value.path).toBe('/bookings/purchase');
    expect(screen.queryByRole('menu')).toBeNull();
  });

  it.each(FRAME)('W27.5, W04.4: a page that takes no scan says so, with the focus on %s', async (_place, target) => {
    const { user, router } = await openGuardedPage();
    focus(target());
    await scan(user, MILK);
    await onPage(() => screen.queryByText(new RegExp(`^The scanned code “${MILK}” was not used`)));
    await settle();
    expect(router.currentRoute.value.path).toBe('/settings/labels');
    expect(screen.queryByRole('menu')).toBeNull();
  });

  it('W04.4, Q-UX-1: a code with a space presses nothing in the frame either', async () => {
    const { user, state } = await renderPrint();
    state.products.barcodes.push({ id: 90, version: 0, productId: 2, barcode: 'ABC 12345' });
    focus(screen.getByRole('button', { name: /^User menu/ }));
    await scan(user, 'ABC 12345');
    await onPage(() => screen.queryByText('Added: Flour. Labels: 1.'));
    await settle();
    expect(screen.queryByRole('menu')).toBeNull();
  });

  it('W27.1: an open menu of the frame stays open: the page takes the scan, no entry is chosen', async () => {
    const { user, session } = await openPrintList();
    const menu = await openMenu(user, screen.getByRole('button', { name: /^User menu/ }));
    await user.keyboard('{End}'); // "Sign out"
    await scan(user, MILK);
    await onPage(() => screen.queryByText('Added: Milk. Labels: 1.'));
    await settle();
    expect(menu).toBeInTheDocument();
    expect(session.user).not.toBeNull();
  });

  it('W27.1, W00.5: with the list of the bell open the page takes the scan, and nothing in the list is pressed', async () => {
    const { user, router } = await renderNotified({ path: '/bookings/purchase', arrange: ({ booking }, server) => installStockInServer(server, booking) });
    await user.click(await onPage(() => screen.queryByRole('button', { name: /^Notifications/ })));
    const list = await panel();
    await pageBecomes(() => expect(list).toHaveFocus());
    const [first] = await onPage(() => {
      const links = within(list).queryAllByRole('link');
      return links.length === 0 ? null : links;
    });
    expect(first).not.toHaveAttribute('href', '/bookings/purchase');
    focus(first as HTMLElement);
    await scan(user, MILK);
    await onPage(() => screen.queryByText('Milk', { selector: 'strong' }));
    await settle();
    expect(router.currentRoute.value.path).toBe('/bookings/purchase');
  });

  it('W27.1, Q-UX-1: the drawer of the navigation is a part of the frame: its link is not followed, the page takes the scan', async () => {
    const { user, router } = await openPrintList();
    await user.click(screen.getByRole('button', { name: 'Open navigation' }));
    const drawer = await onPage(() => screen.queryByRole('dialog', { name: 'Navigation' }));
    focus(within(drawer).getByRole('link', { name: 'Products' }));
    await scan(user, MILK);
    await onPage(() => within(screen.getByRole('main', { hidden: true })).queryByText('Added: Milk. Labels: 1.'));
    await settle();
    expect(router.currentRoute.value.path).toBe('/labels');
    expect(drawer).toBeInTheDocument();
  });

  it('W27.1, Q-UX-1: with the menu of a row open the page takes the scan, and nothing in the menu is chosen', async () => {
    const { user, server } = await renderPrint({ listed: { 2: 1 } });
    const menu = await openMenu(user, within(screen.getByRole('table', { name: 'Print list' })).getAllByRole('button')
      .find((button) => button.getAttribute('aria-haspopup') === 'menu') as HTMLElement);
    await user.keyboard('{Home}');
    await scan(user, MILK);
    await onPage(() => screen.queryByText('Added: Milk. Labels: 1.'));
    await settle();
    expect(menu).toBeInTheDocument();
    expect(listRows().map(([name]) => name)).toEqual(['Flour', 'Milk']);
    expect(server.requests.filter(({ method }) => method === 'DELETE')).toHaveLength(0);
  });

  it('W27.1, W04.4: a modal dialog above the page takes the scan, not the page below', async () => {
    const { user, server } = await openPrintList();
    await user.click(screen.getByRole('button', { name: 'Add by …' }));
    const dialog = await onPage(() => screen.queryByRole('dialog'));
    await pageBecomes(() => expect(dialog).toContainElement(document.activeElement as HTMLElement));
    await scan(user, MILK);
    await onPage(() => within(dialog).queryByText(new RegExp(`^The scanned code “${MILK}” was not used`)));
    (document.activeElement as HTMLElement).blur();
    await scan(user, '40012345');
    await onPage(() => within(dialog).queryByText(/^The scanned code “40012345” was not used/));
    await settle();
    expect(server.requestsTo('GET', SCAN_PATH)).toHaveLength(0);
    expect(listRows().flat()).toEqual(['There are no entries yet.']);
  });

  it('W04.4, W00.8: a booking dialog takes a scan with the focus on a notice beside it, which is not pressed', async () => {
    const { user, server } = await renderStockForBooking();
    bookingDone('consumption', { transactionId: 501 });
    const undo = await onPage(() => screen.queryByRole('button', { name: 'Undo' }));
    await user.click(screen.getByRole('button', { name: 'Consume: Milk' }));
    const dialog = await openedDialog('Consume');
    // the form takes the focus itself once the product is there
    await pageBecomes(() => expect(within(dialog).getByRole('textbox', { name: 'Amount' })).toHaveFocus());
    focus(undo);
    await scan(user, 'grocman:p:2');
    await said('The scanned code grocman:p:2 was not used');
    await settle();
    expect(server.requestsTo('POST', reversalOf(501))).toHaveLength(0);
  });

  it('W00.2, W04.4: Enter pressed by a person on a navigation link follows it', async () => {
    const { user, router } = await openPrintList();
    focus(link('Units'));
    await user.keyboard('{Enter}');
    await routeIs(router, (route) => expect(route.path).toBe('/units'));
  });

  /** A purchase that can be booked, with the focus on another navigation entry; `press` books it without taking the focus. */
  async function filledIn() {
    let held: HeldRequests | undefined;
    const { user, router, server } = await renderBooking('/bookings/purchase', { arrange: (_state, server) => {
      held = holdBookings(server, PURCHASES, 'booking');
    } });
    held?.arm();
    await findProduct(user, 'Milk');
    await user.type(await onPage(() => screen.queryByRole('textbox', { name: 'Amount' })), '2');
    await pageBecomes(() => expect(screen.getByRole('combobox', { name: 'Location' })).not.toHaveValue(''));
    await settle();
    focus(link('Consumption'));
    const press = async (): Promise<void> => {
      screen.getByRole('button', { name: 'Book purchase' }).click();
      await pageBecomes(() => expect(held?.waiting).toHaveLength(1));
    };
    return { user, router, server, press, answer: () => held?.waiting[0]?.() };
  }

  async function whileSending() {
    const page = await filledIn();
    await page.press();
    focus(link('Consumption'));
    return page;
  }

  it('FM-BK-6, W04.4: a scan in the frame while a booking is sent is said to be unused and does not leave the page', async () => {
    const { user, router, answer } = await whileSending();
    keys.likeScanner();
    await user.keyboard(`${MILK}{Enter}`);
    await said(`The scanned code ${MILK} was not used because a booking was just being sent.`);
    answer();
    await confirmation('Purchased: 2 pack Milk');
    await settle();
    expect(router.currentRoute.value.path).toBe('/bookings/purchase'); // leaving would have waited for the answer
  });

  it('FM-BK-6, W04.4: a scan in the frame that begins while a booking is sent and ends after its answer is not taken as a new one', async () => {
    const { user, server, answer } = await whileSending();
    const lookedUp = server.requestsTo('GET', SCAN_PATH).length;
    keys.likeScanner();
    await user.keyboard(MILK.slice(0, 7));
    answer();
    await confirmation('Purchased: 2 pack Milk');
    await settle();
    expect(link('Consumption')).toHaveFocus();
    await user.keyboard(`${MILK.slice(7)}{Enter}`);
    await said(`The scanned code ${MILK} was not used because a booking was just being sent.`);
    await settle();
    expect(server.requestsTo('GET', SCAN_PATH)).toHaveLength(lookedUp);
  });

  it('FM-BK-6, W04.4: nor is one that begins before the press and ends while the booking is sent', async () => {
    const { user, server, press, answer } = await filledIn();
    const lookedUp = server.requestsTo('GET', SCAN_PATH).length;
    keys.likeScanner();
    await user.keyboard(MILK.slice(0, 7));
    await press();
    expect(link('Consumption')).toHaveFocus();
    await user.keyboard(`${MILK.slice(7)}{Enter}`);
    await said(`The scanned code ${MILK} was not used because a booking was just being sent.`);
    answer();
    await confirmation('Purchased: 2 pack Milk');
    expect(server.requestsTo('GET', SCAN_PATH)).toHaveLength(lookedUp);
  });

  it('FM-BK-6, W00.2: Enter pressed by a person on a link while a booking is sent leaves once that is answered', async () => {
    const { user, router, answer } = await whileSending();
    keys.likePerson();
    await user.keyboard('{Enter}');
    answer();
    await routeIs(router, (route) => expect(route.path).toBe('/bookings/consumption'));
  });
});

describe('a field of the frame that takes text (Q-UX-1, W04.4)', () => {
  /** There is none yet; the global search (W00.4) will be one. */
  it('W04.4: keeps what a person types, Enter included; a scan is taken whole and the field gets back what it had', async () => {
    const heard = { scanned: vi.fn(), keyInPlace: vi.fn(), entered: vi.fn() };
    const Page = defineComponent({ setup() {
      const root = ref<HTMLElement | null>(null);
      usePlaceScanner({ place: () => placeAround(root.value), isBlocked: () => false, before: contentOf, keyInPlace: heard.keyInPlace,
        scanned: (code, before) => {
          if (before !== undefined) {
            putBack(before);
          }
          heard.scanned(code);
        } });
      return () => [h('input', { 'aria-label': 'Search', onKeydown: ({ key }: KeyboardEvent) => (key === 'Enter' ? heard.entered() : undefined) }),
        h('main', h('div', { ref: root }))];
    } });
    render(Page);
    const user = userEvent.setup({ delay: null });
    const field = screen.getByRole('textbox', { name: 'Search' });
    keys.likePerson();
    await user.type(field, 'rice{Enter}');
    expect(field).toHaveValue('rice');
    expect(heard.entered).toHaveBeenCalledTimes(1);
    expect(heard.keyInPlace).not.toHaveBeenCalled();
    keys.likeScanner();
    await user.keyboard(`${MILK}{Enter}`);
    expect(heard.scanned.mock.calls).toEqual([[MILK]]);
    expect(field).toHaveValue('rice');
    expect(heard.entered).toHaveBeenCalledTimes(1);
  });
});

describe('a place with a password field in it (Q-SEC-9, W04.4)', () => {
  it('Q-SEC-9, W04.4, FM-BK-6: gets no scan and none that was dropped, but every key by its rules', async () => {
    const heard = { scanned: vi.fn(), dropped: vi.fn(), key: vi.fn() };
    let isBlocked = false;
    const Page = defineComponent({ setup() {
      const root = ref<HTMLElement | null>(null);
      usePlaceScanner({ place: () => placeAround(root.value), isBlocked: () => isBlocked, before: contentOf, scanned: heard.scanned, dropped: heard.dropped,
        keyInPlace: ({ key }, kind) => heard.key(key, kind) });
      return () => h('main', { ref: root }, [h('input', { 'aria-label': 'Note' }), h('input', { 'type': 'password', 'aria-label': 'Password' })]);
    } });
    render(Page);
    const user = userEvent.setup({ delay: null });
    const notices = pageNotices();
    const note = screen.getByRole('textbox', { name: 'Note' });
    focus(note);
    keys.likePerson();
    await user.keyboard('a{Enter}');
    expect(heard.key.mock.calls).toEqual([['a', undefined], ['Enter', undefined]]);
    keys.likeScanner();
    await user.keyboard(`${MILK}{Enter}`);
    expect(note).toHaveValue('a');
    expect(notices.value).toHaveLength(1);
    isBlocked = true;
    keys.likeScanner();
    await user.keyboard(`${MILK}{Enter}`);
    expect(notices.value.map(({ message, revision }) => [message, revision]))
      .toEqual([[{ key: 'web.login.scanNotUsed', args: [] }, 1]]);
    expect(heard.scanned).not.toHaveBeenCalled();
    expect(heard.dropped).not.toHaveBeenCalled();
    heard.key.mockClear();
    focus(screen.getByLabelText('Password'));
    keys.likePerson();
    await user.keyboard('b');
    expect(heard.key.mock.calls).toEqual([['b', 'blocked']]);
    clearPageNotices();
  });
});
