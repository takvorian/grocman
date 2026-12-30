import { expect } from '@playwright/test';
import { ownRecords, pathOf, tablesOf, type State } from '../grocy/household.ts';
import { readTables, RECORDINGS, type GrocyRow, type Tables } from '../grocy/recordings.ts';
import { GROCY_KEY, PORT } from '../grocy/server.ts';
import type { Api } from './api';
import { withProductGroupsAlone } from './exclusive';
import type { NamedRecord } from './masterData';
import type { KnownProduct } from './productPage';

export { GROCY_KEY, ownRecords };

export type Behaviour = 'UPDATE' | 'SKIP';

/** What an import does, or did, with the records of one kind. */
export interface Counts {
  entity: string;
  read: number;
  created: number;
  updated: number;
  unchanged: number;
  skipped: number;
  failed: number;
}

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
  hints: { level: string; code: string; entity?: string; text: string }[];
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

/** A product as `GET /products` gives it, as far as the import fills it in. */
export interface ImportedProduct extends NamedRecord {
  active: boolean;
  stockUnit: NamedRecord;
  purchaseUnit?: NamedRecord;
  productGroup?: NamedRecord;
  parentProduct?: NamedRecord;
  defaultLocation?: NamedRecord;
  defaultStore?: NamedRecord;
  minStockAmount?: number;
  quickConsumeAmount: number;
}

/** What an import makes of a row of Grocy. */
type ProductValues = KnownProduct & { active: boolean };

const RECORDED = readTables(RECORDINGS);
/** The lists of the application, by the table of Grocy they are filled from. */
const LISTS = {
  quantity_units: '/units',
  locations: '/locations',
  shopping_locations: '/stores',
  product_groups: '/product-groups',
  products: '/products',
} as const;
type Table = keyof typeof LISTS;

/** A household the stand-in for Grocy serves (e2e/grocy): where it is, and what its tables hold. */
export class Household {
  readonly address: string;

  private constructor(path: string, private readonly tables: Tables) {
    this.address = `http://grocy:${PORT}${path}`;
  }

  static readonly recorded = new Household('', RECORDED);

  /** The recorded household with a few records of the test's own beside it (`ownRecords`). */
  static of(mark: string, state: State = 'first'): Household {
    return new Household(pathOf(mark, state), tablesOf(RECORDED, mark, state));
  }

  /** The row with this number. */
  entry(table: Table, id: unknown): GrocyRow {
    const found = this.rows(table).find((row) => row.id === id);
    if (found === undefined) {
      throw new Error(`The household has no row ${String(id)} in ${table}`);
    }
    return found;
  }

  /** The name of a record; GrocMan takes it over without the white space around it. */
  nameOf(table: Table, id: unknown): string {
    return trimmed(this.entry(table, id));
  }

  names(table: Table): string[] {
    return this.rows(table).map(trimmed);
  }

  /** How many records of each kind an import reads (FM-IMP-3): both directions of a conversion are one record. */
  get sizes(): Record<string, number> {
    return { UNIT: this.rows('quantity_units').length,
      UNIT_CONVERSION: pairsIn(this.conversions.filter(({ product_id: product }) => product === null)),
      LOCATION: this.rows('locations').length, STORE: this.rows('shopping_locations').length,
      PRODUCT_GROUP: this.rows('product_groups').length, PRODUCT: this.rows('products').length,
      PRODUCT_CONVERSION: pairsIn(this.conversions.filter(({ product_id: product }) => product !== null)) };
  }

  /** What 1 of the first unit is in the second one. */
  factorOf(from: string, to: string, product: string | null = null): number {
    const productId = product === null ? null : this.rows('products').find((row) => trimmed(row) === product)?.id;
    const found = this.conversions.find((row) => row['product_id'] === productId
      && this.nameOf('quantity_units', row['from_qu_id']) === from
      && this.nameOf('quantity_units', row['to_qu_id']) === to);
    return Number(found?.['factor']);
  }

  /** What GrocMan shows of a product after its import (FM-IMP-3). */
  product(id: number): ProductValues {
    const row = this.entry('products', id);
    // A group that is gone in Grocy stays empty.
    const optional = (table: Table, value: unknown): string | undefined =>
      (this.rows(table).some((candidate) => candidate.id === value) ? this.nameOf(table, value) : undefined);
    const minimum = Number(row['min_stock_amount']);
    return {
      name: trimmed(row),
      active: row['active'] === 1,
      stockUnit: this.nameOf('quantity_units', row['qu_id_stock']),
      purchaseUnit: this.nameOf('quantity_units', row['qu_id_purchase']),
      productGroup: optional('product_groups', row['product_group_id']),
      parentProduct: this.parentOf(row),
      defaultLocation: optional('locations', row['location_id']),
      defaultStore: optional('shopping_locations', row['shopping_location_id']),
      minStockAmount: minimum === 0 ? undefined : minimum,
    };
  }

