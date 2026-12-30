import { beforeEach, describe, expect, it } from 'vitest';
import type { NotificationResponse, TransferRequest } from '@/api';
import { bookingHousehold, installBookingServer, reversalOf } from '@/test/booking/bookingServer';
import { FakeServer, TEST_ORIGIN, withPermissions } from '@/test/fakeServer';
import { installStockServer, removeEntry, stockHousehold } from '@/test/stock/stockServer';
import { installStockListsServer, LEFTOVERS, SUMMARY, TRANSACTIONS } from '@/test/stock/stockListsServer';
import {
  installNotificationServer, move, NOTIFICATIONS, MAX_READ, notificationState, READ, run, TRANSFERS, type NotificationState,
} from './notificationsServer';

/** The stand-in answers like the backend (NotificationsIT, TransferIT, StockStatusIT). */
let server: FakeServer;
let state: NotificationState;
const KEY = '00000000-0000-4000-8000-000000000001';

async function get<T>(path: string): Promise<T> {
  return (await server.fetch(new Request(`${TEST_ORIGIN}${path}`))).json() as Promise<T>;
}
async function post(path: string, body?: object, key?: string): Promise<{ status: number; body: Record<string, unknown> }> {
  const answer = await server.fetch(new Request(`${TEST_ORIGIN}${path}`, { method: 'POST',
    ...(body === undefined ? {} : { body: JSON.stringify(body) }), headers: key === undefined ? {} : { 'Idempotency-Key': key } }));
  const text = await answer.text();
  return { status: answer.status, body: text === '' ? {} : JSON.parse(text) as Record<string, unknown> };
}
const list = (query = ''): Promise<{ content: NotificationResponse[]; totalElements: number }> => get(`${NOTIFICATIONS}${query}`);
const toFridge = (id = 105): TransferRequest => ({ lines: [{ stockEntryId: id, locationId: 1 }] });
const codes = ({ body }: { body: Record<string, unknown> }): unknown[] =>
  (body.errors as { field: string; code: string }[] | undefined ?? []).map(({ field, code }) => `${field} ${code}`);

beforeEach(() => {
  server = new FakeServer();
  state = notificationState(bookingHousehold(stockHousehold()));
  installStockServer(server, state.booking.stock);
  installBookingServer(server, state.booking);
  installStockListsServer(server, state.booking);
  installNotificationServer(server, state);
  run(state);
});

