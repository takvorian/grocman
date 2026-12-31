import { expect } from '@playwright/test';
import type { App } from './app';
import { dateIn, numberIn, priceIn } from './formats';
import type { NamedRecord, Unit } from './masterData';
import type { Language } from './texts';

interface UnitAmount {
  amount: number;
  unit: Unit;
}

interface PricePerUnit {
  price: number;
  unit: Unit;
  count: number;
}

/** `GET /stock/products/{id}` (D73), as far as a product without states and conversions of its past has it. */
export interface Figures {
  stock: { stockAmount: UnitAmount };
  stockFigures: { entries: number; openedAmount: UnitAmount; value: number; entriesAtLastPrice: number;
    entriesWithoutPrice: number };
  /** `readable` is there where the price is too small to be told apart in the stock unit (D46). */
  averagePrice?: PricePerUnit & { from: string; to: string; notComparable: number; readable?: PricePerUnit };
  lastPurchase: { transactionId: number; amount: UnitAmount; date: string; price: number; store: NamedRecord };
  usage: { from: string; to: string; consumption: { amount: UnitAmount }; spoilage: { amount: UnitAmount } };
}

/** What an import knows of a product: the names of what it refers to; `undefined`: nothing is set. */
export interface KnownProduct {
  name: string;
  stockUnit: string;
  purchaseUnit: string | undefined;
  productGroup: string | undefined;
  parentProduct: string | undefined;
  defaultLocation: string | undefined;
  defaultStore: string | undefined;
  /** In the stock unit. */
  minStockAmount: number | undefined;
}

export type ProductTab = 'data' | 'conversions' | 'barcodes' | 'stock' | 'prices' | 'journal';

/** The page of a product (W04) with its tabs. */
export class ProductPage {
  constructor(private readonly app: App, private readonly language: Language) {}

  /** From the list of the products (W04.7). */
  async open({ name }: Pick<KnownProduct, 'name'>): Promise<void> {
    await this.app.navigationLink('web.nav.products').click();
    // Other lists have a search field of the same name.
    await expect(this.app.heading(this.app.t('web.products.title'))).toBeVisible();
    await this.app.field('web.products.search').fill(name);
    await this.app.page.getByRole('link', { name, exact: true }).click();
    await expect(this.app.heading(name)).toBeVisible();
  }

  /** W04.2: the master data as somebody reads them who may not change them; `abbreviation`: that of the stock unit. */
  async expectMasterData(product: KnownProduct, abbreviation: string): Promise<void> {
    const { minStockAmount } = product;
    await this.app.expectFact('web.products.amounts.stockUnit', product.stockUnit);
    await this.app.expectFact('web.products.amounts.purchaseUnit', product.purchaseUnit);
    await this.app.expectFact('web.products.minStock', minStockAmount === undefined ? undefined
      : `${numberIn(this.language, minStockAmount)} ${abbreviation}`);
    await this.app.expectFact('web.products.group', product.productGroup);
    await this.app.expectFact('web.products.parent', product.parentProduct);
    await this.app.expectFact('web.products.store', product.defaultStore);
    await this.app.expectFact('web.products.storage.defaultLocation', product.defaultLocation);
  }

  async show(tab: ProductTab): Promise<void> {
    await this.app.tab(`web.products.tab.${tab}`).click();
    await this.expectShown(tab);
  }

  async expectShown(tab: ProductTab): Promise<void> {
    await expect(this.app.tab(`web.products.tab.${tab}`)).toHaveAttribute('aria-selected', 'true');
  }

  /** W04.1: the number in brackets. */
  async expectNumber(tab: ProductTab, entries: number): Promise<void> {
    await expect(this.app.tab(`web.products.tab.${tab}`))
      .toHaveText(`${this.app.t(`web.products.tab.${tab}`)} (${entries})`);
  }

  /** W04.2: every key figure as the server computes it, in the order of the page, and nothing else. */
  async expectFigures({ stock, stockFigures, averagePrice, lastPurchase, usage }: Figures): Promise<void> {
    const t = (key: string, args: readonly (string | number)[] = []): string =>
      this.app.t(`web.products.figures.${key}`, args);
    const amount = (of: UnitAmount): string => `${numberIn(this.language, of.amount)} ${of.unit.abbreviation}`;
    const date = (day: string): string => dateIn(this.language, day);
    const price = (value: number): string => priceIn(this.language, value);
    const region = this.app.region('web.products.figures.title');
    await expect(region.getByRole('term')).toHaveText([t('stock'), t('opened'), this.app.t('web.stock.totals.value'),
      ...(averagePrice === undefined ? [] : [t('average.name')]),
      t('last.name'), t('usage.consumption'), t('usage.spoilage')]);
    await expect(region.getByRole('definition')).toHaveText([amount(stock.stockAmount),
      amount(stockFigures.openedAmount), price(stockFigures.value), ...this.valueKnown(stockFigures),
      ...(averagePrice === undefined ? [] : this.average(averagePrice)),
      t('last.value', [date(lastPurchase.date), amount(lastPurchase.amount)]),
      t('last.price', [price(lastPurchase.price)]), t('last.store', [lastPurchase.store.name]),
      amount(usage.consumption.amount), amount(usage.spoilage.amount)]);
    await expect(region.getByText(t('usage.period', [date(usage.from), date(usage.to)]), { exact: true }))
      .toBeVisible();
  }

  /** W04.2: a link below the key figures: to the single entries, or to the booking of the last purchase. */
  async followFigure(link: 'toStock' | 'last.booking'): Promise<void> {
    await this.app.region('web.products.figures.title')
      .getByRole('link', { name: this.app.t(`web.products.figures.${link}`), exact: true }).click();
  }

  /** How far the value is known: what counts with the last price of the product, and what has none at all (FM-S-5). */
  private valueKnown({ entriesAtLastPrice, entriesWithoutPrice }: Figures['stockFigures']): string[] {
    const said = (entries: number, one: string, several: string): string[] => (entries === 0 ? []
      : [entries === 1 ? this.app.t(one) : this.app.t(several, [entries])]);
    return [...said(entriesAtLastPrice, 'web.stock.totals.oneAtLastPrice', 'web.stock.totals.atLastPrice'),
      ...said(entriesWithoutPrice, 'web.stock.totals.oneWithoutPrice', 'web.stock.totals.withoutPrice')];
  }

  private average({ from, to, notComparable, readable, ...inStockUnit }: NonNullable<Figures['averagePrice']>):
    string[] {
    const { t } = this.app;
    const { price, unit, count } = readable ?? inStockUnit;
    const period = t('web.products.figures.average.period', [dateIn(this.language, from), dateIn(this.language, to)]);
    return [t('web.products.figures.average.perUnit', [priceIn(this.language, price), unit.name]),
      t('web.products.figures.average.of', [count, period]),
      ...(readable !== undefined || notComparable === 0 ? []
        : [t('web.products.figures.average.notComparable', [notComparable])])];
  }
}