  /** Conversions with factor 1, which Grocy adds by itself: left out until somebody confirms them (FM-IMP-3). */
  get unconfirmed(): number {
    return pairsIn(this.conversions.filter(({ factor }) => factor === 1));
  }

  get products(): ProductValues[] {
    return this.rows('products').map(({ id }) => this.product(id));
  }

  private get conversions(): readonly GrocyRow[] {
    return this.tables.get('quantity_unit_conversions') ?? [];
  }

  private rows(table: Table): readonly GrocyRow[] {
    return this.tables.get(table) ?? [];
  }

  /** GrocMan knows one level of parents (FM-P-2): the topmost one of Grocy. */
  private parentOf(row: GrocyRow): string | undefined {
    const parent = row['parent_product_id'];
    if (parent === null) {
      return undefined;
    }
    const above = this.entry('products', parent);
    return this.parentOf(above) ?? trimmed(above);
  }
}

/** Pairs of units, each counted once for each product. */
function pairsIn(conversions: readonly GrocyRow[]): number {
  return new Set(conversions.map(({ product_id: product, from_qu_id: from, to_qu_id: to }) =>
    [product, ...[from, to].map(Number).toSorted((one, other) => one - other)].join(' '))).size;
}

function trimmed(row: GrocyRow): string {
  return String(row['name']).trim();
}

/** A product of the API in the words of {@link Household.product}. */
export function valuesOf(product: ImportedProduct): ProductValues {
  const { name, active, stockUnit, purchaseUnit, productGroup, parentProduct, defaultLocation, defaultStore,
    minStockAmount } = product;
  return { name, active, stockUnit: stockUnit.name, purchaseUnit: purchaseUnit?.name,
    productGroup: productGroup?.name, parentProduct: parentProduct?.name, defaultLocation: defaultLocation?.name,
    defaultStore: defaultStore?.name, minStockAmount };
}

/** Every record of the household is there once, however many imports there were (FM-IMP-3). */
export async function expectEachOnce(api: Api, household: Household): Promise<void> {
  for (const table of Object.keys(LISTS) as Table[]) {
    const names = household.names(table);
    const present = (await api.getAll<NamedRecord>(LISTS[table])).map(({ name }) => name)
      .filter((name) => names.includes(name));
    expect(present.toSorted(), LISTS[table]).toEqual(names.toSorted());
  }
}

/** The import through the API, for a test that needs its result and is not about the page of the import. */
export class GrocyImports {
  constructor(private readonly api: Api) {}

  /** Saves the address and the key of the stand-in (W26.1). */
  async connect({ address }: Household): Promise<void> {
    const known = await this.api.get<{ key: string; version?: number }[]>('/settings');
    const setting = (key: string, value: string) =>
      ({ key, value, version: known.find((entry) => entry.key === key)?.version });
    await this.api.put('/settings', { settings: [setting('import.grocyAddress', address),
      setting('import.grocyApiKey', GROCY_KEY)] });
  }

  /** The newest first. */
  runs(): Promise<Pick<Run, 'id' | 'startedAt'>[]> {
    return this.api.getAll('/imports/runs', { sort: 'startedAt,desc' });
  }

  run(id: number): Promise<Run> {
    return this.api.get(`/imports/runs/${id}`);
  }

  /** Imports the household with the proposed answers, inside `withImportsAlone`. */
  async import(household: Household, behaviour: Behaviour = 'UPDATE'): Promise<Run> {
    await this.connect(household);
    const request = { scope: ['MASTER_DATA'], behaviour };
    const { questions } = await this.api.post<Preview>('/imports/grocy/preview', request);
    const answers = questions.flatMap(({ key, proposal }) =>
      (proposal === undefined ? [] : [{ key, answer: proposal }]));
    return await withProductGroupsAlone(async () => {
      const { id } = await this.api.post<Run>('/imports/grocy/run', { ...request, answers });
      await expect.poll(async () => (await this.run(id)).status, { message: `import ${id} has ended` })
        .not.toBe('RUNNING');
      const run = await this.run(id);
      expect(run, `import ${id}`).toMatchObject({ errors: 0, status: expect.stringMatching(/^COMPLETED/) });
      return run;
    });
  }
}
