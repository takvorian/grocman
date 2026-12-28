import { describe, expect, it } from 'vitest';
import type { StockOverviewResponse } from '@/api';
import { FakeServer } from '@/test/fakeServer';
import { GRAM, installStockServer, STOCK_PATH, stockedEntry, type StockedProduct } from './stockServer';

const productOf = (id: number, name: string, lastPrice?: number): StockedProduct => ({
  product: { id, name }, kind: 'FOOD', tags: [], active: true, barcodes: [], unit: GRAM, statuses: [], lastPrice,
  entries: [stockedEntry(id, { id, name }, 'Pantry', { amount: 5, unit: GRAM })],
});

async function totals(...products: StockedProduct[]): Promise<StockOverviewResponse['totals']> {
  const server = new FakeServer();
  installStockServer(server, { products });
  const answer = await server.fetch(new Request(`http://localhost${STOCK_PATH}`));
  return (await answer.json() as StockOverviewResponse).totals;
}

/** The stand-in answers like the backend (StockValues, StockOverviewIT), or tests prove nothing. */
describe('the test server of the stock overview', () => {
  it('FM-S-7: a last known price of 0 is a price; only without any price an entry counts as without one', async () => {
    expect(await totals(productOf(1, 'Free', 0), productOf(2, 'Seen', 1.5), productOf(3, 'Unknown')))
      .toMatchObject({ entries: 3, entriesAtLastPrice: 2, entriesWithoutPrice: 1 });
  });

  it('FM-S-7: an entry with a price of its own counts in neither number, also a price of 0', async () => {
    const own = productOf(4, 'Gift');
    own.entries = [stockedEntry(4, own.product, 'Pantry', { amount: 5, unit: GRAM }, { value: 0 })];
    expect(await totals(own)).toMatchObject({ entries: 1, entriesAtLastPrice: 0, entriesWithoutPrice: 0 });
  });
});
