import { screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { ProductFiguresResponse } from '@/api';
import { stockChanged } from '@/shared/booking';
import { confirmation, openedDialog } from '@/test/booking/bookingPages';
import { useUp } from '@/test/booking/bookingServer';
import { onPage, pageBecomes, routeIs } from '@/test/events';
import { jsonResponse } from '@/test/fakeServer';
import { problem } from '@/test/masterData/masterDataServer';
import { plain } from '@/test/pageActions';
import { text } from '@/test/products/productPages';
import { renderStocked, type StockedPageOptions } from '@/test/products/stockedProductPages';
import { figuresPath } from '@/test/stock/figuresServer';
import { STOCK_READER } from '@/test/products/stockedProductPages';
import { GRAM, MILLILITRE, PIECE } from '@/test/stock/stockServer';

/** W04.2, D73: the key figures beside the master data. */
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], shouldAdvanceTime: true, now: new Date('2026-12-28T12:00:00Z') });
});
afterEach(() => {
  vi.useRealTimers();
});

const region = (): HTMLElement => screen.getByRole('region', { name: /^(Key figures|Kennzahlen)$/ });
/** What is said about each figure, by its name. */
const figures = (): Record<string, string> => Object.fromEntries([...region().querySelectorAll('dl > div')]
  .map((part) => [plain(part.querySelector('dt')?.textContent),
    [...part.querySelectorAll('dd')].map((dd) => plain(dd.textContent)).join(' | ')]));

async function open(id: number, name: string, options: StockedPageOptions = {}) {
  const app = await renderStocked(String(id), name, options);
  await onPage(() => region().querySelector('dl'));
  return app;
}

/** The figures of Milk as a server would send them, with what the test is about. */
const answering = (more: Partial<ProductFiguresResponse>): StockedPageOptions => ({ arrange: (_state, server) => {
  server.on('GET', figuresPath(1), () => jsonResponse({ product: { id: 1, name: 'Milk' },
    stock: { stockAmount: { amount: 0, unit: MILLILITRE }, amountsByState: [] },
    stockFigures: { entries: 0, entriesAtLastPrice: 0, entriesWithoutPrice: 0, value: 0,
      openedAmount: { amount: 0, unit: MILLILITRE } },
    usage: { from: '2026-11-29', to: '2026-12-28',
      consumption: { amount: { amount: 0, unit: MILLILITRE }, notConverted: [] },
      spoilage: { amount: { amount: 0, unit: MILLILITRE }, notConverted: [] } },
        ...more } satisfies ProductFiguresResponse));
} });

