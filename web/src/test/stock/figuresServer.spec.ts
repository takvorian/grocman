import { beforeEach, describe, expect, it } from 'vitest';
import type { Permission, ProductFiguresResponse } from '@/api';
import { bookingHousehold, type BookingState } from '@/test/booking/bookingServer';
import { FakeServer, withPermissions } from '@/test/fakeServer';
import { booked, bookedRow } from '@/test/journal/journalServer';
import { household, installProductsServer } from '@/test/products/productsServer';
import { figuresPath, installFiguresServer } from './figuresServer';
import { GRAM, MILLILITRE, stockHousehold } from './stockServer';

/** The stand-in answers like the backend (ProductFiguresIT), or tests prove nothing. */
const MILK = { id: 1, name: 'Milk' };
const NOW = new Date().toISOString();
let server: FakeServer;
let state: BookingState;
beforeEach(() => {
  server = new FakeServer();
  installProductsServer(server, household());
  state = bookingHousehold(stockHousehold());
  installFiguresServer(server, state);
});

async function ask(id: number,
  ...permissions: Permission[]): Promise<{ status: number; body: ProductFiguresResponse }> {
  server.user = withPermissions(...permissions);
  const answer = await server.fetch(new Request(`http://localhost${figuresPath(id)}`));
  return { status: answer.status, body: await answer.json() as ProductFiguresResponse };
}
const read = async (id: number): Promise<ProductFiguresResponse> =>
  (await ask(id, 'STOCK_READ', 'MASTERDATA_READ')).body;
const used = (id: number, unit: typeof GRAM, amount: number, occurredAt = NOW) =>
  booked(id, 'CONSUME', occurredAt, [bookedRow(id * 10, 101, MILK, unit, { amount: -amount })]);

describe('the test server of the key figures (D73)', () => {
  it('W04.2: nothing known is absent; nothing in stock and nothing used up are 0', async () => {
    const { stock, averagePrice, usage, ...rest } = await read(5);
    expect(stock).toEqual({ stockAmount: { amount: 0, unit: expect.objectContaining({ id: GRAM.id }) as unknown },
      amountsByState: [] });
    expect(averagePrice).toMatchObject({ count: 0, notComparable: 0 });
    expect(averagePrice).not.toHaveProperty('price');
    expect(rest).toEqual({ product: { id: 5, name: 'Salt' } });
    expect(usage.consumption).toMatchObject({ amount: { amount: 0 }, notConverted: [] });
  });

  it('D63: no average without MASTERDATA_READ, nothing at all without STOCK_READ, 404 for an unknown product',
    async () => {
    expect((await ask(1, 'STOCK_READ')).body).not.toHaveProperty('averagePrice');
    expect((await ask(1, 'MASTERDATA_READ')).status).toBe(403);
    expect((await ask(99, 'STOCK_READ')).status).toBe(404);
  });

  it('W04.2: the usage of today and the 29 days before; another unit stands apart; what was reversed does not count',
    async () => {
    state.transactions.push(used(601, MILLILITRE, 200), used(602, GRAM, 5),
      used(603, MILLILITRE, 50, '2020-01-01T10:00:00Z'),
      { ...used(604, MILLILITRE, 7), reversedByTransactionId: 605 });
    expect((await read(1)).usage.consumption)
      .toMatchObject({ amount: { amount: 200 }, notConverted: [{ amount: 5, unit: { id: GRAM.id } }] });
  });

  it('W04.2: without anything that converts there is no amount, which is not 0', async () => {
    state.transactions.push(used(601, GRAM, 5));
    expect((await read(1)).usage.consumption).not.toHaveProperty('amount');
  });

  it('W04.2: the last purchase is that of the latest day with all its lines, without price if one line has none',
    async () => {
    const bought = (id: number, entry: number, more: object) => booked(id, 'PURCHASE', '2026-12-20T09:00:00Z',
      [bookedRow(id * 10, entry, MILK, MILLILITRE, { entryCreated: true, amount: 1000, ...more })]);
    state.transactions.push(bought(601, 101, { value: 1.19 }));
    expect((await read(1)).lastPurchase)
      .toMatchObject({ transactionId: 601, date: '2026-12-14', price: 1.19, store: { name: 'ALDI' } });
    state.transactions.push(bought(602, 102, {}));
    const { lastPurchase } = await read(1);
    expect(lastPurchase).toMatchObject({ transactionId: 602, date: '2026-12-15', amount: { amount: 1000 } });
    expect(lastPurchase).not.toHaveProperty('price');
  });
});