describe('test server of the notifications', () => {
  it('FM-N-1: one per event, the newest first, with product and entry as they are now', async () => {
    state.now = '2026-12-27T08:00:00Z';
    move(state, 105, 1);
    run(state);
    move(state, 105, 3);
    run(state);
    const { content, totalElements } = await list();
    expect(totalElements).toBe(4);
    expect(content[0]).toEqual({ id: 5, type: 'TO_CHILL', createdAt: '2026-12-27T08:00:00Z', read: false, product: { id: 3, name: 'Cheese' },
      stockEntry: expect.objectContaining({ id: 105, version: 5, amount: 200, location: { id: 3, name: 'Pantry' }, chillFrom: '2026-12-26' }) as object,
      targetLocation: { id: 1, name: 'Fridge' } });
    expect(content.find(({ type }) => type === 'BELOW_MIN')).toMatchObject({ minimumStock: { amount: 2000, missing: 1500, incomplete: false } });
    run(state);
    expect((await list()).totalElements).toBe(4); // nothing twice
  });

  it('FM-N-1: a booking changes no notification before the next run; what is resolved is listed only with since', async () => {
    await post(TRANSFERS, toFridge(), KEY);
    expect((await list()).content.map(({ type }) => type)).toContain('TO_CHILL');
    run(state);
    expect((await list()).content.map(({ type }) => type)).not.toContain('TO_CHILL');
    expect((await list('?since=2026-12-26T00:00:00Z')).totalElements).toBe(4);
  });

  it('FM-N-1: an open one whose entry was deleted is neither shown nor counted, one of an entry used up is', async () => {
    const [milk] = state.booking.stock.products;
    const [first] = milk?.entries ?? [];
    removeEntry(state.booking.stock, 101);
    expect((await list()).totalElements).toBe(3);
    state.booking.closed.set(101, { of: milk as never, entry: first as never });
    expect((await list()).content.find(({ stockEntry }) => stockEntry?.id === 101)?.stockEntry).toMatchObject({ amount: 0,
      closedAt: expect.any(String) as string });
  });

  it('FM-N-1: a resolved one whose product was deleted names neither product nor entry', async () => {
    await post(TRANSFERS, toFridge(), KEY);
    run(state);
    state.booking.stock.products = state.booking.stock.products.filter(({ product }) => product.id !== 3);
    const resolved = (await list('?since=2026-12-26T00:00:00Z')).content.find(({ type }) => type === 'TO_CHILL');
    expect(resolved).toEqual({ id: expect.any(Number) as number, type: 'TO_CHILL', createdAt: state.now, resolvedAt: state.now, read: false });
  });

  it('FM-N-2: unread counts what the user has not read; marking twice changes nothing, an unknown one is no error', async () => {
    expect((await post(READ, { ids: [1, 1, 99] })).status).toBe(204);
    expect((await post(READ, { ids: [1] })).status).toBe(204);
    expect((await post(READ, { ids: [] })).status).toBe(204);
    expect((await list('?unread=true&size=1')).totalElements).toBe(3);
    state.off.add('BELOW_MIN');
    expect((await list()).totalElements).toBe(3);
  });

  it('FM-N-2: marks all or nothing: at most 500 at once, each an id, with STOCK_READ', async () => {
    expect(codes(await post(READ, {}))).toEqual(['ids NOT_NULL']);
    expect(codes(await post(READ, { ids: [1, null] }))).toEqual(['ids[1] NOT_NULL']);
    expect(codes(await post(READ, { ids: Array.from({ length: MAX_READ + 1 }, (_, id) => id) }))).toEqual(['ids SIZE']);
    server.user = withPermissions('SETTINGS_ADMIN');
    expect((await post(READ, { ids: [1] })).status).toBe(403);
    expect(state.read.size).toBe(0);
  });

  it('FM-CH-4: names no target that does not cool', async () => {
    state.chillAt[3] = 2;
    expect((await list()).content.find(({ type }) => type === 'TO_CHILL')).not.toHaveProperty('targetLocation');
  });

  it('FM-BK-11, D54: moves an entry once per key and undoes it', async () => {
    expect(codes(await post(TRANSFERS, toFridge()))).toEqual(['Idempotency-Key REQUIRED']);
    expect(codes(await post(TRANSFERS, toFridge(), 'no-uuid'))).toEqual(['Idempotency-Key INVALID']);
    const first = await post(TRANSFERS, toFridge(), KEY);
    expect(await post(TRANSFERS, toFridge(), KEY)).toEqual(first);
    expect((await post(TRANSFERS, toFridge(101), KEY)).status).toBe(409);
    expect(first.body.transaction).toMatchObject({ id: 501, rows: [{ amount: 0, amountNew: 200, locationFrom: { id: 3 }, locationTo: { id: 1 } }] });
    expect((await post(reversalOf(501), {}, KEY.replace('1', '2'))).status).toBe(200);
    expect((await list()).content.find(({ type }) => type === 'TO_CHILL')?.stockEntry?.location).toEqual({ id: 3, name: 'Pantry' });
    expect((await post(reversalOf(600), {}, KEY)).status).toBe(404);
  });

  it('FM-BK-11, FM-BK-12: refuses what the backend refuses, entries used up first', async () => {
    const asked = async (body: object) => codes(await post(TRANSFERS, body, KEY));
    expect(await asked(toFridge(101))).toEqual(['lines[0].locationId SAME_LOCATION']);
    expect(await asked(toFridge(999))).toEqual(['lines[0].stockEntryId UNKNOWN_ID']);
    expect(await asked({ lines: [{ stockEntryId: 105, locationId: 9 }] })).toEqual(['lines[0].locationId UNKNOWN_ID']);
    state.locations.push({ id: 8, name: 'Old fridge', type: 'COOLING', isInactive: true });
    expect(await asked({ lines: [{ stockEntryId: 105, locationId: 8 }] })).toEqual(['lines[0].locationId REFERENCE_INACTIVE']);
    expect(await asked({ lines: [...toFridge().lines, ...toFridge().lines] })).toEqual(['lines[1].stockEntryId DUPLICATE']);
    state.notFreezable.add(3);
    expect(await asked({ lines: [{ stockEntryId: 105, locationId: 2 }] })).toEqual(['lines[0].confirmNotFreezable NOT_FREEZABLE']);
    Object.assign(state.booking.types.find(({ bookingType }) => bookingType === 'TRANSFER') ?? {}, { required: true });
    expect(await asked({ ...toFridge() })).toEqual(['keyId REQUIRED']);
    expect(await asked({ ...toFridge(), keyId: 7 })).toEqual(['keyId UNKNOWN_ID']);
    state.inactiveKeys.add(8);
    expect(await asked({ ...toFridge(), keyId: 8 })).toEqual(['keyId REFERENCE_INACTIVE']);
    const [cheese] = state.booking.stock.products[2]?.entries ?? [];
    removeEntry(state.booking.stock, 105);
    state.booking.closed.set(105, { of: state.booking.stock.products[2] as never, entry: cheese as never });
    const closed = await post(TRANSFERS, toFridge(), KEY);
    expect([closed.status, ...codes(closed)]).toEqual([422, 'lines[0].stockEntryId STOCK_ENTRY_CLOSED']);
    expect(() => move(state, 999, 1)).toThrow('no entry 999');
  });

  it('W02.1, FM-S-6, FM-BK-18: counters, leftovers by due date, and the bookings, the latest first', async () => {
    expect(await get(SUMMARY)).toEqual({ expired: 1, expiring: 1, toChill: 1, belowMinimum: 1 });
    const leftovers = await get<{ content: { entry: { id: number } }[] }>(`${LEFTOVERS}?size=3`);
    expect(leftovers.content.map(({ entry }) => entry.id)).toEqual([101, 102, 104]);
    await post(TRANSFERS, toFridge(), KEY);
    await post(reversalOf(501), {}, KEY.replace('1', '3'));
    expect((await get<{ content: object[] }>(TRANSACTIONS)).content).toMatchObject([
      { type: 'REVERSAL', transactionId: 502, reversesTransactionId: 501, reversible: false },
      { type: 'TRANSFER', transactionId: 501, reversedByTransactionId: 502, reversible: false }]);
  });
});
