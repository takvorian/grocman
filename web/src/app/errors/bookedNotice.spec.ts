import { fireEvent, screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { h } from 'vue';
import type { StockBookingResponse, StockTransactionResponse } from '@/api';
import { defineFeature } from '@/app/features/feature';
import { FEATURES } from '@/app/features/registry';
import { bookingDone, type BookingKind } from '@/shared/booking';
import { bookedNotices } from '@/shared/booking/confirmation';
import { confirmation, renderBooking, renderStockForBooking, UNDOER, type BookingPageOptions } from '@/test/booking/bookingPages';
import { EVERY_KIND, withBookings } from '@/test/booking/testBookings';
import { BOOKING_TYPES, loseAnswers, reversalOf, type BookingState } from '@/test/booking/bookingServer';
import { onPage, pageBecomes, removed, routeIs } from '@/test/events';
import { switchLanguage } from '@/test/languageSwitch';
import { holdAnswers, plain, sent } from '@/test/pageActions';
import { shippedTexts } from '@/test/shippedTexts';
import { invalid, problem } from '@/test/masterData/masterDataServer';
import { MILLILITRE } from '@/test/stock/stockServer';

const row = (more: Partial<StockBookingResponse> = {}): StockBookingResponse => ({
  id: 1, stockEntryId: 101, product: { id: 1, name: 'Milk' }, unit: MILLILITRE, entryCreated: false, amount: -100, amountOld: 1000,
  amountNew: 900, locationTo: { id: 1, name: 'Fridge' }, openedNew: false, ...more });
const transaction = (id = 501, rows = [row()], type: StockTransactionResponse['type'] = 'CONSUME'): StockTransactionResponse =>
  ({ id, type, source: 'WEB', occurredAt: '2026-12-26T12:00:00Z', createdAt: '2026-12-26T12:00:00Z', rows });

/** The stock page after a booking that the server knows. */
async function afterBooking(options: BookingPageOptions = {}, others: StockTransactionResponse[] = []) {
  const booked = transaction();
  const app = await renderStockForBooking({ ...options, arrange: (state: BookingState, server, changes) => {
    state.transactions.push(booked, ...others);
    options.arrange?.(state, server, changes);
  } });
  bookingDone('consumption', { transaction: booked });
  const notice = await confirmation('Consumed: 100 ml Milk');
  return { ...app, booked, notice };
}
/** Reversals need a reason (W22.3). */
const withReversalKeys = ({ isDefault = false, id = 97 } = {}) => ({ types }: BookingState): void => {
  Object.assign(types.find(({ bookingType }) => bookingType === 'REVERSAL') ?? {}, { keyType: { id: 9, name: 'Why' }, required: true,
    keys: [{ id, name: 'Typing error', color: '#112233', isDefault }] });
};
const WITHOUT_JOURNAL = FEATURES.filter(({ name }) => name !== 'journal');
/** A page in place of the journal, which has tests of its own (`features/journal`). */
const JOURNAL = [...WITHOUT_JOURNAL, defineFeature({ name: 'journal',
  routes: [{ path: 'journal', name: 'journal', component: () => Promise.resolve({ render: () => h('h1', 'Journal') }) }] })];
const undo = () => screen.getByRole('button', { name: 'Undo' });
const TEN_SECONDS = 10_000;

/** The timers of the page stand still until the test moves them; the waits of the tests go on. */
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'], shouldAdvanceTime: true });
});
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe('confirmation of a booking (W00.8, Q-UX-5)', () => {
  it('Q-UX-5: stays ten seconds and goes by itself', async () => {
    const { notice } = await afterBooking();
    expect(within(notice).getByRole('status')).toBeInTheDocument();
    await vi.advanceTimersByTimeAsync(TEN_SECONDS - 2000);
    expect(notice).toBeInTheDocument();
    await vi.advanceTimersByTimeAsync(2500);
    await removed(notice);
  });

  it('Q-UX-5: pointer and focus keep it; afterwards the ten seconds begin anew', async () => {
    const { notice } = await afterBooking();
    await fireEvent.pointerEnter(notice);
    await vi.advanceTimersByTimeAsync(3 * TEN_SECONDS);
    expect(notice).toBeInTheDocument();
    undo().focus();
    await fireEvent.pointerLeave(notice);
    await vi.advanceTimersByTimeAsync(3 * TEN_SECONDS);
    expect(notice).toBeInTheDocument();
    screen.getByRole('searchbox').focus();
    await vi.advanceTimersByTimeAsync(TEN_SECONDS - 500);
    expect(notice).toBeInTheDocument();
    await vi.advanceTimersByTimeAsync(1000);
    expect(notice).not.toBeInTheDocument();
  });

  it('W00.8, FM-BK-3: "undo" reverses the booking with a key of its own, the stock is read again and the focus returns', async () => {
    const { user, server, notice } = await afterBooking();
    const search = screen.getByRole('searchbox');
    search.focus();
    await fireEvent.keyDown(search, { key: 'y', code: 'KeyZ', altKey: true }); // the key Y of a German keyboard
    expect(search).toHaveFocus();
    await fireEvent.keyDown(search, { key: 'z', code: 'KeyY', altKey: true });
    expect(undo()).toHaveFocus();
    expect(undo()).toHaveAttribute('aria-keyshortcuts', 'Alt+Z');
    expect(screen.getByText('Alt+Z leads here')).toBeInTheDocument();
    const reads = server.requestsTo('GET', '/api/v1/stock').length;
    await user.keyboard('{Enter}');
    await confirmation('Undone. Consumed: 100 ml Milk');
    const [request] = server.requestsTo('POST', reversalOf(501));
    expect(request?.headers.get('Idempotency-Key')).toMatch(/^[0-9a-f-]{36}$/);
    expect(screen.queryByRole('button', { name: 'Undo' })).toBeNull();
    await pageBecomes(() => expect(search).toHaveFocus());
    await pageBecomes(() => expect(server.requestsTo('GET', '/api/v1/stock').length).toBeGreaterThan(reads));
    await vi.advanceTimersByTimeAsync(TEN_SECONDS + 500);
    await removed(notice);
  });

  it('W00.8: without the permission to reverse there is no "undo"', async () => {
    const { notice } = await afterBooking({ permissions: UNDOER.filter((permission) => permission !== 'STOCK_REVERSE') });
    expect(within(notice).getAllByRole('button').map((button) => button.getAttribute('aria-label'))).toEqual(['Dismiss confirmation']);
  });

  it('W00.8, FM-BK-3: a refusal names the later bookings and stays; undoing is not offered again', async () => {
    const { user, server, notice } = await afterBooking({}, [transaction(502)]);
    const reads = server.requestsTo('GET', '/api/v1/stock').length;
    await user.click(undo());
    await confirmation('Later bookings changed the same stock. Reverse those first.');
    expect(within(within(notice).getByRole('list', { name: 'Later bookings' })).getAllByRole('listitem')
      .map((item) => plain(item.textContent))).toEqual([expect.stringMatching(/^Consumption, 12\/26\/2026/)]);
    expect(screen.queryByRole('button', { name: 'Undo' })).toBeNull();
    // the page does not know of those bookings
    await pageBecomes(() => expect(server.requestsTo('GET', '/api/v1/stock').length).toBeGreaterThan(reads));
    await vi.advanceTimersByTimeAsync(3 * TEN_SECONDS);
    expect(notice).toBeInTheDocument();
    await user.click(within(notice).getByRole('button', { name: 'Dismiss confirmation' }));
    await removed(notice);
    expect(document.body).not.toHaveFocus();
  });

  it('W00.8, FM-BK-6: after a lost answer "undo" goes again with the same key and reverses once', async () => {
    const { user, server, booking } = await afterBooking({ arrange: (_state, fake) => loseAnswers(fake, reversalOf(501)) });
    const reads = server.requestsTo('GET', '/api/v1/stock').length;
    await user.click(undo());
    await confirmation('Nobody knows whether this was undone.');
    await pageBecomes(() => expect(server.requestsTo('GET', '/api/v1/stock').length).toBeGreaterThan(reads));
    await vi.advanceTimersByTimeAsync(3 * TEN_SECONDS);
    await user.click(undo());
    await confirmation('Undone.');
    const used = server.requestsTo('POST', reversalOf(501)).map((request) => request.headers.get('Idempotency-Key'));
    expect(used).toHaveLength(2);
    expect(new Set(used).size).toBe(1);
    expect(booking.transactions.filter(({ type }) => type === 'REVERSAL')).toHaveLength(1);
  });

  it('W00.8, Q-I18N: German, with the amounts of the language', async () => {
    const booked = transaction(501, [row({ amount: -1000.5, amountNew: 0 })]);
    const { user } = await renderBooking('/bookings/consumption', { german: true, arrange: (state: BookingState) => state.transactions.push(booked) });
    bookingDone('consumption', { transaction: booked });
    await confirmation('Verbraucht: 1.000,5 ml Milk');
    await user.click(screen.getByRole('button', { name: 'Rückgängig' }));
    await confirmation('Rückgängig gemacht. Verbraucht: 1.000,5 ml Milk');
  });

  it('FM-BK-4: the default key of reversals is sent; the setup is read when it is needed, not before', async () => {
    const { user, server } = await afterBooking({ arrange: withReversalKeys({ isDefault: true }) });
    expect(server.requestsTo('GET', BOOKING_TYPES)).toHaveLength(0);
    await user.click(undo());
    await confirmation('Undone.');
    expect(await sent(server.requestsTo('POST', reversalOf(501))[0])).toEqual({ keyId: 97 });
  });

  it('FM-BK-4: a reason that is required and has no default is asked for in the journal, where the user may open it', async () => {
    const { user, server, notice, router } = await afterBooking({ features: JOURNAL, permissions: [...UNDOER, 'JOURNAL_READ'],
      arrange: withReversalKeys() });
    await user.click(undo());
    await confirmation('a reversal needs a reason');
    expect(notice).toHaveTextContent('You can reverse the booking in the journal.');
    expect(server.requestsTo('POST', reversalOf(501))).toHaveLength(0);
    expect(screen.queryByRole('button', { name: 'Undo' })).toBeNull();
    await pageBecomes(() => expect(document.body).not.toHaveFocus());
    await user.click(within(notice).getByRole('link', { name: 'Open the journal' }));
    await routeIs(router, ({ name, query }) => expect([name, query]).toEqual(['journal', { transactionId: '501' }]));
  });

  it.each([['without the page', { features: WITHOUT_JOURNAL, permissions: [...UNDOER, 'JOURNAL_READ'] }], ['without the permission', { features: JOURNAL, permissions: UNDOER }]] as const)(
    'FM-BK-4, Q-SEC-7: %s of the journal there is no link to it, and nothing is said of it', async (_name, { features, permissions }) => {
      const { user, notice } = await afterBooking({ permissions: [...permissions], arrange: withReversalKeys(), features });
      await user.click(undo());
      await confirmation('a reversal needs a reason');
      expect(within(notice).queryByRole('link')).toBeNull();
      expect(notice).not.toHaveTextContent(/journal/i);
    });

  it.each([['is refused after all', true, 'REFERENCE_INACTIVE'], ['is wanted after all', false, 'REQUIRED']])(
    'FM-BK-4: a key that %s, because the setup has changed: "undo" reads the new one when it is pressed again', async (_name, isDefault, code) => {
      let state: BookingState | undefined;
      const { user, server, notice } = await afterBooking({ arrange: (given, fake) => {
        state = given;
        if (isDefault) {
          withReversalKeys({ isDefault })(given);
        }
        const answer = fake.handlerFor('POST', reversalOf(501));
        fake.on('POST', reversalOf(501), async (request) =>
          ((await request.clone().json() as { keyId?: number }).keyId === 98 ? answer(request) : invalid({ field: 'keyId', code })));
      } });
      await user.click(undo());
      await confirmation('the reasons for reversals have changed in the meantime');
      expect(notice).not.toHaveTextContent(/A value is required|no key is set/);
      withReversalKeys({ isDefault: true, id: 98 })(state as BookingState);
      await user.click(undo());
      await confirmation('Undone.');
      expect(await sent(server.requestsTo('POST', reversalOf(501))[1])).toEqual({ keyId: 98 });
    });

  it('FM-BK-6, FM-BK-4: after a lost answer the same request goes again without the setup, which might fail: never "not undone"', async () => {
    let fails = false;
    const { user, server, notice } = await afterBooking({ arrange: (state, fake) => {
      withReversalKeys({ isDefault: true })(state);
      loseAnswers(fake, reversalOf(501));
      const answer = fake.handlerFor('GET', BOOKING_TYPES);
      fake.on('GET', BOOKING_TYPES, (request) => (fails ? problem(500, 'INTERNAL_ERROR') : answer(request)));
    } });
    await user.click(undo());
    await confirmation('Nobody knows whether this was undone.');
    expect(notice).not.toHaveTextContent('was not undone');
    fails = true;
    await user.click(undo());
    await confirmation('Undone.');
    expect(server.requestsTo('GET', BOOKING_TYPES)).toHaveLength(1);
    const [first, second] = server.requestsTo('POST', reversalOf(501));
    expect(second?.headers.get('Idempotency-Key')).toBe(first?.headers.get('Idempotency-Key'));
    expect(await sent(second)).toEqual({ keyId: 97 });
  });

  it('W00.8, Q-UX-5: on macOS, where Alt+Z types into a text field, it is not named; outside one it works, and Tab leads there', async () => {
    vi.spyOn(navigator, 'userAgent', 'get').mockReturnValue('Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15');
    const { notice } = await afterBooking();
    expect(notice).not.toHaveTextContent('Alt+Z');
    expect(undo()).not.toHaveAttribute('aria-keyshortcuts');
    expect(undo()).not.toHaveAttribute('tabindex', '-1');
    const search = screen.getByRole('searchbox');
    search.focus();
    await fireEvent.keyDown(search, { key: '\u03a9', code: 'KeyZ', altKey: true });
    expect(search).toHaveFocus();
    search.blur();
    await fireEvent.keyDown(document.body, { key: '\u03a9', code: 'KeyZ', altKey: true });
    expect(undo()).toHaveFocus();
  });

  it('FM-BK-4: a setup that cannot be read is said, and "undo" can be tried again', async () => {
    let fails = true;
    const { user, server } = await afterBooking({ arrange: (_state, fake) => {
      const answer = fake.handlerFor('GET', BOOKING_TYPES);
      fake.on('GET', BOOKING_TYPES, (request) => (fails ? problem(500, 'INTERNAL_ERROR') : answer(request)));
    } });
    await user.click(undo());
    await confirmation('the server did not say whether a reversal needs a reason');
    expect(server.requestsTo('POST', reversalOf(501))).toHaveLength(0);
    fails = false;
    await user.click(undo());
    await confirmation('Undone.');
  });

  it('Q-I18N-3: after a language switch a final refusal does not ask to try again; one that can be repeated does', async () => {
    let code = 'CONCURRENT_MODIFICATION';
    const { user, server, notice } = await afterBooking({ arrange: (_state, fake) => {
      fake.on('POST', reversalOf(501), () => problem(409, code));
    } });
    await user.click(undo());
    await pageBecomes(() => expect(document.querySelector('.booked-notice [role="alert"]')).not.toBeNull());
    await switchLanguage(server, user, 'Deutsch');
    await confirmation(shippedTexts('de').get('web.message.tryAgain') ?? '');
    code = 'ALREADY_REVERSED';
    await user.click(screen.getByRole('button', { name: 'Rückgängig' }));
    await pageBecomes(() => expect(within(notice).queryByRole('button', { name: 'Rückgängig' })).toBeNull());
    await switchLanguage(server, user, 'English');
    await confirmation('This booking could not be undone.');
    expect(notice).not.toHaveTextContent(/try again/i);
  });

  it('W00.8: Alt+Z leads to the newest confirmation, not to an older one that stays', async () => {
    const { user, notice: older } = await afterBooking({ arrange: (_state, fake) => loseAnswers(fake, reversalOf(501)) });
    await user.click(undo());
    await confirmation('Nobody knows');
    bookingDone('spoilage', { transaction: transaction(503) });
    const newest = await confirmation('Booked as spoiled');
    const focused = vi.fn();
    older.addEventListener('focusin', focused);
    screen.getByRole('searchbox').focus();
    await fireEvent.keyDown(screen.getByRole('searchbox'), { key: 'z', code: 'KeyZ', altKey: true });
    expect(newest).toContainElement(document.activeElement as HTMLElement);
    expect(focused).not.toHaveBeenCalled();
  });

  it('W00.8, Q-UX-1: with the focus lost before, "undo" returns it into the open dialog, not to the page behind', async () => {
    withBookings(['consumption']);
    const { user } = await afterBooking();
    await user.click(screen.getByRole('button', { name: 'Consume: Milk' }));
    const dialog = await onPage(() => screen.queryByRole('dialog'));
    await pageBecomes(() => expect(dialog).toContainElement(document.activeElement as HTMLElement));
    (document.activeElement as HTMLElement).blur();
    undo().focus();
    await user.keyboard('{Enter}');
    await confirmation('Undone.');
    await pageBecomes(() => expect(dialog).toContainElement(document.activeElement as HTMLElement));
  });

  it('W00.8, Q-SEC-7: the next user neither sees nor undoes what was booked: it goes with the session, also while it is in use', async () => {
    const { notice, session } = await afterBooking();
    await fireEvent.pointerEnter(notice); // so that it would stay for ever
    void session.expire();
    await removed(notice);
    expect(bookedNotices().value).toEqual([]);
  });

  it('W00.8: a conflict can be tried again', async () => {
    let conflicts = 1;
    const { user } = await afterBooking({ arrange: (_state, server) => {
      const answer = server.handlerFor('POST', reversalOf(501));
      server.on('POST', reversalOf(501), (request) => (conflicts-- > 0 ? problem(409, 'CONCURRENT_MODIFICATION') : answer(request)));
    } });
    await user.click(undo());
    await pageBecomes(() => expect(document.querySelector('.booked-notice [role="alert"]')).not.toBeNull());
    await user.click(undo());
    await confirmation('Undone.');
  });

  it('W00.8: the next booking takes its place, but not while it is being undone', async () => {
    const held = holdAnswers('POST', reversalOf(501));
    const { user, notice } = await afterBooking({ arrange: (_state, server) => held.before(server) });
    await user.click(undo());
    bookingDone('spoilage', { transaction: transaction(503) });
    await confirmation('Booked as spoiled: 100 ml Milk');
    expect(notice).toBeInTheDocument();
    held.open();
    await confirmation('Undone. Consumed');
    await fireEvent.pointerLeave(notice); // the button the test pointed at has gone
    bookingDone('opening', { transaction: transaction(504) });
    await removed(notice);
    await confirmation('Opened: 100 ml Milk');
    expect(document.querySelectorAll('.booked-notice')).toHaveLength(1);
  });

  it('W00.8: it stays when the page changes and can be used while a dialog is open', async () => {
    withBookings(['consumption']);
    const { user, router, notice } = await afterBooking();
    await user.click(screen.getByRole('button', { name: 'Consume: Milk' }));
    const dialog = await onPage(() => screen.queryByRole('dialog'));
    await pageBecomes(() => expect(dialog).toContainElement(document.activeElement as HTMLElement));
    await fireEvent.keyDown(document.activeElement as Element, { key: 'z', code: 'KeyZ', altKey: true });
    expect(undo()).toHaveFocus();
    await user.keyboard('{Enter}');
    await confirmation('Undone.');
    await pageBecomes(() => expect(dialog).toContainElement(document.activeElement as HTMLElement));
    await router.push('/products');
    expect(notice).toBeInTheDocument();
  });
});

