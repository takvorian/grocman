import { expect } from '@playwright/test';
import { GRAM, ownRecords, pathOf, tablesOf, type State } from '../grocy/household.ts';
import { readTables, RECORDINGS, type GrocyRow, type Tables } from '../grocy/recordings.ts';
import { PORT } from '../grocy/server.ts';
import type { Api } from './api';
import type { NamedRecord } from './masterData';
import type { KnownProduct } from './productPage';
import type { Translate } from './texts';

export { ownRecords };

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
type Outcome = 'created' | 'updated' | 'unchanged' | 'skipped';

export interface Stage {
  stage: string;
  counts: Counts[];
}

/** A hint of a preview or a message of a run. */
export interface Hint {
  level: string;
  code: string;
  entity?: string;
  recordName?: string;
  arguments: string[];
  text: string;
}

/** The lists of the application, by the table of Grocy they are filled from. */
const LISTS = {
  quantity_units: '/units',
  locations: '/locations',
  shopping_locations: '/stores',
  product_groups: '/product-groups',
  products: '/products',
} as const;
type Table = keyof typeof LISTS;
const TABLES = Object.keys(LISTS) as Table[];

/** What GrocMan has: the names in its lists, and its conversions by {@link pairOf}. */
export type Present = Record<Table | 'conversions', ReadonlySet<string>>;

export type Gone = Readonly<Record<string, number>>;

/** What an import finds in GrocMan, from which follows what it does with each record of a household. */
export interface Situation {
  behaviour: Behaviour;
  present: Present;
  /** Products of an earlier import that are otherwise in Grocy now, by the name they have there. */
  changed?: readonly string[];
  /** Products GrocMan had before any import: found by their name and left as they are (FM-IMP-1). */
  recognised?: readonly string[];
  /** Where the import before this one read from. */
  lastAddress?: string | undefined;
  /**
   * How many records of all earlier imports this household does not have, by their kind. Nobody can tell before the
   * first preview of a test when other tests have imported households of their own: then it is not compared.
   */
  gone?: Gone | undefined;
}

/** What an import knows of a conversion: 1 `from` = `factor` `to`; without a product for all of them. */
interface Conversion {
  product: string | undefined;
  from: string;
  to: string;
  factor: number;
}

/** What an import makes of a row of Grocy (FM-IMP-3). */
type ProductValues = KnownProduct & {
  description: string | undefined;
  active: boolean;
  consumeUnit: string | undefined;
  consumeLocation: string | undefined;
  quickConsumeAmount: number | undefined;
  /** In grams (FM-CT-2). */
  tareWeight: number | undefined;
  dueType: string;
  neverExpires: boolean;
  defaultDueDays: number | undefined;
  dueDaysAfterOpen: number | undefined;
  dueDaysAfterFreezing: number | undefined;
  dueDaysAfterThawing: number | undefined;
  /** Of one stock unit. */
  energyKcal: number | undefined;
  openedCountsAsMissing: boolean;
  moveOnOpen: boolean;
  freezable: boolean;
  checkStockInRecipes: boolean;
};

/** A product as `GET /products` gives it, as far as the import fills it in. */
export interface ImportedProduct extends NamedRecord,
  Pick<ProductValues, 'active' | 'dueType' | 'neverExpires' | 'openedCountsAsMissing' | 'moveOnOpen' | 'freezable'
    | 'checkStockInRecipes'>,
  Partial<Pick<ProductValues, 'description' | 'minStockAmount' | 'quickConsumeAmount' | 'tareWeight' | 'defaultDueDays'
    | 'dueDaysAfterOpen' | 'dueDaysAfterFreezing' | 'dueDaysAfterThawing'>> {
  stockUnit: NamedRecord;
  purchaseUnit?: NamedRecord;
  consumeUnit?: NamedRecord;
  productGroup?: NamedRecord;
  parentProduct?: NamedRecord;
  defaultLocation?: NamedRecord;
  consumeLocation?: NamedRecord;
  defaultStore?: NamedRecord;
  nutrition?: { refAmount: number; refUnit: NamedRecord; energyKcal?: number };
}

interface ImportedConversion {
  product?: NamedRecord;
  fromUnit: NamedRecord;
  toUnit: NamedRecord;
  factor: number;
}