describe('the key figures of a product (W04.2, D73)', () => {
  it('W04.2: stock, average price with its period, the last purchase and the usage of 30 days, as the server says them',
    async () => {
    const { server } = await open(1, 'Milk');
    expect(figures()).toEqual({
      Stock: '1,500 ml (1.4 pack)', Opened: '500 ml', Value: '€1.79',
      'Average price': '€0.0012 per ml | Prices: 1, 12/28/2025 to 12/28/2026',
      'Last purchase': '12/14/2026: 1,000 ml | for €1.19 | Store: ALDI',
      Consumption: '300 ml', Spoilage: '0 ml',
    });
    expect(plain(region().textContent)).toContain('Consumption and spoilage from 11/29/2026 to 12/28/2026');
    expect(plain(region().textContent)).not.toContain('Child products');
    expect(server.requestsTo('GET', figuresPath(1))).toHaveLength(1);
  });

  it('W04.2: the stock by state, with the part that has none', async () => {
    await open(2, 'Flour');
    expect(figures().Stock).toBe('1,500 g | of which 1,250 g without state | of which 250 g cooked');
    expect(figures()['Last purchase']).toBe('never bought');
  });

  it('W04.2, W21: the last purchase leads to its booking in the journal', async () => {
    const { user, router } = await open(1, 'Milk');
    await user.click(screen.getByRole('link', { name: 'Booking of the last purchase' }));
    await routeIs(router, (route) => expect(route.fullPath).toBe('/journal?transactionId=501'));
  });

  it('W21.4, Q-SEC-7: there is no link to that booking for who may not open the journal', async () => {
    await open(1, 'Milk', { permissions: STOCK_READER });
    expect(figures()['Last purchase']).toContain('12/14/2026');
    expect(within(region()).getAllByRole('link').map(({ textContent }) => plain(textContent)))
      .toEqual(['Single entries']);
  });

  it.each<[string, Partial<ProductFiguresResponse>, string[]]>([
    ['neither is said to be missing', {}, ['Stock', 'Opened', 'Consumption', 'Spoilage']],
    ['a purchase all the same is shown',
      { lastPurchase: { transactionId: 501, date: '2026-12-01', amount: { amount: 3, unit: PIECE } } },
      ['Stock', 'Opened', 'Last purchase', 'Consumption', 'Spoilage']],
  ])('FM-PR-8, FM-CK-9: a dish has no prices and is cooked, not bought: %s', async (_name, more, expected) => {
    const averagePrice = { unit: PIECE, count: 0, notComparable: 0, to: '2026-12-28' };
    await open(2, 'Flour', { arrange: ({ details }, server) => {
      details[2] = { ...details[2], kind: 'DISH' };
      const answer = server.handlerFor('GET', figuresPath(2));
      server.on('GET', figuresPath(2), async (request) => jsonResponse(
        { ...await (await answer(request)).json() as ProductFiguresResponse, averagePrice, ...more }));
    } });
    expect(Object.keys(figures())).toEqual(expected);
    expect(region()).not.toHaveTextContent(/price/i);
  });

  it('D73: what cannot be computed is said, never as 0 or as a dash', async () => {
    await open(1, 'Milk', answering({
      averagePrice: { unit: MILLILITRE, count: 0, notComparable: 2, to: '2026-12-28' },
      lastPurchase: { transactionId: 501, date: '2026-12-01', amount: { amount: 3, unit: PIECE } },
      usage: { from: '2026-11-29', to: '2026-12-28',
        consumption: { notConverted: [{ amount: 3, unit: PIECE }, { amount: 5, unit: GRAM }] },
        spoilage: { amount: { amount: 10, unit: MILLILITRE }, notConverted: [{ amount: 1, unit: PIECE }] } } }));
    expect(figures()).toEqual({
      Stock: '0 ml', Opened: '0 ml', Value: '€0.00',
      'Average price': 'not known | until 12/28/2026 | Prices in another unit that are not counted: 2',
      'Last purchase': '12/01/2026: 3 pcs | price not known',
      Consumption:
        'cannot be given in the stock unit | in addition, not converted: 3 pcs | in addition, not converted: 5 g',
      Spoilage: '10 ml | in addition, not converted: 1 pcs',
    });
  });

  it('W04.2, FM-S-5, D73: how far the value is known is said in the words of the stock page', async () => {
    const stockFigures = { entries: 5, value: 3.5, entriesAtLastPrice: 1, entriesWithoutPrice: 2, openedAmount: { amount: 250, unit: MILLILITRE } };
    await open(1, 'Milk', answering({ stockFigures }));
    expect(figures()).toMatchObject({ Opened: '250 ml', Value: '€3.50'
      + ' | 1 entry has no price of its own and counts with the last known price of its product.'
      + ' | For 2 entries no price is known; they are not in the value.' });
  });

  it('W04.2, D73: a value of which nothing is known is not 0', async () => {
    await open(1, 'Milk', answering({ stockFigures: { entries: 1, entriesAtLastPrice: 0, entriesWithoutPrice: 1,
      openedAmount: { amount: 0, unit: MILLILITRE } } }));
    expect(figures().Value).toBe('not known | For 1 entry no price is known; it is not in the value.');
  });

  it('W04.2, D46: price, unit and count of the average are those the server calls readable, else those of the stock unit', async () => {
    const averagePrice = { unit: MILLILITRE, price: 0.0123, count: 1, notComparable: 4, to: '2026-12-28' };
    const { server } = await open(1, 'Milk', answering({
      averagePrice: { ...averagePrice, readable: { price: 12.3456, unit: { ...MILLILITRE, id: 5, name: 'Litre' }, count: 4 } } }));
    expect(figures()['Average price']).toBe('€12.3456 per Litre | Prices: 4, until 12/28/2026'); // how many it does not count in the larger unit the server does not say
    expect(server.requests.filter(({ url }) => /prices|unit-conversions\/resolve/.test(url))).toEqual([]);
  });

  it('D63, W04.2: without the right to read master data there is no average, and nothing is said about it', async () => {
    await open(1, 'Milk', answering({}));
    expect(figures()).not.toHaveProperty('Average price');
  });

  it('D73: child products are not included, which is said where there are any', async () => {
    await open(3, 'Cheese');
    expect(within(region()).getByText('Child products are not included in these figures.')).toBeInTheDocument();
  });

  it('D73, D63: without the right to read stock nothing is there and nothing is asked', async () => {
    const { server } = await renderStocked('1', 'Milk', { permissions: ['MASTERDATA_READ', 'JOURNAL_READ'] });
    expect(screen.queryByRole('region', { name: 'Key figures' })).toBeNull();
    expect(server.requestsTo('GET', figuresPath(1))).toEqual([]);
  });

  it('D73: they follow a booking made on the page, and the form keeps its input', async () => {
    const { user } = await open(1, 'Milk');
    await user.type(text('Description'), '!');
    await user.click(screen.getByRole('tab', { name: /^Stock/ }));
    await user.click(await onPage(() => screen.queryByRole('button', { name: 'Consume' })));
    const dialog = await openedDialog('Consume');
    await user.type(await within(dialog).findByRole('textbox', { name: 'Amount' }), '100');
    await user.click(within(dialog).getByRole('button', { name: 'Consume' }));
    await confirmation('Milk');
    await user.click(screen.getByRole('tab', { name: 'Master data' }));
    await pageBecomes(() => expect(figures())
      .toMatchObject({ Stock: expect.stringContaining('1,400 ml'), Consumption: '400 ml' }));
    expect(text('Description')).toHaveValue('Whole milk!');
  });

  it('D73: they are read again when the stock changes while they are shown, whoever changed it', async () => {
    const { server, booking } = await open(1, 'Milk');
    useUp(booking, 102);
    expect(figures().Stock).toContain('1,500 ml');
    stockChanged();
    await pageBecomes(() => expect(figures().Stock).toContain('1,000 ml'));
    expect(server.requestsTo('GET', figuresPath(1))).toHaveLength(2);
  });

  it('D73: a failure takes nothing else from the page and can be tried again', async () => {
    let isDown = true;
    const { user } = await renderStocked('1', 'Milk', { arrange: (_state, server) => {
      const answer = server.handlerFor('GET', figuresPath(1));
      server.on('GET', figuresPath(1), (request) => (isDown ? problem(503, 'INTERNAL_ERROR') : answer(request)));
    } });
    await onPage(() => screen.queryByText('The key figures could not be loaded.'));
    expect(text('Name')).toHaveValue('Milk');
    expect(text('Name')).toBeEnabled();
    isDown = false;
    await user.click(within(region()).getByRole('button', { name: 'Try again' }));
    await pageBecomes(() => expect(figures().Consumption).toBe('300 ml'));
    expect(region()).toContainElement(document.activeElement as HTMLElement);
  });

  it('W04.2: German', async () => {
    await open(2, 'Flour', { german: true });
    expect(figures()).toMatchObject({ Bestand: '1.500 g | davon 1.250 g ohne Zustand | davon 250 g cooked',
      'Letzter Einkauf': 'noch nie eingekauft' });
  });
});
