import { expect } from '@playwright/test';
import { GROCY_KEY } from '../grocy/server.ts';
import type { Api } from './api';
import { IMPORT_MILLISECONDS, withNotificationsAlone, withProductGroupsAlone } from './exclusive';
import { presentIn, type Behaviour, type Counts, type Hint, type Household, type Present } from './household';
import type { NamedRecord, Unit } from './masterData';
import type { Stock } from './stock';

export { GROCY_KEY };

const ADDRESS_SETTING = 'import.grocyAddress';
/** Stock that is only there to be there is never reported as expiring. */
const FAR_OFF = '2099-12-31';
/** Less than any minimum stock of a household. */
const TOO_LITTLE = 1;

export interface Stage {
  stage: string;
  counts: Counts[];
}

export interface Question {
  key: string;
  code: string;
  recordName: string;
  text: string;
  required: boolean;
  proposal?: string;
  answeredBefore: boolean;
}

export interface Preview {
  sourceAddress: string;
  sourceVersion: string;
  stages: Stage[];
  questions: Question[];
  hints: Hint[];
}

export interface Run {
  id: number;
  status: string;
  startedAt: string;
  sourceAddress: string;
  sourceVersion: string;
  warnings: number;
  errors: number;
  stages: Stage[];
}

interface StoredProduct extends NamedRecord {
  stockUnit: Unit;
  defaultLocation?: NamedRecord;
}

/** The import through the API, for a test that needs its result and is not about the page of the import. */
export class GrocyImports {
  constructor(private readonly api: Api, private readonly stock: Stock) {}

  /** Saves the address and the key of the stand-in (W26.1). */
  async connect({ address }: Household): Promise<void> {
    const known = await this.settings();
    const setting = (key: string, value: string) =>
      ({ key, value, version: known.find((entry) => entry.key === key)?.version });
    await this.api.put('/settings', { settings: [setting(ADDRESS_SETTING, address),
      setting('import.grocyApiKey', GROCY_KEY)] });
  }

  /** The address an import would read from. */
  async address(): Promise<unknown> {
    return (await this.settings()).find(({ key }) => key === ADDRESS_SETTING)?.value;
  }

  /** What there is before an import. */
  present(): Promise<Present> {
    return presentIn(this.api);
  }

  /** The newest first. */
  runs(): Promise<Pick<Run, 'id' | 'startedAt'>[]> {
    return this.api.getAll('/imports/runs', { sort: 'startedAt,desc' });
  }

  run(id: number): Promise<Run> {
    return this.api.get(`/imports/runs/${id}`);
  }

  /** Imports the household with the proposed answers, inside `withImportsAlone`. */
  async import(household: Household, behaviour: Behaviour = 'UPDATE'): Promise<{ preview: Preview; run: Run }> {
    await this.connect(household);
    const request = { scope: ['MASTER_DATA'], behaviour };
    const preview = await this.api.post<Preview>('/imports/grocy/preview', request);
    const answers = preview.questions.flatMap(({ key, proposal }) =>
      (proposal === undefined ? [] : [{ key, answer: proposal }]));
    return await this.alone(household, async () => {
      const { id } = await this.api.post<Run>('/imports/grocy/run', { ...request, answers });
      await expect.poll(async () => (await this.run(id)).status,
        { message: `import ${id} has ended`, timeout: IMPORT_MILLISECONDS }).not.toBe('RUNNING');
      const run = await this.run(id);
      expect(run, `import ${id}`).toMatchObject({ errors: 0, status: expect.stringMatching(/^COMPLETED/) });
      return { preview, run };
    });
  }

  /**
   * One run, from its start until nothing of it can come up in another test: it creates product groups, and products
   * with a minimum stock. The comparison of the whole stock, a minute after the start of the application and then every
   * hour, would report them as below it at a moment nobody knows, and push what another test expects out of the bell
   * (W00.5). So they get enough stock before the notifications belong to somebody else again.
   */
  async alone<T>(household: Household, run: () => Promise<T>): Promise<T> {
    return await withNotificationsAlone(async () => {
      const result = await withProductGroupsAlone(run);
      await this.fillUp(household);
      return result;
    });
  }

  /**
   * Too little first, and enough only once that has been reported: when the report is gone again, a comparison has seen
   * the full stock. Comparisons run one after the other and each reads the present stock, so no later one, and none
   * that was under way, can report it again.
   */
  private async fillUp({ productsWithMinimum }: Household): Promise<void> {
    const minimums = new Map(productsWithMinimum.map(({ name, minStockAmount = 0 }) => [name, minStockAmount]));
    const products = (await this.api.getAll<StoredProduct>('/products')).filter(({ name }) => minimums.has(name));
    const minimumOf = ({ name }: NamedRecord): number => minimums.get(name) ?? 0;
    const inStock = new Map(await Promise.all(products.map(async ({ id }) => [id, await this.stockOf(id)] as const)));
    const lacking = products.filter((product) => (inStock.get(product.id) ?? 0) < minimumOf(product));
    for (const product of lacking.filter(({ id }) => inStock.get(id) === 0)) {
      await this.put(product, TOO_LITTLE);
    }
    const ids = lacking.map(({ id }) => id);
    await expect.poll(() => this.belowMinimum(ids), { message: 'the products without enough stock are reported' })
      .toEqual(ids.toSorted((one, other) => one - other));
    for (const product of lacking) {
      await this.put(product, minimumOf(product));
    }
    await expect.poll(() => this.belowMinimum(ids), { message: 'none of them is below its minimum any more' })
      .toEqual([]);
  }

  private async put(product: StoredProduct, amount: number): Promise<void> {
    const { stockUnit: unit, defaultLocation: location } = product;
    if (location === undefined) {
      throw new Error(`Nobody knows where "${product.name}" is kept`);
    }
    await this.stock.purchase(product, { amount, unit, location, dueDate: FAR_OFF });
  }

  private async stockOf(id: number): Promise<number> {
    const { stock } = await this.api.get<{ stock: { stockAmount: { amount: number } } }>(`/stock/products/${id}`);
    return stock.stockAmount.amount;
  }

  /** Which of these products are reported as below their minimum stock, in the order of their numbers. */
  private async belowMinimum(ids: readonly number[]): Promise<number[]> {
    return (await this.api.getAll<{ type: string; product?: { id: number } }>('/notifications'))
      .filter(({ type }) => type === 'BELOW_MIN').map(({ product }) => product?.id ?? 0)
      .filter((id) => ids.includes(id)).toSorted((one, other) => one - other);
  }

  private settings(): Promise<{ key: string; value?: unknown; version?: number }[]> {
    return this.api.get('/settings');
  }
}
