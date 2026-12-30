import { fireEvent, screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { stockChanged } from '@/shared/booking';
import { flushViewSaves } from '@/shared/list/viewMemory';
import { settle } from '@/test/app';
import { appeared, onPage, pageBecomes, pageHas } from '@/test/events';
import { jsonResponse, type FakeServer } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import {
  answerDeletion, chooseAction, holdAnswers, openMenu, plain, replace, rowsOf, sent, type User,
} from '@/test/pageActions';
import { problem } from '@/test/masterData/masterDataServer';
import { reportRejectionsToWindow } from '@/test/rejections';
import { installPricesServer, type StoredPrice } from '@/test/products/pricesServer';
import {
  button, choice, expectFocusOnPage, optionsOf, READER, renderProduct, type ProductPageOptions,
} from '@/test/products/productPages';
import { PRODUCTS_PATH, type ProductsState } from '@/test/products/productsServer';

const TODAY = '2026-07-15';
const FLOUR_BARCODE = '4000000000020';
const PACKAGE_OF_BARCODE = `${FLOUR_BARCODE} (1,000 g)`;
/** An option by its text as read. */
const optionOf = (field: HTMLElement, name: string) => within(field).getByRole<HTMLOptionElement>('option', {
  name: (text) => plain(text) === name });
const PATH = `${PRODUCTS_PATH}/2/prices`;
const GRAM = 1;
const KILOGRAM = 2;
const PACKAGE = 4;
const ALDI = 1;
const REWE = 2;

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'] });
  vi.setSystemTime(new Date(`${TODAY}T10:00:00Z`));
});
afterEach(() => vi.useRealTimers());

const price = (id: number, date: string, packPrice: number, stockAmount: number, extra: Partial<StoredPrice> = {}): StoredPrice =>
  ({ id, version: 0, productId: 2, date, packPrice, packAmount: stockAmount, packUnitId: GRAM, stockAmount, unitId: GRAM,
    source: 'MANUAL', discounted: false, excluded: false, ...extra });

/** Per kilogram: 1.00, 1.20 (offer), 1.50 and 0.90 within the year, before it 4.00, excluded. */
const flourPrices = (): StoredPrice[] => [
  price(101, '2026-01-10', 0.5, 500, { storeId: ALDI }),
  price(102, '2026-03-10', 1.2, 1000, { storeId: REWE, discounted: true, note: 'Large bag' }),
  price(103, '2026-05-10', 0.75, 500, { storeId: ALDI }),
  price(104, '2026-06-10', 0.9, 1000, { source: 'PURCHASE' }),
  price(105, '2025-03-01', 4, 1000, { storeId: ALDI, excluded: true }),
];

interface Options extends ProductPageOptions {
  prices?: StoredPrice[];
  period?: string;
}

/** Flour with a purchase unit and a barcode of a package of 1,000 g. */
function flourInPackages({ products, barcodes, locations }: ProductsState): void {
  products[1]!.purchaseUnitId = PACKAGE;
  barcodes.push({ id: 13, version: 0, productId: 2, barcode: FLOUR_BARCODE, amount: 1000, unitId: GRAM },
    { id: 14, version: 0, productId: 2, barcode: 'NO-CONTENT' });
  locations.units.conversions.push({ id: 25, version: 0, scope: 'BARCODE', barcodeId: 13, fromUnitId: PACKAGE, factor: 1000,
    toUnitId: GRAM });
}

async function open(options: Options = {}, id = 2, name = 'Flour') {
  const prices = options.prices ?? flourPrices();
  const app = await renderProduct(id, name, { ...options, arrange: (state, server, lookup) => {
    flourInPackages(state);
    installPricesServer(server, state, prices, { today: TODAY });
    if (options.period !== undefined) {
      server.settings.push({ key: 'shopping.priceHistoryPeriod', type: 'ENUM', secret: false, stored: true, changeable: false,
        value: options.period });
    }
    options.arrange?.(state, server, lookup);
  } });
  await app.router.push(`/products/${id}?tab=prices`);
  await appeared('.price-history, .product-prices');
  await settle();
  return { ...app, prices };
}

/** The scrolling region of the table; the page has no other table here. */
const table = () => screen.getByRole('table');
const region = () => table().parentElement as HTMLElement;
const rows = () => rowsOf(table()).map((cells) => cells.join(' | '));
const shown = (count: number) => pageHas(() => (document.querySelectorAll('.price-history tbody tr').length === count
  && screen.queryByRole('table') !== null ? true : undefined));
const figures = () => Object.fromEntries([...document.querySelectorAll('.price-figures__figure')].map((figure) =>
  [figure.querySelector('dt')?.textContent, plain(figure.querySelector('dd')?.textContent)]));
const figureIs = (name: string, value: string) => pageBecomes(() => expect(figures()[name]).toBe(value));
const axis = () => [...document.querySelectorAll('.ui-time-chart__label')].map((label) => plain(label.textContent));
/** The prices are read in the stock unit first; these are too small to compare, so kilogram takes its place. */
const IN_KILOGRAM = { unit: String(KILOGRAM) };
async function pointAt(marker: Element | null | undefined): Promise<string> {
  const [x, y] = (/translate\((\S+) (\S+)\)/.exec(marker?.getAttribute('transform') ?? '') ?? []).slice(1).map(Number);
  await fireEvent(chart(), new MouseEvent('pointermove', { clientX: x!, clientY: y! }));
  return plain(document.querySelector('.ui-time-chart__tooltip')?.textContent);
}
const showColumns = (server: FakeServer, ...keys: string[]) => server.views.set('products.prices', { version: 1,
  content: { columns: Object.fromEntries(keys.map((key) => [key, true])) } });
const markers = (kind = '') => document.querySelectorAll(`.ui-time-chart__point${kind === '' ? '' : `--${kind}`}`).length;
const chart = () => screen.getByRole('img');
const legend = () => within(screen.getByRole('list', { name: 'Legend' })).getAllByRole('listitem')
  .map((item) => plain(item.textContent));
const queries = (server: FakeServer, path = PATH) => server.requestsTo('GET', path)
  .map(({ url }) => Object.fromEntries(new URL(url).searchParams));
const lastQuery = (server: FakeServer) => queries(server).at(-1);
const perKilogram = (user: User) => user.selectOptions(choice('Prices per'), 'Kilogram');
const ENTRY_103 = '05/10/2026, ALDI, €0.75';
const ENTRY_104 = '06/10/2026, Without store, €0.90';

async function dialogOf(name: string) {
  const element = await onPage(() => screen.queryByRole('dialog', { name }));
  const inside = within(element);
  const select = (label: string) => inside.getByRole('combobox', { name: label });
  await pageBecomes(() => {
    expect(within(select('Unit')).getAllByRole('option').length).toBeGreaterThan(3);
    expect(within(select('Store')).getAllByRole('option').length).toBeGreaterThan(2);
    expect(within(select('Barcode')).getAllByRole('option').length).toBeGreaterThan(2);
  });
  return { element, inside, select, field: (label: string) => inside.getByRole('textbox', { name: label }),
    date: inside.getByLabelText('Date'), save: inside.getByRole('button', { name: 'Save' }) };
}
async function openNew(user: User) {
  await user.click(button('Record price'));
  return dialogOf('Record price of “Flour”');
}
async function openEntry(user: User, entry: string) {
  await chooseAction(user, region(), entry, 'Correct');
  return dialogOf('Correct price of “Flour”');
}