const RECORDED = readTables(RECORDINGS);
/** In Grocy: never expires. */
const NEVER = -1;
const USE_BY = 2;
const DUE_DAYS = 'default_best_before_days';
const AFTER_FREEZING = '_after_freezing';
/** GrocMan stores amounts with 4 decimals. */
const AMOUNT_SCALE = 10_000;
/** Grocy keeps the descriptions of products as HTML; what is left of the recorded one (FM-IMP-3). */
const PLAIN_TEXTS = new Map([['<p>Zieht <b>8 Minuten</b>.</p><ul><li>Rand & Etikett aufheben</li></ul>',
  'Zieht 8 Minuten.\nRand & Etikett aufheben']]);
/** Columns GrocMan has nothing for, with what Grocy writes there by itself: anything else is said, once a column. */
const WITHOUT_COUNTERPART: Readonly<Record<string, (row: GrocyRow) => unknown>> = {
  qu_id_price: (row) => row['qu_id_purchase'], no_own_stock: () => 0, disable_open: () => 0,
  cumulate_min_stock_amount_of_sub_products: () => 0, hide_on_stock_overview: () => 0, quick_open_amount: () => 1,
  default_purchase_price_type: () => 1, default_stock_label_type: () => 0, auto_reprint_stock_label: () => 0 };
const GONE = 'GONE_IN_SOURCE';

