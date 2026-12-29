import { expect, type Locator } from '@playwright/test';
import type { App } from './app';
import type { NamedRecord } from './masterData';

const PRODUCT_PAGE = /\/products\/(\d+)$/;

/** The page of a new product (W05) with its first stock (W05.4). */
export class ProductCreation {
  /** The section of the first stock. */
  readonly stock: Locator;

  constructor(private readonly app: App) {
    this.stock = app.region('web.lookup.stock.title');
  }

  async open(): Promise<void> {
    await this.app.page.goto('/products');
    await this.app.button('web.products.new').click();
    await expect(this.app.field('web.products.barcodes.code')).toBeVisible();
  }

  /** Adds a stock entry to the first stock, whose fields are empty. */
  async addStock(): Promise<void> {
    await this.app.button('web.lookup.stock.add', this.stock).click();
  }

  /** A control of the first stock by its label. */
  input(key: string, args: readonly string[] = []): Locator {
    return this.app.field(key, this.stock, args);
  }

  /** The field holds this and says that it was proposed (D66). */
  async expectProposed(key: string, value: string): Promise<void> {
    await expect(this.input(key)).toHaveValue(value);
    await expect(this.input(key)).toHaveAccessibleDescription(this.app.t('web.booking.proposal.hint'));
  }

  /** Saves, and waits for the page of the product, whose address names its id. */
  async create(name: string): Promise<NamedRecord> {
    const { page } = this.app;
    await this.app.button('web.form.save').click();
    await expect(this.app.heading(name)).toBeVisible();
    await expect(page).toHaveURL(PRODUCT_PAGE);
    return { id: Number(PRODUCT_PAGE.exec(page.url())?.[1]), name };
  }

  /** Saves the product with its first stock; the confirmation (W00.8) names `subject`, amount and product. */
  async createWithStock(name: string, subject: string): Promise<{ product: NamedRecord; confirmation: Locator }> {
    const product = await this.create(name);
    const confirmation = this.app.page.getByRole('status')
      .filter({ hasText: this.app.t('web.booking.done.initialStock', [subject]) });
    await expect(confirmation).toBeVisible();
    return { product, confirmation };
  }
}