describe('the price history of a product (W04.9, FM-PR)', () => {
  it('W04.9, FM-PR-6: chart, key figures and table show one answer for the last year, the latest price first', async () => {
    const { server } = await open();
    await shown(4);
    expect(queries(server)).toEqual([{ from: '2025-07-15' }, { from: '2025-07-15', ...IN_KILOGRAM }]);
    await figureIs('Last price', '€0.90');
    expect(figures()).toEqual({ 'Last price': '€0.90', 'Lowest price': '€0.90', 'Highest price': '€1.50',
      'Mean price': '€1.15', 'Change in the period': '-€0.10 (-10%)', 'Prices that count': '4 of 4' });
    await shown(4);
    expect(rows()[0]).toBe('06/10/2026 | Without store | 1,000 g | €0.90 | €0.90 | – | Purchase | No | No | –');
    expect(rows()[2]).toBe('03/10/2026 | REWE | 1,000 g | €1.20 | €1.20 | – | Entered by hand | Yes | No | Large bag');
    expect(rows()[1]).toContain('500 g | €0.75 | €1.50');
    expect(screen.getByRole('columnheader', { name: /Price per Kilogram/ })).toBeInTheDocument();
    expect(markers()).toBe(4);
  });

  it('W04.9, Q-UX: the chart is one picture that names the table as its text; its lines are told apart without colour',
    async () => {
      await open();
      await shown(4);
      expect(chart()).toHaveAccessibleName('Price history of “Flour” per Kilogram');
      expect(chart()).toHaveAccessibleDescription('The table below contains the same prices as text.');
      expect(legend()).toEqual(['ALDI', 'REWE', 'Without store', 'Ring around the marker: special offer']);
      const lines = [...document.querySelectorAll('.ui-time-chart__line')];
      expect(new Set(lines.map((line) => line.getAttribute('stroke-dasharray'))).size).toBe(3);
      expect((lines[0]?.parentElement as HTMLElement).style.getPropertyValue('--ui-chart-color')).toBe('#00529B');
      expect(markers('marked')).toBe(1);
      expect(document.querySelectorAll('tbody .ui-chart-marker')).toHaveLength(4);
      expect(chart().querySelectorAll('[tabindex], button, a')).toHaveLength(0);
    });

  it('W04.9: pointing at a price says what it is', async () => {
    const { user } = await open();
    await perKilogram(user);
    await figureIs('Last price', '€0.90');
    expect(await pointAt(document.querySelector('.ui-time-chart__point--marked')))
      .toBe('€1.20 per Kilogram03/10/2026REWE€1.20 for 1,000 gSpecial offer');
    const [, may] = document.querySelectorAll('.ui-time-chart__point'); // of ALDI: half a kilogram
    expect(await pointAt(may)).toBe('€1.50 per Kilogram05/10/2026ALDI€0.75 for 500 g');
  });

  it('W04.9, FM-PR-6: the period is the one of the setting; everything, half a year and own days are asked for', async () => {
    const { server, user } = await open({ period: 'SIX_MONTHS' });
    await shown(3);
    expect(queries(server)).toEqual([{ from: '2026-01-15' }, { from: '2026-01-15', ...IN_KILOGRAM }]);
    expect(screen.getByRole('radio', { name: '6 months' })).toBeChecked();
    await user.click(screen.getByRole('radio', { name: 'Everything' }));
    await shown(5);
    expect(lastQuery(server)).toEqual({ from: '1900-01-01', ...IN_KILOGRAM });
    expect(screen.getByRole('radio', { name: 'Everything' })).toHaveFocus();
    await user.click(screen.getByRole('radio', { name: '1 year' }));
    await shown(4);
    await user.click(screen.getByRole('radio', { name: 'From … to' }));
    expect(screen.getByLabelText('First day')).toHaveValue('2025-07-15');
    expect(screen.getByLabelText('Last day')).toHaveValue(TODAY);
    await fireEvent.update(screen.getByLabelText('First day'), '2026-03-01');
    await fireEvent.update(screen.getByLabelText('Last day'), '2026-05-31');
    await shown(2);
    expect(lastQuery(server)).toEqual({ from: '2026-03-01', to: '2026-05-31', ...IN_KILOGRAM });
  });

  it('W04.9, Q-UX-1: the period is chosen with the arrow keys', async () => {
    const { user } = await open();
    await shown(4);
    screen.getByRole('radio', { name: '1 year' }).focus();
    await user.keyboard('{ArrowRight}');
    await shown(5);
    expect(screen.getByRole('radio', { name: 'Everything' })).toHaveFocus();
  });

  it.each([
    ['reversed', 'Last day', '2025-01-01', 'The last day must not be before the first one.'],
    ['before 1900', 'First day', '1899-12-31', /1900/],
  ])('W04.9: a period %s is said at its field and not sent, and nothing of other days stays beside it',
    async (_name, label, day, message) => {
    const { server, user } = await open();
    await shown(4);
    await user.click(screen.getByRole('radio', { name: 'From … to' }));
    await settle();
    const before = queries(server).length;
    const valid = screen.getByLabelText<HTMLInputElement>(label).value;
    await fireEvent.update(screen.getByLabelText(label), day);
    await settle();
    expect(screen.getByLabelText(label)).toHaveAccessibleDescription(message);
    expect(queries(server)).toHaveLength(before);
    expect(screen.queryByRole('img')).not.toBeInTheDocument();
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
    expect(figures()).toEqual({});
    expect(screen.queryByText('Loading the prices')).not.toBeInTheDocument();
    await fireEvent.update(screen.getByLabelText(label), valid);
    await shown(4);
    expect(markers()).toBe(4);
  });

  it('W04.9: a period that becomes invalid while prices are read waits for nothing', async () => {
    const held = holdAnswers('GET', PATH, ({ url }) => url.includes('to='));
    const { user } = await open({ arrange: (_state, server) => held.before(server) });
    await shown(4);
    await user.click(screen.getByRole('radio', { name: 'From … to' }));
    await fireEvent.update(screen.getByLabelText('Last day'), '2025-01-01');
    await settle();
    expect(screen.queryByText('Loading the prices')).not.toBeInTheDocument();
    held.open();
    await settle();
    expect(screen.queryByRole('img')).not.toBeInTheDocument();
  });

  it('W04.9: while another unit is read, chart and figures are marked as busy, like the table', async () => {
    const held = holdAnswers('GET', PATH, ({ url }) => !url.includes('unit=') && isHeld);
    let isHeld = false;
    const { user } = await open({ arrange: (_state, server) => held.before(server) });
    await figureIs('Last price', '€0.90');
    const overview = () => document.querySelector('.price-history__overview');
    expect(overview()).toHaveAttribute('aria-busy', 'false');
    isHeld = true;
    await user.selectOptions(choice('Prices per'), 'Gram (stock unit)');
    expect(overview()).toHaveAttribute('aria-busy', 'true');
    expect(overview()).toContainElement(chart());
    expect(overview()).toContainElement(document.querySelector<HTMLElement>('.price-figures'));
    expect(table()).toHaveAttribute('aria-busy', 'true');
    held.open();
    await figureIs('Last price', '€0.0009');
    expect(overview()).toHaveAttribute('aria-busy', 'false');
  });

  it.each([
    ['already the next day', '2026-07-14T21:00:00Z', 'Asia/Tokyo', '2025-07-15'],
    ['still the day before', '2026-07-15T00:30:00Z', 'America/New_York', '2025-07-14'],
  ])('Q-NF-5: the period ends today in the installation, where it is %s', async (_name, now, timeZone, from) => {
    vi.setSystemTime(new Date(now));
    const { server } = await open({ arrange: (_state, fake) => {
      const setting = fake.settings.find(({ key }) => key === 'general.timeZone');
      Object.assign(setting!, { value: timeZone });
    } });
    await vi.waitFor(() => expect(queries(server)[0]).toEqual({ from }));
  });

  it('W04.9: one store alone has figures of its own, and its line looks as before', async () => {
    const { server, user } = await open();
    await perKilogram(user);
    await figureIs('Last price', '€0.90');
    const dashes = () => [...document.querySelectorAll('.ui-time-chart__line')].map((line) => line.getAttribute('stroke-dasharray'));
    const [, rewe] = dashes();
    expect(optionsOf('Store')).toEqual(['All stores', 'ALDI', 'REWE']);
    await user.selectOptions(choice('Store'), 'REWE');
    await figureIs('Last price', '€1.20');
    expect(lastQuery(server)).toMatchObject({ storeId: String(REWE) });
    expect(dashes()).toEqual([rewe]);
    expect(optionsOf('Store')).toEqual(['All stores', 'ALDI', 'REWE']);
    await shown(1);
    expect(screen.getByText(/Only one price counts here/)).toBeInTheDocument();
  });

  it('W04.9, FM-PR-1: the units are the stock unit, the purchase unit and the measures', async () => {
    await open();
    await vi.waitFor(() => expect(optionsOf('Prices per')).toContain('Kilogram'));
    expect(optionsOf('Prices per').slice(0, 2)).toEqual(['Gram (stock unit)', 'Package (purchase unit)']);
    expect(optionsOf('Prices per').filter((name) => name?.startsWith('Gram'))).toHaveLength(1);
    expect(optionsOf('Prices per')).not.toContain('Piece');
  });

  it('CONVERSION_NOT_FOUND: a unit the product does not convert into is refused at its field, no old numbers stay', async () => {
    const { user } = await open();
    await shown(4);
    await user.selectOptions(choice('Prices per'), 'Package (purchase unit)');
    await vi.waitFor(() => expect(choice('Prices per')).toBeInvalid());
    expect(choice('Prices per')).toHaveAccessibleDescription(
      'The product has no conversion from “Gram” into this unit. Please choose another unit.');
    expect(screen.queryByRole('img')).not.toBeInTheDocument();
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
    expect(figures()).toEqual({});
    await expectFocusOnPage();
    await perKilogram(user);
    await shown(4);
    expect(choice('Prices per')).toBeValid();
  });

  it('D44 (d): per package says what is meant, and only then', async () => {
    const { user } = await open({ arrange: (state) => {
      state.locations.units.conversions.push({ id: 26, version: 0, scope: 'PRODUCT', productId: 2, fromUnitId: PACKAGE,
        factor: 500, toUnitId: GRAM });
    } });
    await shown(4);
    expect(screen.queryByText(/means the package of this product/)).not.toBeInTheDocument();
    await user.selectOptions(choice('Prices per'), 'Package (purchase unit)');
    expect(await screen.findByText(/“Package” means the package of this product/)).toBeInTheDocument();
    await figureIs('Last price', '€0.45');
  });

  it('FM-PR-6, D44: prices that do not convert stand apart: counted in a note, with their own unit in the table', async () => {
    const { user } = await open({ prices: [price(101, '2026-01-10', 0.5, 500),
      price(102, '2026-02-10', 1.99, 1, { unitId: 8, packUnitId: 8 })] });
    await perKilogram(user);
    expect(await screen.findByText(/Prices that cannot be shown per “Kilogram”: 1\./)).toBeInTheDocument();
    expect(markers()).toBe(1);
    expect(figures()['Prices that count']).toBe('1 of 2');
    await vi.waitFor(() => expect(rows()[0]).toContain('Apart: €1.99 per Piece'));
  });

  it('FM-PR-6: when none converts there is no chart, but the prices are there', async () => {
    await open({ prices: [price(102, '2026-02-10', 1.99, 1, { unitId: 8, packUnitId: 8 })] });
    await shown(1);
    expect(screen.queryByRole('img')).not.toBeInTheDocument();
    expect(screen.getByText('No price counts here.')).toBeInTheDocument();
  });

  it('FM-PR-4: excluded prices are crosses on no line, and count for no key figure', async () => {
    const { user } = await open({ period: 'ALL' });
    await perKilogram(user);
    await figureIs('Highest price', '€1.50');
    await shown(5);
    expect(figures()['Prices that count']).toBe('4 of 5');
    expect(markers('apart')).toBe(1);
    expect(legend().at(-1)).toMatch(/^Cross: excluded, does not count/);
    expect(rows().at(-1)).toMatch(/^03\/01\/2025 \| ALDI .* \| Yes \| –$/);
  });

  it('D44 (c): a change of 0.00 stands beside the percentage the server gives; from 0 there is none', async () => {
    const change = (statistics: object) => ({ arrange: (_state: ProductsState, server: FakeServer) => {
      const answer = server.handlerFor('GET', PATH);
      server.on('GET', PATH, async (request) => {
        const body = await (await answer(request)).json() as { statistics: object };
        return jsonResponse({ ...body, statistics: { ...body.statistics, ...statistics } });
      });
    } });
    const { view } = await open(change({ change: 0, changePercent: 0.39 }));
    await figureIs('Change in the period', '€0.00 (+0.39%)');
    view.unmount();
    await open({ prices: [price(1, '2026-02-01', 0, 500), price(2, '2026-03-01', 500, 500)] });
    await figureIs('Change in the period', '+€1.00');
  });

  it('W04.9: without prices the page says so, to a writer also how to add one', async () => {
    const { view } = await open({ prices: [], period: 'ALL' });
    expect(await screen.findByText(/No price has been recorded yet\./)).toHaveTextContent('“Record price” adds one.');
    view.unmount();
    await open({ prices: [], period: 'ALL', permissions: READER });
    expect(await screen.findByText(/No price has been recorded yet\./)).not.toHaveTextContent('Record price');
  });

  it('W04.9: when only the period has no prices the page says so and leads to the older ones', async () => {
    const { server, user } = await open({ prices: [price(105, '2024-03-01', 4, 1000, { storeId: ALDI })] });
    expect(await screen.findByText(/There are no prices in this period\./)).toBeInTheDocument();
    await user.click(button('Show prices of all periods'));
    await figureIs('Last price', '€4.00');
    expect(screen.getByRole('radio', { name: 'Everything' })).toBeChecked();
    expect(lastQuery(server)).toEqual({ from: '1900-01-01', ...IN_KILOGRAM });
    await expectFocusOnPage();
    await user.click(screen.getByRole('radio', { name: '1 year' }));
    await user.selectOptions(choice('Store'), 'ALDI');
    expect(await screen.findByText(/The chosen store has no prices in this period\./)).toBeInTheDocument();
  });

  it('W04.9, FM-PR-6: the chart follows the unit: its axis has the prices of that unit', async () => {
    const { user } = await open();
    await figureIs('Last price', '€0.90');
    expect(axis()).toEqual(expect.arrayContaining(['€0.80', '€1.00', '€1.60']));
    await user.selectOptions(choice('Prices per'), 'Gram (stock unit)');
    await figureIs('Last price', '€0.0009');
    expect(axis()).toEqual(expect.arrayContaining(['€0.0008', '€0.001', '€0.0016']));
    expect(axis()).not.toContain('€1.00');
  });

  it('FM-PR-4: an excluded special offer is a cross on no line, as every excluded price', async () => {
    await open({ prices: [price(101, '2026-01-10', 1, 1000), price(102, '2026-02-10', 1, 1000, { discounted: true, excluded: true })] });
    await shown(2);
    expect([markers('apart'), markers('marked')]).toEqual([1, 0]);
    expect(legend()).toHaveLength(2);
    expect(document.querySelectorAll('tbody .ui-chart-marker__mark')).toHaveLength(0);
  });

  it('D44 (j): the content of a package is shown in the stock unit, not in that of the package', async () => {
    await open({ prices: [price(101, '2026-01-10', 2, 1500, { packAmount: 1.5, packUnitId: KILOGRAM })],
      arrange: (_state, server) => showColumns(server, 'content', 'recorded') });
    await shown(1);
    expect(rows()[0]).toContain('1.5 kg | €2.00 | €1.3333 | €0.0013 per Gram | 1,500 g');
  });

  it('W04.9: readers see everything and are offered no change', async () => {
    await open({ permissions: READER });
    await shown(4);
    expect(chart()).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Record price' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^Actions for/ })).not.toBeInTheDocument();
  });

  it('FM-PR-8: a dish has no prices, and its tab says so without asking for any', async () => {
    const { server } = await open({ arrange: ({ products }) => {
      products[1]!.kind = 'DISH';
    } });
    expect(screen.getByText(/A cooked dish has no prices/)).toBeInTheDocument();
    expect(queries(server)).toHaveLength(0);
    expect(screen.queryByRole('button', { name: 'Record price' })).not.toBeInTheDocument();
  });

  it('Q-I18N-3: German numbers, dates and labels, after a switch without another choice', async () => {
    const { server, user } = await open();
    await perKilogram(user);
    await figureIs('Last price', '€0.90');
    await switchLanguage(server, user, 'Deutsch');
    await vi.waitFor(() => expect(figures()).toMatchObject({ 'Letzter Preis': '0,90 €', 'Veränderung im Zeitraum': '-0,10 € (-10 %)' }));
    await vi.waitFor(() => expect(rows()[0]).toBe(
      '10.06.2026 | Ohne Einkaufsstätte | 1.000 g | 0,90 € | 0,90 € | – | Einkauf | Nein | Nein | –'));
    expect(chart()).toHaveAccessibleName('Preisverlauf von „Flour“ je Kilogram');
  });

  it('W00.6: the table is searched and filtered; chart and figures keep to the choices above', async () => {
    const { user, server } = await open();
    await shown(4);
    const before = queries(server).length;
    await user.type(screen.getByRole('searchbox'), 'large');
    await shown(1);
    expect(rows()[0]).toContain('Large bag');
    await user.clear(screen.getByRole('searchbox'));
    await shown(4);
    await user.selectOptions(choice('Source'), 'Purchase');
    await shown(1);
    await user.selectOptions(choice('Source'), 'All');
    await user.selectOptions(choice('Special offer'), 'Yes');
    await shown(1);
    await user.selectOptions(choice('Special offer'), 'All');
    await user.selectOptions(choice('Excluded'), 'No');
    await shown(4);
    expect(markers()).toBe(4);
    expect(queries(server)).toHaveLength(before);
  });

  it('W04.9: a filtered table is no longer the text of the chart: the page says so and offers the whole one', async () => {
    const { user } = await open();
    await shown(4);
    expect(screen.queryByRole('button', { name: 'Show all prices in the table' })).not.toBeInTheDocument();
    await user.selectOptions(choice('Special offer'), 'Yes');
    await shown(1);
    expect(chart()).toHaveAccessibleDescription('The table below is filtered and contains only a part of these prices as text.');
    await user.click(button('Show all prices in the table'));
    await shown(4);
    expect(chart()).toHaveAccessibleDescription('The table below contains the same prices as text.');
    await expectFocusOnPage();
    await user.type(screen.getByRole('searchbox'), 'large');
    expect(button('Show all prices in the table')).toBeInTheDocument();
  });

  it('W04.9, Q-UX-2: the next product opens with all its prices: columns and order are remembered, filters are not', async () => {
    const { user, server } = await open({ arrange: (_state, fake) => fake.views.set('products.prices', { version: 1,
      content: { sort: 'date,asc', filters: { discounted: true } } }) });
    await shown(4);
    expect(rows()[0]).toContain('01/10/2026');
    expect(choice('Special offer')).toHaveDisplayValue('All');
    await user.selectOptions(choice('Special offer'), 'Yes');
    await shown(1);
    await flushViewSaves();
    expect(server.views.get('products.prices')?.content).toEqual({ sort: 'date,asc' });
  });

  it('FM-PR-8, W04.9: a product changed by someone else is read again: a purchase unit it lost is no longer chosen', async () => {
    const { user, server, state } = await open({ arrange: ({ locations }) => {
      locations.units.conversions.push({ id: 26, version: 0, scope: 'PRODUCT', productId: 2, fromUnitId: PACKAGE,
        factor: 500, toUnitId: GRAM });
    } });
    await user.selectOptions(choice('Prices per'), 'Package (purchase unit)');
    await figureIs('Last price', '€0.45');
    Object.assign(state.products[1]!, { version: 1, purchaseUnitId: undefined });
    await user.click(button('Delete'));
    await answerDeletion(user, 'Flour');
    await vi.waitFor(() => expect(choice('Prices per')).toHaveDisplayValue('Gram (stock unit)'));
    await figureIs('Last price', '€0.0009');
    expect(lastQuery(server)).toEqual({ from: '2025-07-15' });
  });

  it('FM-PR-8: a stock unit changed by someone else is followed by chart, figures and table', async () => {
    const { user, state } = await open();
    await shown(4);
    Object.assign(state.products[1]!, { version: 1, stockUnitId: KILOGRAM });
    await user.click(button('Delete'));
    await answerDeletion(user, 'Flour');
    await figureIs('Last price', '€0.90');
    expect(chart()).toHaveAccessibleName('Price history of “Flour” per Kilogram');
    await vi.waitFor(() => expect(rows()[0]).toContain('€0.90 | €0.90'));
  });

  it('W04.9: of the prices of one day the one recorded last comes first', async () => {
    await open({ prices: [price(101, '2026-06-01', 1, 500), price(102, '2026-06-01', 2, 500)] });
    await shown(2);
    expect(rows().map((row) => row.split(' | ')[3])).toEqual(['€2.00', '€1.00']);
  });

  it('W00.6: another choice above starts the table at its first page', async () => {
    const { user } = await open({ prices: Array.from({ length: 60 }, (_, index) => price(200 + index, '2026-07-01', index + 1, 500)) });
    await shown(25);
    await user.click(button('Next page'));
    await screen.findByText('Page 2 of 3');
    await user.click(screen.getByRole('radio', { name: '6 months' }));
    expect(await screen.findByText('Page 1 of 3')).toBeInTheDocument();
  });

  it('W04.9: a failure to load is said with a way to try again; the choices stay', async () => {
    let isDown = true;
    const { user } = await open({ arrange: (_state, server) => {
      const answer = server.handlerFor('GET', PATH);
      server.on('GET', PATH, (request) => (isDown ? new Response(null, { status: 503 }) : answer(request)));
    } });
    expect(await screen.findByText('The prices could not be loaded.')).toBeInTheDocument();
    isDown = false;
    await user.click(button('Try again'));
    await shown(4);
    expect(screen.queryByText('The prices could not be loaded.')).not.toBeInTheDocument();
    await expectFocusOnPage();
  });

  it('W04.9: only the answer to the latest choice is shown', async () => {
    const held = holdAnswers('GET', PATH, ({ url }) => url.includes('from=1900'));
    const { user } = await open({ arrange: (_state, server) => held.before(server) });
    await shown(4);
    await user.click(screen.getByRole('radio', { name: 'Everything' }));
    await user.click(screen.getByRole('radio', { name: '6 months' }));
    await shown(3);
    held.open();
    await settle();
    expect(rows()).toHaveLength(3);
    expect(markers()).toBe(3);
  });

  it('W04.9: the default period stands in when the settings cannot be read', async () => {
    const { server } = await open({ arrange: (_state, fake) => {
      fake.on('GET', '/api/v1/settings', () => new Response(null, { status: 503 }));
    } });
    await shown(4);
    expect(lastQuery(server)).toEqual({ from: '2025-07-15', ...IN_KILOGRAM });
  });
});