/** A household the stand-in for Grocy serves (e2e/grocy): where it is, what it holds, what an import makes of it. */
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

  /** The name of a record; GrocMan takes it over without the white space around it. */
  nameOf(table: Table, id: unknown): string {
    return trimmed(this.entry(table, id));
  }

  names(table: Table): string[] {
    return this.rows(table).map(trimmed);
  }

  /** What 1 of the first unit is in the second one. */
  factorOf(from: string, to: string, product?: string): number {
    const found = this.conversions.find((one) => one.product === product && one.from === from && one.to === to);
    if (found === undefined) {
      throw new Error(`The household has no conversion from ${from} to ${to}`);
    }
    return found.factor;
  }

  /** What GrocMan has of a product after its import. */
  product(id: number): ProductValues {
    const row = this.entry('products', id);
    // A group that is gone in Grocy stays empty.
    const optional = (table: Table, column: string): string | undefined =>
      (this.has(table, row[column]) ? this.nameOf(table, row[column]) : undefined);
    const days = (moment: string): number | undefined => aboveZero(row[DUE_DAYS + moment]);
    return {
      name: trimmed(row),
      description: plainTextOf(row),
      active: row['active'] === 1,
      stockUnit: this.nameOf('quantity_units', row['qu_id_stock']),
      purchaseUnit: this.nameOf('quantity_units', row['qu_id_purchase']),
      consumeUnit: optional('quantity_units', 'qu_id_consume'),
      productGroup: optional('product_groups', 'product_group_id'),
      parentProduct: this.parentOf(row),
      defaultLocation: optional('locations', 'location_id'),
      consumeLocation: optional('locations', 'default_consume_location_id'),
      defaultStore: optional('shopping_locations', 'shopping_location_id'),
      minStockAmount: aboveZero(row['min_stock_amount']),
      quickConsumeAmount: aboveZero(row['quick_consume_amount']),
      tareWeight: this.tareOf(row),
      dueType: row['due_type'] === USE_BY ? 'USE_BY' : 'BEST_BEFORE',
      neverExpires: isNever(row) && !hasOtherDays(row),
      defaultDueDays: days(''),
      dueDaysAfterOpen: days('_after_open'),
      dueDaysAfterFreezing: days(AFTER_FREEZING),
      dueDaysAfterThawing: days('_after_thawing'),
      energyKcal: row['calories'] === null ? undefined : Number(row['calories']),
      openedCountsAsMissing: row['treat_opened_as_out_of_stock'] === 1,
      moveOnOpen: row['move_on_open'] === 1,
      freezable: row['should_not_be_frozen'] !== 1,
      checkStockInRecipes: row['not_check_stock_fulfillment_for_recipes'] !== 1,
    };
  }

  /** Products with a minimum stock, which GrocMan reports as below it until there is some (FM-N-1). */
  get productsWithMinimum(): ProductValues[] {
    return this.products.filter(({ minStockAmount }) => minStockAmount !== undefined);
  }

  /** What an import does with everything it reads, one entry for each kind of record in the order of the import. */
  counts(situation: Situation): Counts[] {
    const { behaviour, present, changed = [], recognised = [] } = situation;
    const known = behaviour === 'SKIP' ? 'skipped' : 'unchanged';
    const ofRecords = (table: Table) => this.names(table).map((name): Outcome => {
      if (table === 'products' && recognised.includes(name)) {
        return 'unchanged';
      }
      if (table === 'products' && changed.includes(name)) {
        return behaviour === 'SKIP' ? 'skipped' : 'updated';
      }
      if (table === 'quantity_units' && name === GRAM.name) {
        return 'unchanged'; // recognised: it is not from an import
      }
      return present[table].has(name) ? known : 'created';
    });
    const ofConversions = (areOfProducts: boolean) => this.conversions
      .filter(({ product }) => (product !== undefined) === areOfProducts)
      .map((conversion): Outcome => {
        if (isUnconfirmed(conversion)) {
          return 'skipped';
        }
        return present.conversions.has(pairOf(conversion)) ? known : 'created';
      });
    return [counted('UNIT', ofRecords('quantity_units')), counted('UNIT_CONVERSION', ofConversions(false)),
      counted('LOCATION', ofRecords('locations')), counted('STORE', ofRecords('shopping_locations')),
      counted('PRODUCT_GROUP', ofRecords('product_groups')), counted('PRODUCT', ofRecords('products')),
      counted('PRODUCT_CONVERSION', ofConversions(true))];
  }

  /** The preview says exactly what follows from the household and the situation, and nothing else. */
  expectPreview({ stages, hints }: { stages: readonly Stage[]; hints: readonly Hint[] }, situation: Situation,
    t: Translate): void {
    this.expectCounted(stages, situation);
    const { recognised = [] } = situation;
    const about = { PRODUCT: recognised.length, UNIT: this.names('quantity_units').includes(GRAM.name) ? 1 : 0 };
    expect(saidIn(hints, situation), 'the hints of the preview').toEqual([...this.said(situation, t),
      ...Object.entries(about).filter(([, number]) => number > 0)
        .map(([entity, number]) => messageOf('INFO', entity, 'RECOGNISED_COUNT', String(number)))].toSorted());
  }

  /** The run has done, and said, exactly what follows from the household and the situation it was started in. */
  expectRun({ stages }: { stages: readonly Stage[] }, messages: readonly Hint[], situation: Situation,
    t: Translate): void {
    this.expectCounted(stages, situation);
    const { recognised = [] } = situation;
    expect(saidIn(messages, situation), 'the messages of the run').toEqual([...this.said(situation, t),
      // Those a test creates before its import are in a unit of the test.
      ...recognised.map((name) => messageOf('INFO', 'PRODUCT', 'RECOGNISED_OTHER_UNIT', name)),
      ...this.names('quantity_units').filter((name) => name === GRAM.name)
        .map((name) => messageOf('INFO', 'UNIT', 'RECOGNISED', name))].toSorted());
  }

  /** Exactly the counts that follow, one for each kind of record, whatever stages they belong to. */
  private expectCounted(stages: readonly Stage[], situation: Situation): void {
    expect(stages.flatMap(({ counts }) => counts)).toEqual(this.counts(situation));
  }

  /** What an import says before it, as hints, and after it, as messages; what it has recognised, both say otherwise. */
  private said(situation: Situation, t: Translate): string[] {
    const { behaviour, present, recognised = [], lastAddress = this.address, gone = {} } = situation;
    const following = this.rows('products').filter((row) => !recognised.includes(trimmed(row))
      && (behaviour === 'UPDATE' || !present.products.has(trimmed(row)))
      && !(behaviour === 'SKIP' && (situation.changed ?? []).includes(trimmed(row))));
    const about = (code: string, applies: (row: GrocyRow) => boolean): string[] =>
      following.filter(applies).map((row) => messageOf('WARNING', 'PRODUCT', code, trimmed(row)));
    const names = following.map(trimmed);
    const opened = following.filter((row) => row['treat_opened_as_out_of_stock'] === 1).length;
    const dropped = Object.entries(WITHOUT_COUNTERPART).map(([column, byItself]) => ({ column,
      number: this.rows('products').filter((row) => row[column] !== byItself(row)).length }));
    return [
      ...about('REFERENCE_MISSING', (row) =>
        Number(row['product_group_id'] ?? 0) !== 0 && !this.has('product_groups', row['product_group_id'])),
      ...about('PARENT_FLATTENED', (row) => row['parent_product_id'] !== null
        && this.entry('products', row['parent_product_id'])['parent_product_id'] !== null),
      ...about('NEVER_EXPIRES_NOT_POSSIBLE', (row) => isNever(row) && hasOtherDays(row)),
      // Only after freezing: after opening and thawing, -1 is nothing in Grocy.
      ...about('DAYS_NEVER_NOT_POSSIBLE', (row) => row[DUE_DAYS + AFTER_FREEZING] === NEVER
        && !(isNever(row) && !hasOtherDays(row))),
      ...about('TARE_WITHOUT_WAY', (row) => hasTare(row) && this.tareOf(row) === undefined),
      ...about('NO_WAY_FROM_PURCHASE_UNIT', (row) =>
        this.factorFor(row, 'qu_id_purchase', this.nameOf('quantity_units', row['qu_id_stock'])) === undefined),
      ...this.conversions.filter((conversion) => isUnconfirmed(conversion)
        && names.includes(conversion.product ?? '')).map(({ product = '', from, to }) =>
        messageOf('INFO', 'PRODUCT_CONVERSION', 'CONVERSION_NOT_CONFIRMED', `${product}: ${from} → ${to}`)),
      ...(opened === 0 ? [] : [messageOf('INFO', 'PRODUCT', 'OPENED_COUNTS_AS_MISSING', String(opened))]),
      ...dropped.filter(({ number }) => number > 0).map(({ column, number }) => messageOf('INFO', 'PRODUCT',
        'FIELD_DROPPED', t(`server.import.droppedField.${column.toUpperCase()}`), String(number))),
      ...Object.entries(gone).filter(([, number]) => number > 0)
        .map(([entity, number]) => messageOf('INFO', entity, GONE, String(number))),
      ...(lastAddress === this.address ? []
        : [messageOf('WARNING', '', 'SOURCE_ADDRESS_CHANGED', this.address, lastAddress)]),
    ];
  }

  /** Everything an import takes over is in GrocMan as this household has it, each record once (FM-IMP-3). */
  async expectImported(api: Api): Promise<void> {
    await this.expectEachOnce(api);
    const names = this.names('products');
    const units = this.names('quantity_units');
    const imported = {
      units: (await api.getAll<NamedRecord & { namePlural: string; active: boolean; description?: string }>('/units'))
        .filter(({ name }) => units.includes(name))
        .map(({ name, namePlural, active, description }) => ({ name, namePlural, active, description })),
      conversions: (await conversionsIn(api)).filter(({ product, from, to }) => (product === undefined
        ? units.includes(from) && units.includes(to) : names.includes(product))),
      products: (await api.getAll<ImportedProduct>('/products')).filter(({ name }) => names.includes(name))
        .map(valuesOf),
    };
    const expected = {
      units: this.rows('quantity_units').map((row) => ({ name: trimmed(row), active: row['active'] === 1,
        // Asked for when Grocy has none; the proposal is the name.
        namePlural: String(row['name_plural'] ?? row['name']).trim(), description: plainTextOf(row) })),
      conversions: this.conversions.filter((conversion) => !isUnconfirmed(conversion)),
      products: this.products,
    };
    const byName = ({ name }: { name: string }): string => name;
    expect(sortedBy(byName, imported.units), 'units').toEqual(sortedBy(byName, expected.units));
    expect(sortedBy(pairOf, imported.conversions), 'conversions').toEqual(sortedBy(pairOf, expected.conversions));
    expect(sortedBy(byName, imported.products), 'products').toEqual(sortedBy(byName, expected.products));
  }

  /**
   * Every record of the household is there once, however many imports there were (FM-IMP-3). GrocMan allows a name only
   * once, so a second product would be called "… (2)": none has a name of the household with such a number behind it.
   */
  async expectEachOnce(api: Api): Promise<void> {
    for (const table of TABLES) {
      const names = this.names(table);
      const present = (await api.getAll<NamedRecord>(LISTS[table])).map(({ name }) => name)
        .filter((name) => names.includes(name) || names.includes(name.replace(/ \(\d+\)$/, '')));
      expect(present.toSorted(), LISTS[table]).toEqual(names.toSorted());
    }
  }

  private get products(): ProductValues[] {
    return this.rows('products').map(({ id }) => this.product(id));
  }

  /** Each pair of units once, in the direction Grocy has it first. */
  private get conversions(): Conversion[] {
    const pairs = new Map<string, Conversion>();
    for (const row of this.tables.get('quantity_unit_conversions') ?? []) {
      const conversion = {
        product: row['product_id'] === null ? undefined : this.nameOf('products', row['product_id']),
        from: this.nameOf('quantity_units', row['from_qu_id']), to: this.nameOf('quantity_units', row['to_qu_id']),
        factor: Number(row['factor']) };
      const pair = pairOf(conversion);
      pairs.set(pair, pairs.get(pair) ?? conversion);
    }
    return [...pairs.values()];
  }

  /** In Grocy a tare is in the stock unit, in GrocMan in grams; without a way there it stays empty (FM-CT-2). */
  private tareOf(row: GrocyRow): number | undefined {
    const factor = hasTare(row) ? this.factorFor(row, 'qu_id_stock', GRAM.name) : undefined;
    return factor === undefined ? undefined
      : Math.round(Number(row['tare_weight']) * factor * AMOUNT_SCALE) / AMOUNT_SCALE;
  }

  /**
   * What 1 of a unit of a product is in another one (FM-U-3): by a conversion of the product, else by one for all. No
   * household has a product that needs the way over a third unit, or that of its parent.
   */
  private factorFor(row: GrocyRow, column: 'qu_id_purchase' | 'qu_id_stock', to: string): number | undefined {
    const from = this.nameOf('quantity_units', row[column]);
    if (from === to) {
      return 1;
    }
    const usable = this.conversions.filter((conversion) => !isUnconfirmed(conversion));
    const found = [trimmed(row), undefined].map((product) =>
      usable.find((conversion) => pairOf(conversion) === pairOf({ product, from, to })))
      .find((conversion) => conversion !== undefined);
    return found === undefined || found.from === from ? found?.factor : 1 / found.factor;
  }

  private rows(table: Table): readonly GrocyRow[] {
    return this.tables.get(table) ?? [];
  }

  private has(table: Table, id: unknown): boolean {
    return this.rows(table).some((row) => row.id === id);
  }

  private entry(table: Table, id: unknown): GrocyRow {
    const found = this.rows(table).find((row) => row.id === id);
    if (found === undefined) {
      throw new Error(`The household has no row ${String(id)} in ${table}`);
    }
    return found;
  }

  /** GrocMan knows one level of parents (FM-P-2): the topmost one of Grocy. */
  private parentOf(row: GrocyRow): string | undefined {
    if (row['parent_product_id'] === null) {
      return undefined;
    }
    const above = this.entry('products', row['parent_product_id']);
    return this.parentOf(above) ?? trimmed(above);
  }
}