describe('what the confirmation names (W00.8)', () => {
  it.each(EVERY_KIND)('W00.8: %s has a confirmation of its own; without a transaction there is no "undo"', async (kind: BookingKind) => {
    await renderStockForBooking();
    bookingDone(kind, {}, 'Milk');
    const notice = await confirmation(/: Milk/);
    expect(within(notice).queryByRole('button', { name: 'Undo' })).toBeNull();
  });

  it('W00.8, FM-BK-10: the amount entered, a moved entry with what it holds, new parts not twice, and at most three rows', async () => {
    await renderStockForBooking();
    const pack = { id: 4, name: 'Package', namePlural: 'Packages', abbreviation: 'pack', decimals: 2, kind: 'PACKAGE' as const };
    bookingDone('transfer', { transaction: transaction(601, [row({ enteredAmount: 0.5, enteredUnit: pack, amount: -500 }),
      row({ id: 2, entryCreated: true, amount: 500 })], 'TRANSFER') });
    await pageBecomes(() => expect(plain(document.querySelector('.booked-notice')?.textContent)).toMatch(/^Moved: 0\.5 pack Milk(?!,)/));
    bookingDone('transfer', { transaction: transaction(602, [row({ amount: 0, amountNew: 1000 })], 'TRANSFER') });
    await confirmation('Moved: 1,000 ml Milk');
    bookingDone('purchase', { transaction: transaction(603, [1, 2, 3, 4, 5].map((id) => row({ id, entryCreated: true, amount: id })), 'PURCHASE') });
    await confirmation('Purchased: 1 ml Milk, 2 ml Milk, 3 ml Milk and 2 more');
  });
});