describe('the unit prices are shown in when the page opens (W04.9, FM-PR-6)', () => {
  const LITRE = 60;
  const TONNE = 61;
  const MILLILITRE = 3;
  const unit = (id: number, name: string, kind: 'WEIGHT' | 'VOLUME', active = true) => ({ id, version: 0, name, namePlural: name,
    abbreviation: name.slice(0, 2).toLowerCase(), kind, decimals: 3, active });
  const per1000 = (id: number, fromUnitId: number, toUnitId: number) => ({ id, version: 0, scope: 'GLOBAL' as const, fromUnitId,
    factor: 1000, toUnitId });
  const inMillilitres = (extra: (state: ProductsState) => void = () => undefined) => ({
    prices: [price(101, '2026-01-10', 0.89, 1000, { unitId: MILLILITRE, packUnitId: MILLILITRE })],
    arrange: (state: ProductsState) => {
      state.products[1]!.stockUnitId = MILLILITRE;
      state.locations.units.units.push(unit(LITRE, 'Litre', 'VOLUME'));
      extra(state);
    } });
  const hint = () => onPage(() => screen.queryByText(/Prices this small are rounded/));

  it('g becomes kg: before anything is drawn, and the field names it', async () => {
    const held = holdAnswers('GET', PATH, ({ url }) => url.includes('unit='));
    const { server } = await open({ arrange: (_state, fake) => held.before(fake) });
    await vi.waitFor(() => expect(queries(server)).toHaveLength(2));
    await settle();
    expect(screen.queryByRole('img')).not.toBeInTheDocument();
    expect(screen.getByText('Loading the prices')).toBeInTheDocument();
    held.open();
    await figureIs('Last price', '€0.90');
    expect(choice('Prices per')).toHaveDisplayValue('Kilogram');
    expect(Object.fromEntries(new URL(server.requestsTo('GET', '/api/v1/unit-conversions')
      .find(({ url }) => url.includes('unitId='))!.url).searchParams)).toMatchObject({ scope: 'GLOBAL', unitId: String(GRAM) });
  });

  it.each([
    ['1 l = 1000 ml', per1000(70, LITRE, MILLILITRE)],
    ['1 ml = 0.001 l', { ...per1000(70, MILLILITRE, LITRE), factor: 0.001 }],
  ])('ml becomes l by %s', async (_name, conversion) => {
    await open(inMillilitres(({ locations }) => locations.units.conversions.push(conversion)));
    await figureIs('Last price', '€0.89');
    expect(choice('Prices per')).toHaveDisplayValue('Litre');
    expect(screen.queryByText(/Prices this small are rounded/)).not.toBeInTheDocument();
  });

  it.each([
    ['no conversion', () => undefined],
    ['another factor', ({ locations }: ProductsState) => locations.units.conversions.push({ ...per1000(70, LITRE, MILLILITRE), factor: 100 })],
    ['a conversion of a product only', ({ locations }: ProductsState) => locations.units.conversions.push(
      { ...per1000(70, LITRE, MILLILITRE), scope: 'PRODUCT', productId: 2 })],
    ['an inactive unit', ({ locations }: ProductsState) => {
      locations.units.conversions.push(per1000(70, LITRE, MILLILITRE));
      locations.units.units.at(-1)!.active = false;
    }],
    ['a unit of another kind', ({ locations }: ProductsState) => locations.units.conversions.push(per1000(70, KILOGRAM, MILLILITRE))],
  ])('with %s ml stays, and the page says how to compare', async (_name, extra) => {
    await open(inMillilitres((state) => void extra(state)));
    await figureIs('Last price', '€0.0009');
    expect(choice('Prices per')).toHaveDisplayValue('Millilitre (stock unit)');
    expect(await hint()).toHaveTextContent('per “Package”');
  });

  it('kg stays kg, also when there is a tonne; prices from 0.10 tell enough', async () => {
    const { server } = await open({ prices: [price(101, '2026-01-10', 0.1, 1, { unitId: KILOGRAM, packUnitId: KILOGRAM })],
      arrange: ({ products, locations }) => {
        products[1]!.stockUnitId = KILOGRAM;
        locations.units.units.push(unit(TONNE, 'Tonne', 'WEIGHT'));
        locations.units.conversions.push(per1000(70, TONNE, KILOGRAM));
      } });
    await figureIs('Last price', '€0.10');
    expect(choice('Prices per')).toHaveDisplayValue('Kilogram (stock unit)');
    expect(queries(server)).toEqual([{ from: '2025-07-15' }]);
    expect(screen.queryByText(/Prices this small are rounded/)).not.toBeInTheDocument();
  });

  it('a product in pieces stays in pieces', async () => {
    const PIECE = 8;
    await open({ prices: [price(101, '2026-01-10', 0.05, 1, { unitId: PIECE, packUnitId: PIECE })],
      arrange: ({ products, locations }) => {
        products[1]!.stockUnitId = PIECE;
        locations.units.units.push({ ...unit(LITRE, 'Thousand', 'WEIGHT'), kind: 'COUNT' });
        locations.units.conversions.push(per1000(70, LITRE, PIECE));
      } });
    await figureIs('Last price', '€0.05');
    expect(choice('Prices per')).toHaveDisplayValue('Piece (stock unit)');
    expect(await hint()).toBeInTheDocument();
  });

  it('the choice of the user wins, also for the next period', async () => {
    const { user, server } = await open();
    await figureIs('Last price', '€0.90');
    await user.selectOptions(choice('Prices per'), 'Gram (stock unit)');
    await figureIs('Last price', '€0.0009');
    await user.click(screen.getByRole('radio', { name: 'Everything' }));
    await shown(5);
    expect(lastQuery(server)).toEqual({ from: '1900-01-01' });
    expect(choice('Prices per')).toHaveDisplayValue('Gram (stock unit)');
  });

  it('a unit chosen while there was no price yet stays when small ones come', async () => {
    const { user } = await open({ prices: [price(105, '2024-03-01', 4, 1000)] });
    await screen.findByText(/There are no prices in this period/);
    await user.selectOptions(choice('Prices per'), 'Kilogram');
    await user.selectOptions(choice('Prices per'), 'Gram (stock unit)');
    await user.click(screen.getByRole('radio', { name: 'Everything' }));
    await figureIs('Last price', '€0.004');
    expect(choice('Prices per')).toHaveDisplayValue('Gram (stock unit)');
  });

  it('it is decided once: small prices that come later change no unit', async () => {
    const { user, server } = await open({ prices: [price(101, '2026-01-10', 200, 1000), price(102, '2024-02-10', 1, 1000)] });
    await figureIs('Lowest price', '€0.20');
    await user.click(screen.getByRole('radio', { name: 'Everything' }));
    await figureIs('Lowest price', '€0.001');
    expect(lastQuery(server)).toEqual({ from: '1900-01-01' });
    expect(await hint()).toBeInTheDocument();
    expect(choice('Prices per')).toHaveDisplayValue('Gram (stock unit)');
  });

  it.each([
    ['refused', () => problem(422, 'CONVERSION_NOT_FOUND')],
    ['lost', () => new Response(null, { status: 503 })],
  ])('when the second reading is %s, the stock unit stays without a message', async (_name, answer) => {
    await open({ arrange: (_state, server) => {
      const own = server.handlerFor('GET', PATH);
      server.on('GET', PATH, (request) => (request.url.includes('unit=') ? answer() : own(request)));
    } });
    await figureIs('Last price', '€0.0009');
    expect(choice('Prices per')).toHaveDisplayValue('Gram (stock unit)');
    expect(choice('Prices per')).toBeValid();
    expect(await hint()).toBeInTheDocument();
  });

  it.each([
    ['three prices and a typing error', [1.05, 1.09, 1.14, 119], {}, '€119.00'],
    ['only excluded prices', [1.09, 1.14], { excluded: true }, undefined],
    ['a price of exactly 0.10 beside small ones', [1.09, 1.14, 100], {}, '€100.00'],
    ['a price of 0.0999', [99.9], {}, '€99.90'],
  ])('FM-PR-6, FM-PR-4: %s: one small price is enough, and kg is chosen', async (_name, values, extra, highest) => {
    await open({ prices: values.map((value, index) => price(101 + index, `2026-01-1${index}`, value, 1000, extra)) });
    await shown(values.length);
    expect(choice('Prices per')).toHaveDisplayValue('Kilogram');
    expect(figures()['Highest price']).toBe(highest);
    expect(screen.queryByText(/Prices this small are rounded/)).not.toBeInTheDocument();
  });

  it.each([['exactly 0.10', 100], ['0', 0]])('FM-PR-6: a price of %s alone changes no unit and needs no note', async (_name, value) => {
    const { server } = await open({ prices: [price(101, '2026-01-10', value, 1000)] });
    await shown(1);
    expect(choice('Prices per')).toHaveDisplayValue('Gram (stock unit)');
    expect(queries(server)).toEqual([{ from: '2025-07-15' }]);
    expect(screen.queryByText(/Prices this small are rounded/)).not.toBeInTheDocument();
  });

  it.each([
    ['fails', () => new Response(null, { status: 500 }), 'Kilogram'],
    ['is refused', () => problem(422, 'CONVERSION_NOT_FOUND'), 'Gram (stock unit)'],
  ])('when the second reading %s, the next answer finds the unit: %s', async (_name, answer, unitName) => {
    let isFirst = true;
    const { user } = await open({ arrange: (_state, server) => {
      const own = server.handlerFor('GET', PATH);
      server.on('GET', PATH, (request) => {
        if (request.url.includes('unit=') && isFirst) {
          isFirst = false;
          return answer();
        }
        return own(request);
      });
    } });
    await figureIs('Last price', '€0.0009');
    await user.click(screen.getByRole('radio', { name: 'Everything' }));
    await shown(5);
    expect(choice('Prices per')).toHaveDisplayValue(unitName);
  });

  it('after a failed second reading the choice of the user still ends the search for a unit', async () => {
    const { user, server } = await open({ arrange: (_state, fake) => {
      const own = fake.handlerFor('GET', PATH);
      let isFirst = true;
      fake.on('GET', PATH, (request) => {
        const isDown = isFirst && request.url.includes('unit=');
        isFirst &&= !isDown;
        return isDown ? new Response(null, { status: 500 }) : own(request);
      });
    } });
    await figureIs('Last price', '€0.0009');
    await user.selectOptions(choice('Prices per'), 'Kilogram');
    await figureIs('Last price', '€0.90');
    await user.selectOptions(choice('Prices per'), 'Gram (stock unit)');
    await figureIs('Last price', '€0.0009');
    await user.click(screen.getByRole('radio', { name: 'Everything' }));
    await shown(5);
    expect(lastQuery(server)).toEqual({ from: '1900-01-01' });
  });

  it('units that arrive after the prices are waited for', async () => {
    const held = holdAnswers('GET', '/api/v1/units');
    const { server } = await open({ arrange: (_state, fake) => held.before(fake) });
    await vi.waitFor(() => expect(queries(server)).toHaveLength(1));
    await settle();
    expect(screen.queryByRole('img')).not.toBeInTheDocument();
    held.open();
    await figureIs('Last price', '€0.90');
    expect(choice('Prices per')).toHaveDisplayValue('Kilogram');
  });

  it('units that could not be read settle nothing either: the next answer finds kg', async () => {
    let isDown = true;
    const { user } = await open({ arrange: (_state, server) => {
      const own = server.handlerFor('GET', '/api/v1/units');
      server.on('GET', '/api/v1/units', (request) => (isDown ? new Response(null, { status: 503 }) : own(request)));
    } });
    await figureIs('Last price', '€0.0009');
    isDown = false;
    await user.click(screen.getByRole('radio', { name: 'Everything' }));
    await figureIs('Last price', '€0.90');
    await vi.waitFor(() => expect(choice('Prices per')).toHaveDisplayValue('Kilogram'));
  });

  const ROUNDED = 'Prices this small are rounded to four decimal places, so that different ones can look the same.';
  it.each([
    ['nothing but the rounding', KILOGRAM, undefined, ROUNDED],
    ['the purchase unit', KILOGRAM, PACKAGE, `${ROUNDED} They compare better per “Package”: choose it at “Prices per”.`],
    ['a larger unit', GRAM, undefined, `${ROUNDED} They compare better per “Kilogram”: choose it at “Prices per”.`],
    ['a purchase unit that is the larger unit once', GRAM, KILOGRAM,
      `${ROUNDED} They compare better per “Kilogram”: choose it at “Prices per”.`],
    ['both', GRAM, PACKAGE, `${ROUNDED} They compare better per “Package” or per “Kilogram”: choose one at “Prices per”.`],
  ])('the note about small prices names %s', async (_name, stockUnitId, purchaseUnitId, expected) => {
    const { user } = await open({ prices: [price(101, '2026-01-10', 0.08, 1, { unitId: stockUnitId, packUnitId: stockUnitId })],
      arrange: ({ products }) => Object.assign(products[1]!, { stockUnitId, purchaseUnitId }) });
    await shown(1);
    const inStockUnit = [...choice('Prices per').querySelectorAll('option')][0]!;
    await user.selectOptions(choice('Prices per'), inStockUnit);
    await figureIs('Last price', '€0.08');
    expect((await hint()).textContent.trim()).toBe(expected);
  });

  it('Q-I18N-3: the note about small prices in German', async () => {
    const { user } = await open({ german: true });
    await user.selectOptions(await screen.findByRole('combobox', { name: 'Preise je' }), 'Gram (Bestandseinheit)');
    expect(await screen.findByText(/Je „Package“ oder je „Kilogram“ lassen sie sich besser vergleichen/)).toBeInTheDocument();
  });
});