/** What GrocMan has right now. */
export async function presentIn(api: Api): Promise<Present> {
  const namesIn = async (table: Table): Promise<ReadonlySet<string>> =>
    new Set((await api.getAll<NamedRecord>(LISTS[table])).map(({ name }) => name));
  return { quantity_units: await namesIn('quantity_units'), locations: await namesIn('locations'),
    shopping_locations: await namesIn('shopping_locations'), product_groups: await namesIn('product_groups'),
    products: await namesIn('products'), conversions: new Set((await conversionsIn(api)).map(pairOf)) };
}

/** Everything an answer says, in the words of {@link messageOf}: nothing is left out but what nobody can tell. */
function saidIn(hints: readonly Hint[], { gone }: Situation): string[] {
  return hints.filter(({ code }) => code !== GONE || gone !== undefined)
    .map(({ level, entity = '', code, recordName, arguments: values }) =>
      messageOf(level, entity, code, ...(recordName === undefined ? values : [recordName]))).toSorted();
}

/** How many records of earlier imports the household of this answer does not have. */
export function goneIn(hints: readonly Hint[]): Gone {
  return Object.fromEntries(hints.filter(({ code }) => code === GONE)
    .map(({ entity = '', arguments: [number] }) => [entity, Number(number)]));
}

/** A product of the API in the words of {@link Household.product}. */
export function valuesOf(product: ImportedProduct): ProductValues {
  const { name, description, active, minStockAmount, quickConsumeAmount, tareWeight, dueType, neverExpires,
    defaultDueDays, dueDaysAfterOpen, dueDaysAfterFreezing, dueDaysAfterThawing,
    openedCountsAsMissing, moveOnOpen, freezable, checkStockInRecipes,
    nutrition } = product;
  // The energy says something only together with what it is for.
  const isOfStockUnit = nutrition?.refAmount === 1 && nutrition.refUnit.id === product.stockUnit.id;
  return { name, description, active, minStockAmount, quickConsumeAmount, tareWeight, dueType, neverExpires,
    defaultDueDays, dueDaysAfterOpen, dueDaysAfterFreezing, dueDaysAfterThawing,
    openedCountsAsMissing, moveOnOpen, freezable, checkStockInRecipes,
    stockUnit: product.stockUnit.name, purchaseUnit: product.purchaseUnit?.name, consumeUnit: product.consumeUnit?.name,
    productGroup: product.productGroup?.name, parentProduct: product.parentProduct?.name,
    defaultLocation: product.defaultLocation?.name, consumeLocation: product.consumeLocation?.name,
    defaultStore: product.defaultStore?.name, energyKcal: isOfStockUnit ? nutrition.energyKcal : undefined };
}