describe('stock entries saved together in their table (W06.6, FM-BK-3)', () => {
  const moved = (): StockTransactionResponse => transaction(501, [row({ amount: 0, amountNew: 1000 })], 'TRANSFER');
  const corrected = (): StockTransactionResponse => transaction(502, [row({ amount: 0, amountNew: 1000 })], 'INVENTORY');

  /** Both transactions of a save, confirmed on the stock page. */
  async function afterSave({ arrange, ...options }: BookingPageOptions = {}) {
    const transactions = [moved(), corrected()];
    const app = await renderStockForBooking({ ...options, arrange: (state, server, changes) => {
      state.transactions.push(...transactions);
      arrange?.(state, server, changes);
    } });
    const [first, second] = transactions as [StockTransactionResponse, StockTransactionResponse];
    bookingDone('entries', { transaction: first, later: [second], detailsChanged: true });
    return { ...app, notice: await confirmation('Moved: 1,000 ml Milk · Dates corrected: 1,000 ml Milk') };
  }
  const STAYS = 'Container type, tare and note stay as they were saved.';

  it('W06.6, FM-BK-3: "undo" reverses the correction first, then the transfer, and says what it does not restore', async () => {
    const { user, server, booking, notice } = await afterSave();
    expect(notice).toHaveTextContent(STAYS);
    await user.click(undo());
    await confirmation('Undone. Moved: 1,000 ml Milk · Dates corrected: 1,000 ml Milk');
    expect(booking.transactions.map(({ reversesTransactionId }) => reversesTransactionId)).toEqual([undefined, undefined, 502, 501]);
    const keys = [502, 501].map((id) => server.requestsTo('POST', reversalOf(id))[0]?.headers.get('Idempotency-Key'));
    expect(new Set(keys).size).toBe(2);
    expect(notice).toHaveTextContent(STAYS);
    expect(notice).not.toHaveTextContent('Only a part');
  });

  it('W06.6: a save of dates alone is one correction, and nothing is said of what was not saved', async () => {
    await renderStockForBooking();
    bookingDone('entries', { transaction: corrected() });
    const notice = await confirmation(/^Dates corrected: 1,000 ml Milk/);
    expect(notice).not.toHaveTextContent(STAYS);
  });

  it('W06.6, FM-BK-3: when the transfer is not undone after the correction, that is said, and "undo" goes on with the transfer', async () => {
    let conflicts = 1;
    const { user, server, booking, notice } = await afterSave({ arrange: (_state, fake) => {
      const answer = fake.handlerFor('POST', reversalOf(501));
      fake.on('POST', reversalOf(501), (request) => (conflicts-- > 0 ? problem(409, 'CONCURRENT_MODIFICATION') : answer(request)));
    } });
    const reads = server.requestsTo('GET', '/api/v1/stock').length;
    await user.click(undo());
    await confirmation('Only a part has been undone. Still booked: Moved: 1,000 ml Milk');
    await pageBecomes(() => expect(server.requestsTo('GET', '/api/v1/stock').length).toBeGreaterThan(reads));
    await user.click(undo());
    await confirmation('Undone. Moved');
    expect(notice).not.toHaveTextContent('Only a part');
    expect(server.requestsTo('POST', reversalOf(502))).toHaveLength(1);
    expect(booking.transactions.filter(({ type }) => type === 'REVERSAL')).toHaveLength(2);
  });

  it('W06.6, FM-BK-3, FM-BK-6: what is still booked is not claimed while the undoing goes on, nor when nobody knows', async () => {
    const held = holdAnswers('POST', reversalOf(501));
    const { user, server, booking, notice } = await afterSave({ arrange: (_state, fake) => {
      loseAnswers(fake, reversalOf(501));
      held.before(fake);
    } });
    await user.click(undo());
    await pageBecomes(() => expect(server.requestsTo('POST', reversalOf(501))).toHaveLength(1)); // the correction is undone, the transfer on its way
    expect(notice).not.toHaveTextContent('Still booked');
    held.open();
    await confirmation('Undone for certain: Dates corrected: 1,000 ml Milk.');
    expect(notice).toHaveTextContent('nobody knows whether this was undone as well: Moved: 1,000 ml Milk.');
    expect(notice).not.toHaveTextContent('Still booked');
    expect(notice).not.toHaveTextContent('Nobody knows whether this was undone.');
    await user.click(undo());
    await confirmation('Undone. Moved');
    expect(notice).not.toHaveTextContent('for certain');
    expect(server.requestsTo('POST', reversalOf(502))).toHaveLength(1);
    expect(booking.transactions.filter(({ type }) => type === 'REVERSAL')).toHaveLength(2);
  });

  it('W06.6, FM-BK-6: a lock that refuses the repetition says nothing about the lost one', async () => {
    let requests = 0;
    const { user, notice } = await afterSave({ arrange: (_state, fake) => {
      const answer = fake.handlerFor('POST', reversalOf(501));
      fake.on('POST', reversalOf(501), async (request) => {
        requests += 1;
        if (requests === 2) {
          return problem(409, 'CONCURRENT_MODIFICATION');
        }
        const answered = await answer(request);
        if (requests === 1) {
          throw new TypeError('connection lost');
        }
        return answered;
      });
    } });
    await user.click(undo());
    await confirmation('Undone for certain');
    await user.click(undo());
    await pageBecomes(() => expect(requests).toBe(2));
    await confirmation('Undone for certain');
    expect(notice).not.toHaveTextContent('Still booked');
  });

  it('W06.6, FM-BK-6: a lost answer in the middle repeats only that reversal, with its key', async () => {
    const { user, server, booking } = await afterSave({ arrange: (_state, fake) => loseAnswers(fake, reversalOf(502)) });
    await user.click(undo());
    await confirmation('Nobody knows whether this was undone.');
    expect(server.requestsTo('POST', reversalOf(501))).toHaveLength(0);
    await user.click(undo());
    await confirmation('Undone.');
    const used = server.requestsTo('POST', reversalOf(502)).map((request) => request.headers.get('Idempotency-Key'));
    expect(used).toHaveLength(2);
    expect(new Set(used).size).toBe(1);
    expect(booking.transactions.filter(({ type }) => type === 'REVERSAL')).toHaveLength(2);
  });
});