describe('recording and changing prices (W04.9, FM-PR-3, FM-PR-4)', () => {
  it('W04.9, FM-PR-3: a barcode offers its package; what is sent, and chart, figures, table and focus afterwards', async () => {
    const { server, user } = await open();
    await perKilogram(user);
    await figureIs('Last price', '€0.90');
    const { select, field, date, inside, save } = await openNew(user);
    expect(date).toHaveValue(TODAY);
    expect(field('Amount in the package')).toHaveValue('1');
    expect(select('Unit')).toHaveDisplayValue('Package');
    await user.selectOptions(select('Barcode'), optionOf(select('Barcode'), PACKAGE_OF_BARCODE));
    expect(field('Amount in the package')).toHaveValue('1000');
    expect(select('Unit')).toHaveDisplayValue('Gram');
    await user.selectOptions(select('Barcode'), 'NO-CONTENT'); // says nothing: amount and unit stay
    expect(field('Amount in the package')).toHaveValue('1000');
    await user.selectOptions(select('Barcode'), optionOf(select('Barcode'), PACKAGE_OF_BARCODE));
    await user.selectOptions(select('Store'), 'REWE');
    await user.type(field('Package price'), '1.35');
    await user.click(inside.getByRole('checkbox', { name: 'Special offer' }));
    await user.type(field('Note'), ' Promotion ');
    await user.click(save);
    await shown(5);
    expect(await sent(server.requestsTo('POST', PATH).at(-1))).toEqual({ date: TODAY, storeId: REWE, productBarcodeId: 13,
      packPrice: 1.35, packAmount: 1000, packUnitId: GRAM, discounted: true, note: 'Promotion' });
    expect(rows()[0]).toBe(`07/15/2026 | REWE | 1,000 g | €1.35 | €1.35 | ${FLOUR_BARCODE} | Entered by hand | Yes | No | Promotion`);
    await figureIs('Last price', '€1.35');
    expect(markers()).toBe(5);
    await settle();
    expect(button('Record price')).toHaveFocus();
  });

  it('FM-PR-3: with the keyboard alone; Enter saves, prices are typed in the language of the page', async () => {
    const { server, user } = await open({ german: true });
    await shown(4);
    button('Preis erfassen').focus();
    await user.keyboard('{Enter}');
    const dialog = within(await screen.findByRole('dialog', { name: 'Preis von „Flour“ erfassen' }));
    await vi.waitFor(() => expect(dialog.getByRole('combobox', { name: 'Einheit' })).toHaveDisplayValue('Package'));
    await user.selectOptions(dialog.getByRole('combobox', { name: 'Einheit' }), 'Gram');
    await replace(user, dialog.getByRole('textbox', { name: 'Menge in der Packung' }), '500,5');
    await user.type(dialog.getByRole('textbox', { name: 'Packungspreis' }), '1,29{Enter}');
    await shown(5);
    expect(await sent(server.requestsTo('POST', PATH).at(-1))).toEqual({ date: TODAY, packPrice: 1.29, packAmount: 500.5,
      packUnitId: GRAM, discounted: false });
    await expectFocusOnPage();
  });

  it('D44 (f), FM-PR-1: what is missing, no amount or in the future is said at its field and not sent', async () => {
    const { server, user } = await open();
    const { field, date, save } = await openNew(user);
    await fireEvent.update(date, '2026-07-16');
    await replace(user, field('Amount in the package'), '0');
    await user.click(save);
    expect(date).toHaveAccessibleDescription(/must not be in the future/);
    expect(date).toHaveFocus();
    expect(field('Package price')).toBeInvalid();
    expect(field('Amount in the package')).toHaveAccessibleDescription(/greater than 0/);
    expect(server.requestsTo('POST', PATH)).toHaveLength(0);
  });

  it('PRICE_OUT_OF_RANGE: the refusal of the server stands at the price', async () => {
    const { user } = await open();
    const { field, select, save } = await openNew(user);
    await user.selectOptions(select('Unit'), 'Gram');
    await replace(user, field('Amount in the package'), '1000');
    await user.type(field('Package price'), '0.01');
    await user.click(save);
    await vi.waitFor(() => expect(field('Package price')).toBeInvalid());
    expect(field('Package price')).toHaveFocus();
    await user.type(field('Package price'), '5');
    expect(field('Package price')).toBeValid();
  });

  it('CONVERSION_NOT_FOUND: a package without content is refused with the units and the input stays', async () => {
    const { user } = await open();
    const { element, field, save } = await openNew(user);
    await user.type(field('Package price'), '1');
    await user.click(save);
    expect(await within(element).findByText(/Package.*Gram.*Flour/)).toBeInTheDocument();
    expect(field('Package price')).toHaveValue('1');
    await expectFocusOnPage();
  });

  it('DISH_HAS_NO_PRICES: a product that became a dish meanwhile is read again, and the tab says what that of a dish says', async () => {
    const { user, state } = await open();
    const { field, save } = await openNew(user);
    Object.assign(state.products[1]!, { kind: 'DISH', version: 1 });
    await user.type(field('Package price'), '1');
    await user.click(save);
    expect(await screen.findByText(/A cooked dish has no prices/)).toBeInTheDocument();
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(screen.queryByRole('button', { name: 'Record price' })).not.toBeInTheDocument();
    await settle();
    expect(screen.getByRole('heading', { name: 'Prices' })).toHaveFocus();
  });

  it.each(['Exclude as outlier', 'Delete'])('DISH_HAS_NO_PRICES: "%s" finds it out as well', async (action) => {
    const { user, state } = await open();
    await shown(4);
    Object.assign(state.products[1]!, { kind: 'DISH', version: 1 });
    await chooseAction(user, region(), ENTRY_103, action);
    if (action === 'Delete') {
      await answerDeletion(user, ENTRY_103);
    }
    await vi.waitFor(() => expect(document.querySelector('.product-prices')).toBeInTheDocument());
    expect(screen.queryByRole('button', { name: 'Record price' })).not.toBeInTheDocument();
    await expectFocusOnPage();
  });

  it.each([
    ['UNKNOWN_ID', (state: ProductsState) => state.stores.stores.splice(1, 1), 'Store', 'REWE'],
    ['REFERENCE_INACTIVE', (state: ProductsState) => Object.assign(state.stores.stores[1]!, { active: false }), 'Store', 'REWE'],
    ['UNKNOWN_ID', (state: ProductsState) => state.barcodes.splice(2, 1), 'Barcode', PACKAGE_OF_BARCODE],
  ] as const)('%s: a choice refused by the server is marked at its field; the choices are read again', async (_code, change,
    field_, option) => {
    const { user, state } = await open();
    const { field, select, save } = await openNew(user);
    await user.selectOptions(select('Unit'), 'Gram');
    await user.selectOptions(select(field_), optionOf(select(field_), option));
    await user.type(field('Package price'), '5');
    change(state);
    await user.click(save);
    await vi.waitFor(() => expect(select(field_)).toBeInvalid());
    expect(field('Package price')).toHaveValue('5');
    await vi.waitFor(() => expect(select(field_).textContent).toMatch(/inactive|no longer available/));
  });

  it('W04.9: a price outside the shown period or store is saved, and the page says why it is not there', async () => {
    const { user } = await open();
    await shown(4);
    const { field, select, date, save } = await openNew(user);
    await fireEvent.update(date, '2024-01-01');
    await user.selectOptions(select('Unit'), 'Gram');
    await user.type(field('Package price'), '1');
    await user.click(save);
    expect(await screen.findByText(/The price was saved\. It is not shown/)).toBeInTheDocument();
    expect(rows()).toHaveLength(4);
    await user.click(screen.getByRole('radio', { name: 'Everything' }));
    await shown(6);
    expect(screen.queryByText(/The price was saved/)).not.toBeInTheDocument();
  });

  it('W04.9: a price saved while no prices can be shown is not saved without a word', async () => {
    const { user, prices } = await open();
    await shown(4);
    await user.selectOptions(choice('Prices per'), 'Package (purchase unit)');
    await vi.waitFor(() => expect(choice('Prices per')).toBeInvalid());
    const { field, select, save } = await openNew(user);
    await user.selectOptions(select('Unit'), 'Gram');
    await user.type(field('Package price'), '1');
    await user.click(save);
    expect(await screen.findByText(/The price was saved\. The prices cannot be shown at the moment/)).toBeInTheDocument();
    expect(prices).toHaveLength(6);
    await perKilogram(user);
    await shown(5);
    expect(screen.queryByText(/The price was saved/)).not.toBeInTheDocument();
  });

  it.each([
    ['a filter', (user: User) => user.selectOptions(choice('Special offer'), 'Yes')],
    ['the search', (user: User) => user.type(screen.getByRole('searchbox'), 'large')],
  ])('W04.9: a price that %s of the table hides is saved, and the page says why it is not there', async (_name, narrow) => {
    const { user } = await open();
    await shown(4);
    await narrow(user);
    await shown(1);
    const { field, select, save } = await openNew(user);
    await user.selectOptions(select('Unit'), 'Gram');
    await user.type(field('Package price'), '1');
    await user.click(save);
    expect(await screen.findByText(/The price was saved\. The table does not show it/)).toBeInTheDocument();
    await user.click(button('Show all prices in the table'));
    await shown(5);
    expect(screen.queryByText(/The price was saved/)).not.toBeInTheDocument();
  });

  it('W04.9: a price that is shown needs no word about it, also in a filtered table', async () => {
    const { user } = await open();
    await user.selectOptions(choice('Special offer'), 'No');
    await shown(3);
    const { field, select, save } = await openNew(user);
    await user.selectOptions(select('Unit'), 'Gram');
    await user.type(field('Package price'), '1');
    await user.click(save);
    await shown(4);
    await settle();
    expect(screen.queryByText(/The price was saved/)).not.toBeInTheDocument();
  });

  it('FM-PR-3: a correction sends every field, a cleared one as null, and keeps the marks of the entry', async () => {
    const { server, user, prices } = await open();
    await shown(4);
    const { field, select, date, save } = await openEntry(user, '03/10/2026, REWE, €1.20');
    expect(date).toHaveValue('2026-03-10');
    expect(field('Package price')).toHaveValue('1.2');
    await user.selectOptions(select('Store'), 'Without store');
    await user.clear(field('Note'));
    await replace(user, field('Package price'), '1.1');
    await user.click(save);
    await vi.waitFor(() => expect(rows()[2]).toContain('Without store | 1,000 g | €1.10'));
    expect(await sent(server.requestsTo('PATCH', `${PATH}/102`).at(-1))).toEqual({ date: '2026-03-10', storeId: null,
      productBarcodeId: null, packPrice: 1.1, packAmount: 1000, packUnitId: GRAM, discounted: true, note: null, version: 0 });
    expect(prices.find(({ id }) => id === 102)).toMatchObject({ discounted: true, stockAmount: 1000, version: 1 });
    await expectFocusOnPage();
  });

  it('CONCURRENT_MODIFICATION: a price changed by someone else is reloaded into the dialog', async () => {
    const { user, prices } = await open();
    await shown(4);
    const { field, save, inside } = await openEntry(user, ENTRY_103);
    Object.assign(prices[2]!, { version: 1, packPrice: 0.8 });
    await user.type(field('Note'), 'x');
    await user.click(save);
    await user.click(await inside.findByRole('button', { name: 'Reload' }));
    await vi.waitFor(() => expect(field('Package price')).toHaveValue('0.8'));
    expect(field('Note')).toHaveValue('');
  });

  it('W04.9: one deleted by someone else closes the dialog, and the page says so', async () => {
    const { user, prices } = await open();
    await shown(4);
    const { field, save, inside } = await openEntry(user, ENTRY_103);
    prices.splice(2, 1);
    await user.type(field('Note'), 'x');
    await user.click(save);
    await inside.findByRole('button', { name: 'Reload' }).then((reload) => user.click(reload), () => undefined);
    expect(await screen.findByText(/This price no longer exists/)).toBeInTheDocument();
    await shown(3);
    await expectFocusOnPage();
  });

  it('Q-UX-1: a price corrected out of the period leaves the table, the focus stays on the page', async () => {
    const { user } = await open();
    await shown(4);
    const { date, save } = await openEntry(user, ENTRY_103);
    await fireEvent.update(date, '2020-01-01');
    await user.click(save);
    await shown(3);
    expect(await screen.findByText(/The price was saved\. It is not shown/)).toBeInTheDocument();
    await expectFocusOnPage();
  });

  it('FM-PR-3, FM-PR-4: only what was entered by hand is corrected or deleted, every price can be excluded', async () => {
    const { user } = await open();
    await shown(4);
    const menuOf = async (name: string) => {
      const menu = await openMenu(user, within(region()).getByRole('button', {
        name: (text) => plain(text) === `Actions for ${name}` }));
      return within(menu).getAllByRole('menuitem').map((item) => plain(item.textContent));
    };
    expect(await menuOf(ENTRY_104)).toEqual(['Exclude as outlier']);
    await user.keyboard('{Escape}');
    expect(await menuOf(ENTRY_103)).toEqual(['Correct', 'Exclude as outlier', 'Delete']);
  });

  it('FM-PR-4: excluding and including again is announced; everything follows and the focus stays at the row', async () => {
    const { server, user, prices } = await open();
    await perKilogram(user);
    await figureIs('Highest price', '€1.50');
    await chooseAction(user, region(), ENTRY_103, 'Exclude as outlier');
    await figureIs('Highest price', '€1.20');
    expect(await sent(server.requestsTo('PATCH', `${PATH}/103`).at(-1))).toEqual({ excluded: true, version: 0 });
    expect(markers('apart')).toBe(1);
    expect(await screen.findByText('The price is excluded and no longer counts.')).toBeInTheDocument();
    await vi.waitFor(() => expect(within(region()).getByRole('button', {
      name: (text) => plain(text) === `Actions for ${ENTRY_103}` })).toHaveFocus());
    await chooseAction(user, region(), ENTRY_103, 'Include again');
    await figureIs('Highest price', '€1.50');
    expect(await screen.findByText('The price counts again.')).toBeInTheDocument();
    expect(prices[2]).toMatchObject({ excluded: false, version: 2 });
    await expectFocusOnPage();
  });

  it('CONCURRENT_MODIFICATION: excluding an outdated entry is refused above the table, which shows the new state', async () => {
    const { user, prices } = await open();
    await shown(4);
    Object.assign(prices[2]!, { version: 1, packPrice: 0.8 });
    await chooseAction(user, region(), ENTRY_103, 'Exclude as outlier');
    await vi.waitFor(() => expect(rows()[1]).toContain('€0.80'));
    expect(screen.getByRole('alert')).not.toBeEmptyDOMElement();
    expect(prices[2]!.excluded).toBe(false);
    await expectFocusOnPage();
  });

  it('FM-PR-3: deleting asks with the name of the entry; chart, figures and table follow', async () => {
    const { server, user } = await open();
    await perKilogram(user);
    await figureIs('Highest price', '€1.50');
    await chooseAction(user, region(), ENTRY_103, 'Delete');
    await answerDeletion(user, ENTRY_103);
    await shown(3);
    expect(server.requestsTo('DELETE', `${PATH}/103`).at(-1)?.headers.get('If-Match')).toBe('"0"');
    await figureIs('Highest price', '€1.20');
    expect(markers()).toBe(3);
    await expectFocusOnPage();
  });

  it('PRICE_NOT_MANUAL: the refusal of a deletion is said with the text of the server', async () => {
    const { user, prices } = await open();
    await shown(4);
    prices[2]!.source = 'IMPORT'; // the page does not know
    await chooseAction(user, region(), ENTRY_103, 'Delete');
    await answerDeletion(user, ENTRY_103);
    expect(await screen.findByText(/by hand/, { selector: '[role=alert] *' })).toBeInTheDocument();
    await vi.waitFor(() => expect(rows()[1]).toContain('Import'));
    await expectFocusOnPage();
  });

  it('FM-PR-2, FM-PR-5, W04.9: the price of a purchase counts like the others and leads to its booking in the journal', async () => {
    const prices = flourPrices();
    prices[3]!.stockTransactionId = 77;
    const { user } = await open({ prices, permissions: ['MASTERDATA_READ', 'MASTERDATA_WRITE', 'JOURNAL_READ'] });
    await perKilogram(user);
    await figureIs('Lowest price', '€0.90'); // the purchase
    expect(markers()).toBe(4);
    const booking = within(table()).getByRole('link', { name: (text) => plain(text) === `Purchase (${ENTRY_104}): show the booking in the journal` });
    expect(booking).toHaveAttribute('href', '/journal?transactionId=77');
    expect(within(table()).getAllByRole('link')).toHaveLength(1);
    const menu = await openMenu(user, within(region()).getByRole('button', {
      name: (text) => plain(text) === `Actions for ${ENTRY_104}` }));
    expect(within(menu).getAllByRole('menuitem').map(({ textContent }) => textContent?.trim())).toEqual(['Exclude as outlier']);
  });

  it('FM-PR-2: who may not read the journal sees the source as text; a purchase of before has no booking to show', async () => {
    const prices = flourPrices();
    prices[3]!.stockTransactionId = 77;
    await open({ prices });
    await shown(4);
    expect(rows()[0]).toContain('Purchase');
    expect(within(table()).queryByRole('link')).toBeNull();
  });

  it('W04.9: after a lost answer to an exclusion the prices are read again, once, and the failure is reported', async () => {
    const { server, user } = await open({ arrange: (_state, fake) => {
      const answer = fake.handlerFor('PATCH', `${PATH}/103`);
      fake.on('PATCH', `${PATH}/103`, async (request) => {
        await answer(request);
        return new Response(null, { status: 504 }); // done, but nobody hears of it
      });
    } });
    await shown(4);
    const before = queries(server).length;
    reportRejectionsToWindow();
    await chooseAction(user, region(), ENTRY_103, 'Exclude as outlier');
    await vi.waitFor(() => expect(rows()[1]).toMatch(/\| Yes \| –$/));
    expect(queries(server)).toHaveLength(before + 1);
    await expectFocusOnPage();
  });

  it('W04.9, Q-UX-1: while a price is being saved the focus stays on "Save"; then it goes back to the page', async () => {
    const held = holdAnswers('POST', PATH);
    const { user, server } = await open({ arrange: (_state, fake) => held.before(fake) });
    const { field, select, save } = await openNew(user);
    await user.type(field('Package price'), '1');
    await user.selectOptions(select('Unit'), 'Gram');
    save.focus();
    await user.keyboard('{Enter}');
    await vi.waitFor(() => expect(server.requestsTo('POST', PATH)).toHaveLength(1));
    await settle();
    expect(save).toHaveFocus();
    await user.keyboard('{Enter}');
    held.open();
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    await expectFocusOnPage();
    expect(server.requestsTo('POST', PATH)).toHaveLength(1);
  });

  it('W04.9: while a price is being changed no other change starts', async () => {
    const held = holdAnswers('PATCH', `${PATH}/103`);
    const { user } = await open({ arrange: (_state, server) => held.before(server) });
    await shown(4);
    await chooseAction(user, region(), ENTRY_103, 'Exclude as outlier');
    const menus = () => within(region()).getAllByRole('button', { name: /^Actions for/ });
    await vi.waitFor(() => menus().forEach((menu) => expect(menu).toBeDisabled()));
    held.open();
    await vi.waitFor(() => menus().forEach((menu) => expect(menu).toBeEnabled()));
    await expectFocusOnPage();
  });

  it('W00.7: going to another tab with input in the dialog asks first', async () => {
    const { user, router } = await open();
    const { field } = await openNew(user);
    await user.type(field('Package price'), '1');
    void router.push('/products/2?tab=barcodes');
    expect(await screen.findByRole('alertdialog')).toBeInTheDocument();
    await user.keyboard('{Escape}');
    await settle();
    expect(router.currentRoute.value.query.tab).toBe('prices');
    expect(field('Package price')).toHaveValue('1');
  });

  it('W00.7: input in the dialog is not lost by giving up unasked', async () => {
    const { user } = await open();
    const { field, inside } = await openNew(user);
    await user.type(field('Package price'), '1');
    await user.click(inside.getByRole('button', { name: 'Cancel' }));
    const question = await screen.findByRole('alertdialog');
    expect(question).toBeInTheDocument();
    await user.keyboard('{Escape}');
    expect(field('Package price')).toHaveValue('1');
  });
});