async function conversionsIn(api: Api): Promise<Conversion[]> {
  return (await api.getAll<ImportedConversion>('/unit-conversions')).map(({ product, fromUnit, toUnit, factor }) =>
    ({ product: product?.name, from: fromUnit.name, to: toUnit.name, factor }));
}

/** The same for both directions. */
function pairOf({ product = '', from, to }: Omit<Conversion, 'factor'>): string {
  return JSON.stringify([product, ...[from, to].toSorted()]);
}

/** With factor 1, which Grocy adds by itself: left out until somebody confirms it (FM-IMP-3). */
function isUnconfirmed({ factor }: Conversion): boolean {
  return factor === 1;
}

function counted(entity: string, outcomes: readonly Outcome[]): Counts {
  const of = (outcome: Outcome): number => outcomes.filter((one) => one === outcome).length;
  return { entity, read: outcomes.length, created: of('created'), updated: of('updated'), unchanged: of('unchanged'),
    skipped: of('skipped'), failed: 0 };
}

/** @param about the record, or what the message names when it is about none */
function messageOf(level: string, entity: string, code: string, ...about: string[]): string {
  return [level, entity, code, ...about].join(' | ');
}

function plainTextOf(row: GrocyRow): string | undefined {
  const { description } = row;
  const sent = typeof description === 'string' ? description.trim() : '';
  const plain = PLAIN_TEXTS.get(sent) ?? sent;
  if (plain.includes('<')) {
    throw new Error(`Nobody has said what is left of ${sent} without HTML`);
  }
  return plain === '' ? undefined : plain;
}

function hasTare(row: GrocyRow): boolean {
  return row['enable_tare_weight_handling'] === 1;
}

function isNever(row: GrocyRow): boolean {
  return row[DUE_DAYS] === NEVER;
}

function hasOtherDays(row: GrocyRow): boolean {
  return ['_after_open', AFTER_FREEZING, '_after_thawing'].some((moment) => Number(row[DUE_DAYS + moment]) > 0);
}

/** In Grocy 0 says that nothing is set. */
function aboveZero(value: unknown): number | undefined {
  const number = Number(value);
  return number > 0 ? number : undefined;
}

function trimmed(row: GrocyRow): string {
  return String(row['name']).trim();
}

function sortedBy<T>(key: (entry: T) => string, entries: readonly T[]): T[] {
  return entries.toSorted((one, other) => (key(one) < key(other) ? -1 : 1));
}
