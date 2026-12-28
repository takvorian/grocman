import { fireEvent, screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { StockBookingResponse, StockTransactionResponse } from '@/api';
import { bookingDone, type BookingKind } from '@/shared/booking';
import { confirmation, renderBooking, renderStockForBooking, UNDOER, type BookingPageOptions } from '@/test/booking/bookingPages';
import { EVERY_KIND, withBookings } from '@/test/booking/testBookings';
import { loseAnswers, reversalOf, type BookingState } from '@/test/booking/bookingServer';
import { onPage, pageBecomes, removed } from '@/test/events';
import { holdAnswers, plain } from '@/test/pageActions';
import { problem } from '@/test/masterData/masterDataServer';
import { MILLILITRE } from '@/test/stock/stockServer';

const row = (more: Partial<StockBookingResponse> = {}): StockBookingResponse => ({
  id: 1, stockEntryId: 101, product: { id: 1, name: 'Milk' }, unit: MILLILITRE, entryCreated: false, amount: -100, amountOld: 1000,
  amountNew: 900, locationTo: { id: 1, name: 'Fridge' }, openedNew: false, ...more });
const transaction = (id = 501, rows = [row()], type: StockTransactionResponse['type'] = 'CONSUME'): StockTransactionResponse =>
  ({ id, type, source: 'WEB', occurredAt: '2026-12-26T12:00:00Z', createdAt: '2026-12-26T12:00:00Z', rows });

/** The stock page after a booking that the server knows. */
async function afterBooking(options: BookingPageOptions = {}, others: StockTransactionResponse[] = []) {
  const booked = transaction();
  const app = await renderStockForBooking({ ...options, arrange: (state: BookingState, server) => {
    state.transactions.push(booked, ...others);
    options.arrange?.(state, server);
  } });
  bookingDone('consumption', { transaction: booked });
  const notice = await confirmation('Consumed: 100 ml Milk');
  return { ...app, booked, notice };
}
const undo = () => screen.getByRole('button', { name: 'Undo' });
const TEN_SECONDS = 10_000;

/** The timers of the page stand still until the test moves them; the waits of the tests go on. */
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'], shouldAdvanceTime: true });
});
afterEach(() => {
  vi.useRealTimers();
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
    await vi.advanceTimersByTimeAsync(TEN_SECONDS - 2000);
    expect(notice).toBeInTheDocument();
    await vi.advanceTimersByTimeAsync(2500);
    await removed(notice);
  });

  it('W00.8, FM-BK-3: "undo" reverses the booking with a key of its own, the stock is read again and the focus returns', async () => {
    const { user, server, notice } = await afterBooking();
    const search = screen.getByRole('searchbox');
    search.focus();
    await fireEvent.keyDown(search, { key: 'z', code: 'KeyZ', altKey: true });
    expect(undo()).toHaveFocus();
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
    const { user, notice } = await afterBooking({}, [transaction(502)]);
    await user.click(undo());
    await confirmation('Later bookings changed the same stock. Reverse those first.');
    expect(within(within(notice).getByRole('list', { name: 'Later bookings' })).getAllByRole('listitem')
      .map((item) => plain(item.textContent))).toEqual([expect.stringMatching(/^Consumption, 12\/26\/2026/)]);
    expect(screen.queryByRole('button', { name: 'Undo' })).toBeNull();
    await vi.advanceTimersByTimeAsync(3 * TEN_SECONDS);
    expect(notice).toBeInTheDocument();
    await user.click(within(notice).getByRole('button', { name: 'Dismiss confirmation' }));
    await removed(notice);
    expect(document.body).not.toHaveFocus();
  });

  it('W00.8, FM-BK-6: after a lost answer "undo" goes again with the same key and reverses once', async () => {
    const { user, server, booking } = await afterBooking({ arrange: (_state, fake) => loseAnswers(fake, reversalOf(501)) });
    await user.click(undo());
    await confirmation('Nobody knows whether this was undone.');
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

  it('W00.8: it stays when the page changes, goes with the session, and can be used while a dialog is open', async () => {
    withBookings(['consumption']);
    const { user, router, notice, session } = await afterBooking();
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
    void session.expire();
    await removed(notice);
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
    const pack = { id: 4, name: 'Package', namePlural: 'Packages', abbreviation: 'pack', decimals: 2 };
    bookingDone('transfer', { transaction: transaction(601, [row({ enteredAmount: 0.5, enteredUnit: pack, amount: -500 }),
      row({ id: 2, entryCreated: true, amount: 500 })], 'TRANSFER') });
    await pageBecomes(() => expect(plain(document.querySelector('.booked-notice')?.textContent)).toMatch(/^Moved: 0\.5 pack Milk(?!,)/));
    bookingDone('transfer', { transaction: transaction(602, [row({ amount: 0, amountNew: 1000 })], 'TRANSFER') });
    await confirmation('Moved: 1,000 ml Milk');
    bookingDone('purchase', { transaction: transaction(603, [1, 2, 3, 4, 5].map((id) => row({ id, entryCreated: true, amount: id })), 'PURCHASE') });
    await confirmation('Purchased: 1 ml Milk, 2 ml Milk, 3 ml Milk and 2 more');
  });
});