describe('the prices follow the stock while the tab is open (W04.9, FM-BK-3, FM-PR-2)', () => {
  /** The backend withdraws the price of a purchase that is undone. */
  const withdrawPurchase = (prices: StoredPrice[]) => prices.splice(prices.findIndex(({ id }) => id === 104), 1);
  const OUTDATED = /^The prices could not be read again after a change of the stock/;

  it('a purchase that is undone leaves chart, figures and table with one reading; filter and order stay', async () => {
    const { user, server, prices } = await open();
    await shown(4);
    await user.selectOptions(choice('Special offer'), 'No');
    await user.click(within(table()).getByRole('button', { name: /^Package price/ }));
    await pageBecomes(() => expect(rows().map((row) => row.split(' | ')[3])).toEqual(['€0.50', '€0.75', '€0.90']));
    expect(markers()).toBe(4);
    const before = queries(server).length;

    withdrawPurchase(prices);
    stockChanged();

    await figureIs('Last price', '€1.50');
    expect(figures()['Prices that count']).toBe('3 of 3');
    await pageBecomes(() => expect(rows().map((row) => row.split(' | ')[3])).toEqual(['€0.50', '€0.75']));
    expect(markers()).toBe(3);
    expect(legend()).not.toContain('Without store');
    await settle();
    expect(queries(server)).toHaveLength(before + 1);
  });

  it('the only price goes with its purchase: the tab says that there is none', async () => {
    const { prices } = await open({ prices: [price(104, '2026-06-10', 0.9, 1000, { source: 'PURCHASE' })] });
    await shown(1);
    prices.length = 0;
    stockChanged();
    await pageBecomes(() => expect(screen.getByText(/^There are no prices in this period/)).toBeInTheDocument());
    expect(screen.queryByRole('img')).toBeNull();
    expect(figures()).toEqual({});
  });

  it('an open dialog keeps its input and the focus over such a reading, and saves it afterwards', async () => {
    const { user, prices } = await open();
    const { field, select, save, element } = await openNew(user);
    await user.type(field('Package price'), '2.5');
    withdrawPurchase(prices);
    stockChanged();
    await figureIs('Last price', '€1.50');
    await settle();
    expect(element).toBeInTheDocument();
    expect(field('Package price')).toHaveValue('2.5');
    expect(field('Package price')).toHaveFocus();
    await user.selectOptions(select('Barcode'), optionOf(select('Barcode'), PACKAGE_OF_BARCODE));
    await user.click(save);
    await pageBecomes(() => expect(screen.queryByRole('dialog')).toBeNull());
    await figureIs('Last price', '€2.50');
  });

  it('a reading that fails keeps what is shown and says so, until it is read again', async () => {
    let isDown = false;
    const { user, prices } = await open({ arrange: (_state, server) => {
      const answer = server.handlerFor('GET', PATH);
      server.on('GET', PATH, (request) => (isDown ? new Response(null, { status: 503 }) : answer(request)));
    } });
    await shown(4);
    withdrawPurchase(prices);
    isDown = true;
    stockChanged();
    const note = await onPage(() => screen.queryByText(OUTDATED));
    expect(note.closest('[role="status"]')).not.toBeNull();
    expect(figures()['Last price']).toBe('€0.90');
    expect(rows()).toHaveLength(4);
    expect(markers()).toBe(4);

    isDown = false;
    await user.click(button('Try again'));
    await figureIs('Last price', '€1.50');
    await shown(3);
    expect(screen.queryByText(OUTDATED)).toBeNull();
    await expectFocusOnPage();
  });

  it('in place of a reading the user waits for it fails as that one: no prices of another choice stay', async () => {
    const held = holdAnswers('GET', PATH, ({ url }) => url.includes('from=1900'));
    let isDown = false;
    const { user } = await open({ arrange: (_state, server) => {
      held.before(server);
      const answer = server.handlerFor('GET', PATH);
      server.on('GET', PATH, (request) => (isDown ? new Response(null, { status: 503 }) : answer(request)));
    } });
    await shown(4);
    await user.click(screen.getByRole('radio', { name: 'Everything' }));
    isDown = true;
    stockChanged();
    expect(await onPage(() => screen.queryByText('The prices could not be loaded.'))).toBeInTheDocument();
    expect(screen.queryByText(OUTDATED)).toBeNull();
    expect(screen.queryByRole('img')).toBeNull();
    held.open();
  });
});
