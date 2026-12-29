import { expect } from '@playwright/test';
import type { App } from './app';
import { dateIn, numberIn, priceIn } from './formats';
import type { NamedRecord, Unit } from './masterData';
import type { Language } from './texts';

interface UnitAmount {
  amount: number;
  unit: Unit;
}

/** `GET /stock/products/{id}` (D73), as far as a product without states and conversions of its past has it. */
export interface Figures {
  stock: { stockAmount: UnitAmount };
  averagePrice?: { price: number; unit: Unit; count: number; from: string; to: string };
  lastPurchase: { amount: UnitAmount; date: string; price: number; store: NamedRecord };
  usage: { consumption: { amount: UnitAmount }; spoilage: { amount: UnitAmount } };
}

export type ProductTab = 'data' | 'stock' | 'journal';

/** The page of a product (W04) with its tabs. */
export class ProductPage {
  constructor(private readonly app: App, private readonly language: Language) {}

  async show(tab: ProductTab): Promise<void> {
    const button = this.app.tab(`web.products.tab.${tab}`);
    await button.click();
    await expect(button).toHaveAttribute('aria-selected', 'true');
  }

  /** W04.1: the number in brackets. */
  async expectNumber(tab: ProductTab, entries: number): Promise<void> {
    await expect(this.app.tab(`web.products.tab.${tab}`))
      .toHaveText(`${this.app.t(`web.products.tab.${tab}`)} (${entries})`);
  }

  /** W04.2: every key figure as the server computes it, in the order of the page. */
  async expectFigures({ stock, averagePrice, lastPurchase, usage }: Figures): Promise<void> {
    const t = (key: string, args: readonly (string | number)[] = []): string =>
      this.app.t(`web.products.figures.${key}`, args);
    const amount = (of: UnitAmount): string => `${numberIn(this.language, of.amount)} ${of.unit.abbreviation}`;
    const date = (day: string): string => dateIn(this.language, day);
    const price = (value: number): string => priceIn(this.language, value);
    const region = this.app.region('web.products.figures.title');
    await expect(region.getByRole('term')).toHaveText([t('stock'),
      ...(averagePrice === undefined ? [] : [t('average.name')]),
      t('last.name'), t('usage.consumption'), t('usage.spoilage')]);
    await expect(region.getByRole('definition')).toHaveText([amount(stock.stockAmount),
      ...(averagePrice === undefined ? [] : [t('average.perUnit', [price(averagePrice.price), averagePrice.unit.name]),
        t('average.of', [averagePrice.count,
          t('average.period', [date(averagePrice.from), date(averagePrice.to)])])]),
      t('last.value', [date(lastPurchase.date), amount(lastPurchase.amount)]),
      t('last.price', [price(lastPurchase.price)]), t('last.store', [lastPurchase.store.name]),
      amount(usage.consumption.amount), amount(usage.spoilage.amount)]);
  }
}
