import { expect } from '@playwright/test';
import { GRAM, hasPictures, householdAt, ownRecords, pathOf, tablesOf, type State } from '../grocy/household.ts';
import { readIndex, readTables, RECORDINGS, type GrocyRow, type Tables } from '../grocy/recordings.ts';
import { PORT } from '../grocy/server.ts';
import type { Api } from './api';
import { importedStock, planStock, roundedPrice, stockAfterwards, type SourceStock, type StockSituation }
  from './importedStock';
import type { NamedRecord } from './masterData';
import type { KnownProduct } from './productPage';
import type { Translate } from './texts';

export { ownRecords };

export type Behaviour = 'UPDATE' | 'SKIP';
export type ImportScope = 'MASTER_DATA' | 'STOCK' | 'PICTURES';
/** A preview does not know everything a run finds out, and counts some of what a run names. */
type Moment = 'preview' | 'run';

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
  /** Not in a preview. */
  status?: string;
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

/** What GrocMan has: the names in its lists, its conversions by {@link pairOf}, and the products with a picture. */
export type Present = Record<Table | 'conversions' | 'pictures', ReadonlySet<string>>;

/** What an import of the master data keeps the numbers of Grocy for, in the order of the import. */
const MAPPED = ['UNIT', 'UNIT_CONVERSION', 'LOCATION', 'STORE', 'PRODUCT_GROUP', 'PRODUCT', 'PRODUCT_CONVERSION',
  'BARCODE'] as const;
type Mapped = (typeof MAPPED)[number];
/** The stage each of them belongs to. */
const STAGES: Readonly<Record<Mapped, string>> = { UNIT: 'BASIC_MASTER_DATA', UNIT_CONVERSION: 'BASIC_MASTER_DATA',
  LOCATION: 'BASIC_MASTER_DATA', STORE: 'BASIC_MASTER_DATA', PRODUCT_GROUP: 'BASIC_MASTER_DATA', PRODUCT: 'PRODUCTS',
  PRODUCT_CONVERSION: 'PRODUCTS', BARCODE: 'BARCODES' };
/** The records of earlier imports, each by what no other household has in common with it unless it is the same one. */
export type Origins = Readonly<Record<Mapped, ReadonlySet<string>>>;

/** An import that has ended: where it read, and which of its stages were completed. */
export interface EndedImport {
  sourceAddress: string;
  stages: readonly string[];
}

/** Where the records known so far came from (D84 r, s). */
export interface LastOrigins {
  address: string;
  /** Records of two addresses were saved, and no import of the master data was completed since. */
  areMixed: boolean;
}

/** What an import finds in GrocMan, from which follows what it does with each record of a household. */
export interface Situation {
  behaviour: Behaviour;
  present: Present;
  /** Products of an earlier import that are otherwise in Grocy now, by the name they have there. */
  changed?: readonly string[];
  /** Products GrocMan had before any import: found by their name and left as they are (FM-IMP-1), with their unit. */
  recognised?: readonly { name: string; unit: string }[];
  /** `undefined` before the first import. */
  lastOrigins: LastOrigins | undefined;
  /** What earlier imports have brought. */
  origins: Origins;
  /** Without it only the master data. */
  scopes?: readonly ImportScope[];
  stock: StockSituation;
  /** Products whose picture the user has set. */
  picturesOfUser?: readonly string[];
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
  pictureFileId?: number;
  nutrition?: { refAmount: number; refUnit: NamedRecord; energyKcal?: number };
}

interface StoredBarcode {
  barcode: string;
  amount?: number;
  unit?: NamedRecord;
  store?: NamedRecord;
  lastPrice?: number;
  note?: string;
}

interface ImportedConversion {
  /** That of a barcode follows from its content (D40): it is looked at with the barcode. */
  scope: 'GLOBAL' | 'PRODUCT' | 'BARCODE';
  product?: NamedRecord;
  fromUnit: NamedRecord;
  toUnit: NamedRecord;
  factor: number;
}

const SERVER = `http://grocy:${PORT}`;
const PICTURE_REQUEST = /^\/api\/files\/productpictures\/(.+)$/;
const RECORDED = readTables(RECORDINGS);
/** In Grocy: never expires. */
const NEVER = -1;
/** In Grocy: this stock never expires. */
const NEVER_DATE = '2999-12-31';
/** The codes that are the same with and without zeros before them (FM-P-4). */
const ARTICLE_NUMBER = /^\d{12,14}$/;
const ARTICLE_NUMBER_LENGTH = 14;
const NOT_IN_A_BARCODE = /[/\\;%]/;
const MAX_BARCODE_LENGTH = 64;
/** The kinds of unit of the households that are a measure and no package (D40), by their number. */
const MEASURES: ReadonlySet<unknown> = new Set([4, 5, 6, 7, 15]);
const USE_BY = 2;
const DUE_DAYS = 'default_best_before_days';
const AFTER_FREEZING = '_after_freezing';
/** GrocMan stores amounts with 4 decimals. */
const AMOUNT_SCALE = 10_000;
const FACTOR_DECIMALS = 6;
/** Grocy keeps the descriptions of products as HTML; what is left of the recorded one (FM-IMP-3). */
const PLAIN_TEXTS = new Map([['<p>Zieht <b>8 Minuten</b>.</p><ul><li>Rand & Etikett aufheben</li></ul>',
  'Zieht 8 Minuten.\nRand & Etikett aufheben']]);
/** Columns GrocMan has nothing for, with what Grocy writes there by itself: anything else is said, once a column. */
const WITHOUT_COUNTERPART: Readonly<Record<string, (row: GrocyRow) => unknown>> = {
  qu_id_price: (row) => row['qu_id_purchase'], no_own_stock: () => 0, disable_open: () => 0,
  cumulate_min_stock_amount_of_sub_products: () => 0, hide_on_stock_overview: () => 0, quick_open_amount: () => 1,
  default_purchase_price_type: () => 1, default_stock_label_type: () => 0, auto_reprint_stock_label: () => 0 };
/** What the stand-in has a picture for. */
const PICTURES = new Set(readIndex(RECORDINGS).filter(({ status }) => status === 200)
  .map(({ request }) => PICTURE_REQUEST.exec(request)?.[1])
  .map((name) => (name === undefined ? '' : Buffer.from(name, 'base64').toString())));

/** What an import makes of a barcode of Grocy. */
interface ImportedBarcode {
  id: number;
  product: string;
  code: string;
  /** What stands in the way; without that it is imported. */
  leftOut?: { code: string; arguments: string[] };
  /** What one package holds; none if Grocy does not say it, or contradicts itself. */
  contents: { amount: number; unit: string }[];
  contradiction?: string[];
  store: string | undefined;
  note: string | undefined;
}

/** A household the stand-in for Grocy serves (e2e/grocy): where it is, what it holds, what an import makes of it. */
export class Household {
  readonly address: string;

  private constructor(path: string, private readonly tables: Tables, readonly mark?: string,
    private readonly state: State = 'first') {
    this.address = SERVER + path;
  }

  static readonly recorded = new Household('', RECORDED);

  /** The recorded household with a few records of the test's own beside it (`ownRecords`). */
  static of(mark: string, state: State = 'first'): Household {
    return new Household(pathOf(mark, state), tablesOf(RECORDED, mark, state), mark, state);
  }

  /** The household at an address, such as that of an earlier import. */
  static at(address: string): Household {
    const found = address.startsWith(SERVER) ? householdAt(address.slice(SERVER.length)) : undefined;
    if (found === undefined) {
      throw new Error(`The stand-in has no household at ${address}`);
    }
    return found === 'recorded' ? Household.recorded : Household.of(found.mark, found.state);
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
  counts(situation: Situation, moment: Moment): Counts[] {
    const { behaviour, present, origins, changed = [], recognised = [], scopes = ['MASTER_DATA'] } = situation;
    const known = behaviour === 'SKIP' ? 'skipped' : 'unchanged';
    const ofRecords = (table: Table) => this.names(table).map((name): Outcome => {
      if (table === 'products' && recognised.some((own) => own.name === name)) {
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
    const ofBarcodes = this.barcodes.map(({ id, leftOut }): Outcome =>
      (leftOut !== undefined ? 'skipped' : origins.BARCODE.has(String(id)) ? known : 'created'));
    const ofPictures = this.pictures.map(({ product, isThere }): Outcome =>
      (this.isOfUser(product, situation) ? 'skipped' : present.pictures.has(product) ? 'unchanged'
        : isThere || moment === 'preview' ? 'created' : 'skipped'));
    return [
      ...(!scopes.includes('MASTER_DATA') ? []
        : [counted('UNIT', ofRecords('quantity_units')), counted('UNIT_CONVERSION', ofConversions(false)),
          counted('LOCATION', ofRecords('locations')), counted('STORE', ofRecords('shopping_locations')),
          counted('PRODUCT_GROUP', ofRecords('product_groups')), counted('PRODUCT', ofRecords('products')),
          counted('PRODUCT_CONVERSION', ofConversions(true)), counted('BARCODE', ofBarcodes)]),
      // An entry that is closed is no row that was read.
      ...(!scopes.includes('STOCK') ? []
        : [{ ...counted('STOCK_ENTRY', this.plannedStock(situation, moment).outcomes), read: this.stock.length }]),
      ...(!scopes.includes('PICTURES') ? [] : [counted('PICTURE', ofPictures)]),
    ];
  }

  /** The preview says exactly what follows from the household and the situation, and nothing else. */
  expectPreview({ stages, hints }: { stages: readonly Stage[]; hints: readonly Hint[] }, situation: Situation,
    t: Translate): void {
    this.expectAnswer({ stages, hints }, situation, 'preview', t);
  }

  /** The run has done, and said, exactly what follows from the household and the situation it was started in. */
  expectRun({ stages }: { stages: readonly Stage[] }, messages: readonly Hint[], situation: Situation,
    t: Translate): void {
    this.expectAnswer({ stages, hints: messages }, situation, 'run', t);
  }

  /** The counts for each kind of record, whatever stages they belong to, and everything that is said, word for word. */
  private expectAnswer({ stages, hints }: { stages: readonly Stage[]; hints: readonly Hint[] }, situation: Situation,
    moment: Moment, t: Translate): void {
    expect(stages.flatMap(({ counts }) => counts), `the counts of the ${moment}`)
      .toEqual(this.counts(situation, moment));
    expect(hints.map(({ level, entity = '', code, recordName, arguments: values }) =>
      messageOf(level, entity, code, ...(recordName === undefined ? [] : [recordName]), ...values)).toSorted(),
    `what the ${moment} says`).toEqual(this.said(situation, moment, t).toSorted());
  }

  /** What an import says, before it as hints and after it as messages. */
  private said(situation: Situation, moment: Moment, t: Translate): string[] {
    const { scopes = ['MASTER_DATA'], lastOrigins } = situation;
    const stock = scopes.includes('STOCK') ? this.plannedStock(situation, moment).said : [];
    return [
      ...(scopes.includes('MASTER_DATA') ? this.saidOfMasterData(situation, moment, t) : []),
      ...stock.map(({ level, entity, code, about }) => messageOf(level, entity, code, ...about)),
      ...(scopes.includes('PICTURES') ? this.saidOfPictures(situation, moment) : []),
      ...(lastOrigins === undefined ? [] : lastOrigins.areMixed
        ? [messageOf('WARNING', '', 'SOURCE_ADDRESSES_MIXED', lastOrigins.address)]
        : lastOrigins.address === this.address ? []
          : [messageOf('WARNING', '', 'SOURCE_ADDRESS_CHANGED', this.address, lastOrigins.address)]),
    ];
  }

  private saidOfMasterData(situation: Situation, moment: Moment, t: Translate): string[] {
    const { behaviour, present, recognised = [] } = situation;
    const following = this.rows('products').filter((row) => !recognised.some(({ name }) => name === trimmed(row))
      && (behaviour === 'UPDATE' || !present.products.has(trimmed(row)))
      && !(behaviour === 'SKIP' && (situation.changed ?? []).includes(trimmed(row))));
    const about = (code: string, applies: (row: GrocyRow) => boolean, words: (row: GrocyRow) => string[] = () => []):
      string[] => following.filter(applies).map((row) =>
      messageOf('WARNING', 'PRODUCT', code, trimmed(row), ...words(row)));
    const field = (name: string): string => t(`server.import.productField.${name}`);
    const unitOf = (row: GrocyRow, column: string): string => this.nameOf('quantity_units', row[column]);
    const names = following.map(trimmed);
    const opened = following.filter((row) => row['treat_opened_as_out_of_stock'] === 1).length;
    const dropped = Object.entries(WITHOUT_COUNTERPART).map(([column, byItself]) => ({ column,
      number: this.rows('products').filter((row) => row[column] !== byItself(row)).length }));
    return [
      ...about('REFERENCE_MISSING', (row) => Number(row['product_group_id'] ?? 0) !== 0
        && !this.has('product_groups', row['product_group_id']),
      (row) => [field('GROUP'), String(row['product_group_id'])]),
      ...about('PARENT_FLATTENED', (row) => row['parent_product_id'] !== null
        && this.entry('products', row['parent_product_id'])['parent_product_id'] !== null,
      (row) => [this.nameOf('products', row['parent_product_id']), this.parentOf(row) ?? '']),
      ...about('NEVER_EXPIRES_NOT_POSSIBLE', (row) => isNever(row) && hasOtherDays(row)),
      // Only after freezing: after opening and thawing, -1 is nothing in Grocy.
      ...about('DAYS_NEVER_NOT_POSSIBLE', (row) => row[DUE_DAYS + AFTER_FREEZING] === NEVER
        && !(isNever(row) && !hasOtherDays(row)), () => [field('DAYS_AFTER_FREEZING')]),
      ...about('TARE_WITHOUT_WAY', (row) => hasTare(row) && this.tareOf(row) === undefined,
        (row) => [String(row['tare_weight']), unitOf(row, 'qu_id_stock')]),
      ...about('NO_WAY_FROM_PURCHASE_UNIT', (row) =>
        this.factorFor(row, row['qu_id_purchase'], unitOf(row, 'qu_id_stock')) === undefined,
      (row) => [unitOf(row, 'qu_id_purchase'), unitOf(row, 'qu_id_stock')]),
      ...this.conversions.filter((conversion) => isUnconfirmed(conversion)
        && names.includes(conversion.product ?? '')).map(({ product = '', from, to }) =>
        messageOf('INFO', 'PRODUCT_CONVERSION', 'CONVERSION_NOT_CONFIRMED', `${product}: ${from} → ${to}`)),
      ...(opened === 0 ? [] : [messageOf('INFO', 'PRODUCT', 'OPENED_COUNTS_AS_MISSING', String(opened))]),
      ...dropped.filter(({ number }) => number > 0).map(({ column, number }) => messageOf('INFO', 'PRODUCT',
        'FIELD_DROPPED', t(`server.import.droppedField.${column.toUpperCase()}`), String(number))),
      ...this.saidOfRecognised(situation, moment),
      ...this.saidOfBarcodes(situation, moment, t),
      ...MAPPED.map((entity) => ({ entity, number: this.goneOf(entity, situation.origins) }))
        .filter(({ number }) => number > 0)
        .map(({ entity, number }) => messageOf('INFO', entity, 'GONE_IN_SOURCE', String(number))),
    ];
  }

  /** What was in GrocMan before any import (FM-IMP-1): a preview counts it, a run names it. */
  private saidOfRecognised({ recognised = [] }: Situation, moment: Moment): string[] {
    const units = this.names('quantity_units').filter((name) => name === GRAM.name);
    if (moment === 'preview') {
      return [['PRODUCT', recognised.length], ['UNIT', units.length]].filter(([, number]) => number !== 0)
        .map(([entity, number]) => messageOf('INFO', String(entity), 'RECOGNISED_COUNT', String(number)));
    }
    return [...units.map((name) => messageOf('INFO', 'UNIT', 'RECOGNISED', name, name)),
      // Those a test creates before its import are in a unit of the test.
      ...recognised.map(({ name, unit }) => messageOf('INFO', 'PRODUCT', 'RECOGNISED_OTHER_UNIT', name, name, unit,
        this.unitOfProduct(name)))];
  }

  private saidOfBarcodes({ behaviour, origins }: Situation, moment: Moment, t: Translate): string[] {
    const said = (code: string, { product, code: barcode }: ImportedBarcode, words: readonly string[]): string =>
      messageOf('WARNING', 'BARCODE', code, `${product}: ${barcode}`, ...words);
    const contradicting = this.barcodes.filter(({ id, contradiction }) => contradiction !== undefined
      && (behaviour === 'UPDATE' || !origins.BARCODE.has(String(id))));
    const priced = this.rows('product_barcodes').filter((row) => Number(row['last_price']) > 0).length;
    return [
      ...this.barcodes.flatMap((barcode) => (barcode.leftOut === undefined ? []
        : [said(barcode.leftOut.code, barcode, barcode.leftOut.arguments.map((word) =>
          (word.startsWith('server.') ? t(word, [MAX_BARCODE_LENGTH]) : word)))])),
      ...(moment === 'run' ? contradicting.map((barcode) =>
        said('BARCODE_CONTENT_DIFFERS', barcode, barcode.contradiction ?? []))
        : contradicting.length === 0 ? []
          : [messageOf('WARNING', 'BARCODE', 'BARCODE_CONTENT_DIFFERS_COUNT', String(contradicting.length))]),
      messageOf('INFO', 'BARCODE', 'BARCODE_PRICES_LEFT_OUT', String(priced)),
    ];
  }

  private saidOfPictures(situation: Situation, moment: Moment): string[] {
    const { pictures } = this;
    return [
      ...(moment === 'run' || pictures.length === 0 ? [] : [messageOf('INFO', 'PICTURE', 'PICTURES_CHECKED_LATER')]),
      ...pictures.filter(({ product }) => this.isOfUser(product, situation))
        .map(({ product }) => messageOf('INFO', 'PICTURE', 'PICTURE_OF_USER', product)),
      ...pictures.filter(({ product, isThere }) => moment === 'run' && !isThere
        && !situation.present.pictures.has(product))
        .map(({ product }) => messageOf('WARNING', 'PICTURE', 'PICTURE_NOT_FOUND', product)),
    ];
  }

  private isOfUser(product: string, { picturesOfUser = [] }: Situation): boolean {
    return picturesOfUser.includes(product);
  }

  /**
   * How many records of all earlier imports this household does not have. It follows from the households they read and
   * not from what an answer says, so an answer that counts wrong is noticed however often a stack was used.
   */
  private goneOf(entity: Mapped, origins: Origins): number {
    const present = this.mapped(entity);
    return [...origins[entity]].filter((record) => !present.has(record)).length;
  }

  /** The records whose numbers an import keeps: not what it leaves out. */
  private mapped(entity: Mapped): ReadonlySet<string> {
    const numbers = (table: Table): string[] => this.rows(table).map(({ id }) => String(id));
    const pairs = (areOfProducts: boolean): string[] => this.conversions
      .filter((conversion) => (conversion.product !== undefined) === areOfProducts && !isUnconfirmed(conversion))
      .map(pairOf);
    const of: Readonly<Record<Mapped, () => string[]>> = {
      UNIT: () => numbers('quantity_units'), UNIT_CONVERSION: () => pairs(false),
      LOCATION: () => numbers('locations'), STORE: () => numbers('shopping_locations'),
      PRODUCT_GROUP: () => numbers('product_groups'), PRODUCT: () => numbers('products'),
      PRODUCT_CONVERSION: () => pairs(true),
      BARCODE: () => this.barcodes.filter(({ leftOut }) => leftOut === undefined).map(({ id }) => String(id)),
    };
    return new Set(of[entity]());
  }

  /** What these imports have brought together. */
  static originsOf(imports: readonly EndedImport[]): Origins {
    // Every household is looked at once, however often it was imported.
    const read = new Map(imports.map((ended) => [JSON.stringify([ended.sourceAddress, ended.stages]), ended]));
    const households = [...read.values()].map(({ sourceAddress, stages }) =>
      ({ household: Household.at(sourceAddress), stages }));
    return Object.fromEntries(MAPPED.map((entity) => [entity, new Set(households
      .filter(({ stages }) => stages.includes(STAGES[entity]))
      .flatMap(({ household }) => [...household.mapped(entity)]))])) as unknown as Origins;
  }

  /** The stock in GrocMan is what this household has, apart from the entries named (FM-IMP-3, D86). */
  async expectStock(api: Api, apart: readonly number[] = []): Promise<void> {
    const leaving = (stock: ReadonlyMap<number, unknown>): [number, unknown][] =>
      [...stock].filter(([id]) => !apart.includes(id)).toSorted(([one], [other]) => one - other);
    expect(leaving(await importedStock(api)), 'the imported stock').toEqual(leaving(stockAfterwards(this.stock)));
  }

  private plannedStock({ behaviour, stock }: Situation, moment: Moment): ReturnType<typeof planStock> {
    if (behaviour === 'SKIP') {
      throw new Error('Nobody has said what an import that only adds does with the stock');
    }
    return planStock(this.stock, stock, moment);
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
    await this.expectBarcodes(api);
  }

  /** FM-P-4: the products have the barcodes of the household and no other, and none has the price of Grocy (D62). */
  async expectBarcodes(api: Api): Promise<void> {
    const products = (await api.getAll<NamedRecord>('/products'))
      .filter(({ name }) => this.barcodes.some(({ product }) => product === name));
    const stored = await Promise.all(products.map(async ({ id, name }) =>
      (await api.getAll<StoredBarcode>(`/products/${id}/barcodes`)).map(({ barcode, amount, unit, store, note,
        lastPrice }) => ({ product: name, code: barcode, store: store?.name, note, lastPrice,
        contents: amount === undefined || unit === undefined ? [] : [{ amount, unit: unit.name }] }))));
    const expected = this.barcodes.filter(({ leftOut }) => leftOut === undefined)
      .map(({ product, code, store, note, contents }) =>
        ({ product, code, store, note, lastPrice: undefined, contents }));
    const byCode = ({ code }: { code: string }): string => code;
    expect(sortedBy(byCode, stored.flat()), 'barcodes').toEqual(sortedBy(byCode, expected));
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

  /** A barcode of the household by its number in Grocy. */
  barcode(id: number): ImportedBarcode {
    const found = this.barcodes.find((barcode) => barcode.id === id);
    if (found === undefined) {
      throw new Error(`The household has no barcode ${id}`);
    }
    return found;
  }

  get barcodes(): ImportedBarcode[] {
    const known = new Map<string, ImportedBarcode>();
    return this.rows('product_barcodes').map((row): ImportedBarcode => {
      const product = this.entry('products', row['product_id']);
      const code = String(row['barcode']).replaceAll(/\s/g, '');
      const { contents, contradiction } = this.contentOf(row, product);
      const key = ARTICLE_NUMBER.test(code) ? code.padStart(ARTICLE_NUMBER_LENGTH, '0') : code.toUpperCase();
      const same = known.get(key);
      const leftOut = NOT_IN_A_BARCODE.test(code)
        ? { code: 'BARCODE_NOT_USABLE', arguments: ['server.validation.BARCODE_INVALID'] }
        : same === undefined ? undefined
          : { code: 'BARCODE_REPEATED', arguments: [same.code, String(same.id), same.product] };
      const barcode = { id: row.id, product: trimmed(product), code, contents,
        store: this.has('shopping_locations', row['shopping_location_id'])
          ? this.nameOf('shopping_locations', row['shopping_location_id']) : undefined,
        note: textIn(row, 'note'),
        ...(leftOut === undefined ? {} : { leftOut }),
        ...(contradiction === undefined || leftOut !== undefined ? {} : { contradiction }) };
      if (leftOut === undefined) {
        known.set(key, barcode);
      }
      return barcode;
    });
  }

  /** D40: a content that is not that of one purchase unit of the product is left out. */
  private contentOf(row: GrocyRow, product: GrocyRow): Pick<ImportedBarcode, 'contents' | 'contradiction'> {
    if (row['amount'] === null) {
      return { contents: [] };
    }
    const amount = Number(row['amount']);
    const unit = this.nameOf('quantity_units', row['qu_id']);
    const packageUnit = this.nameOf('quantity_units', product['qu_id_purchase']);
    const stockUnit = this.nameOf('quantity_units', product['qu_id_stock']);
    const [ofPackage, ofUnit] = [product['qu_id_purchase'], row['qu_id']]
      .map((from) => this.factorFor(product, from, stockUnit));
    if (unit === packageUnit || MEASURES.has(product['qu_id_purchase']) || ofPackage === undefined
      || ofUnit === undefined || ofPackage === amount * ofUnit) {
      return { contents: [{ amount, unit }] };
    }
    return { contents: [], contradiction: [String(amount), unit, packageUnit, String(ofPackage / ofUnit)] };
  }

  get stock(): SourceStock[] {
    return this.rows('stock').map((row): SourceStock => {
      const product = this.entry('products', row['product_id']);
      const isMissing = !this.has('locations', row['location_id']);
      const price = Number(row['price'] ?? 0);
      const text = (column: string): string | undefined => textIn(row, column);
      const dueDate = text('best_before_date');
      return { id: row.id, purchase: String(row['stock_id']),
        unit: this.nameOf('quantity_units', product['qu_id_stock']),
        ...(typeof row['amount'] === 'number' ? {} : { unreadable: String(row['amount']) }),
        ...(isMissing ? { missingLocation: Number(row['location_id']) } : {}), price,
        isStoreMissing: row['shopping_location_id'] !== null
          && !this.has('shopping_locations', row['shopping_location_id']),
        isPriceZero: row['price'] === 0,
        values: { product: trimmed(product), amount: Number(row['amount']),
          location: this.nameOf('locations', isMissing ? product['location_id'] : row['location_id']),
          dueDate: dueDate === NEVER_DATE ? undefined : dueDate, opened: row['open'] === 1,
          openedOn: text('opened_date'), purchasedOn: text('purchased_date'),
          pricePerUnit: price === 0 ? undefined : roundedPrice(price),
          store: this.has('shopping_locations', row['shopping_location_id'])
            ? this.nameOf('shopping_locations', row['shopping_location_id']) : undefined, note: text('note') } };
    });
  }

  /** The products with a picture in Grocy, and whether its file is there. */
  private get pictures(): { product: string; isThere: boolean }[] {
    return this.rows('products').filter((row) => (row['picture_file_name'] ?? '') !== '').map((row) => ({
      product: trimmed(row), isThere: hasPictures(this.state) && PICTURES.has(String(row['picture_file_name'])) }));
  }

  private unitOfProduct(name: string): string {
    return this.product(this.rows('products').find((row) => trimmed(row) === name)?.id ?? 0).stockUnit;
  }

  private get products(): ProductValues[] {
    return this.rows('products').map(({ id }) => this.product(id));
  }

  /** Each pair of units once: of the rows of Grocy the first one whose factor GrocMan can keep as it is (D84 g). */
  private get conversions(): Conversion[] {
    const pairs = new Map<string, Conversion[]>();
    for (const row of this.tables.get('quantity_unit_conversions') ?? []) {
      const conversion = {
        product: row['product_id'] === null ? undefined : this.nameOf('products', row['product_id']),
        from: this.nameOf('quantity_units', row['from_qu_id']), to: this.nameOf('quantity_units', row['to_qu_id']),
        factor: Number(row['factor']) };
      const pair = pairOf(conversion);
      pairs.set(pair, [...pairs.get(pair) ?? [], conversion]);
    }
    return [...pairs].map(([pair, rows]) => {
      const taken = rows.find(({ factor }) => roundedFactor(factor) === factor);
      if (taken === undefined || !rows.every((row) => isTheSame(taken, row))) {
        throw new Error(`Nobody has said what an import makes of factors that are rounded or contradict: ${pair}`);
      }
      return taken;
    });
  }

  /** In Grocy a tare is in the stock unit, in GrocMan in grams; without a way there only 0 is known (FM-CT-2). */
  private tareOf(row: GrocyRow): number | undefined {
    if (hasTare(row) && Number(row['tare_weight']) === 0) {
      return 0;
    }
    const factor = hasTare(row) ? this.factorFor(row, row['qu_id_stock'], GRAM.name) : undefined;
    return factor === undefined ? undefined
      : Math.round(Number(row['tare_weight']) * factor * AMOUNT_SCALE) / AMOUNT_SCALE;
  }

  /**
   * What 1 of a unit of a product is in another one (FM-U-3): by a conversion of the product, else by one for all.
   * GrocMan also knows ways over a third unit and those of the parent; where one could count, nothing is claimed here.
   */
  private factorFor(row: GrocyRow, unit: unknown, to: string): number | undefined {
    const from = this.nameOf('quantity_units', unit);
    if (from === to) {
      return 1;
    }
    const usable = this.conversions.filter((conversion) => !isUnconfirmed(conversion));
    const found = [trimmed(row), undefined].map((product) =>
      usable.find((conversion) => pairOf(conversion) === pairOf({ product, from, to })))
      .find((conversion) => conversion !== undefined);
    if (found?.product === undefined && isWay(usable.filter((conversion) => conversion !== found
      && [trimmed(row), this.parentOf(row), undefined].includes(conversion.product)), from, to)) {
      throw new Error(`Nobody has said what 1 ${from} of "${trimmed(row)}" is in ${to}: other units lead there`);
    }
    return found === undefined || found.from === from ? found?.factor : 1 / found.factor;
  }

  private rows(table: Table | 'product_barcodes' | 'stock'): readonly GrocyRow[] {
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

/** The record of this name in a list of the API. */
export async function named<T extends NamedRecord = NamedRecord>(api: Api, list: string, name: string): Promise<T> {
  const found = (await api.getAll<T>(list)).find((record) => record.name === name);
  if (found === undefined) {
    throw new Error(`GrocMan has no "${name}" in ${list}`);
  }
  return found;
}

/** What GrocMan has right now. */
export async function presentIn(api: Api): Promise<Present> {
  const namesIn = async (table: Table): Promise<ReadonlySet<string>> =>
    new Set((await api.getAll<NamedRecord>(LISTS[table])).map(({ name }) => name));
  return { quantity_units: await namesIn('quantity_units'), locations: await namesIn('locations'),
    shopping_locations: await namesIn('shopping_locations'), product_groups: await namesIn('product_groups'),
    products: await namesIn('products'), conversions: new Set((await conversionsIn(api)).map(pairOf)),
    pictures: new Set((await api.getAll<ImportedProduct>('/products'))
      .filter(({ pictureFileId }) => pictureFileId !== undefined).map(({ name }) => name)) };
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
  return (await api.getAll<ImportedConversion>('/unit-conversions')).filter(({ scope }) => scope !== 'BARCODE')
    .map(({ product, fromUnit, toUnit, factor }) =>
      ({ product: product?.name, from: fromUnit.name, to: toUnit.name, factor }));
}

/** The same for both directions. */
function pairOf({ product = '', from, to }: Omit<Conversion, 'factor'>): string {
  return JSON.stringify([product, ...[from, to].toSorted()]);
}

/** GrocMan keeps 6 decimals of a factor. */
function roundedFactor(factor: number): number {
  return Number(factor.toFixed(FACTOR_DECIMALS));
}

/** Whether two rows about the same units say the same, in whatever direction, apart from what is rounded. */
function isTheSame(one: Conversion, other: Conversion): boolean {
  return one.from === other.from ? roundedFactor(one.factor) === roundedFactor(other.factor)
    : roundedFactor(1 / one.factor) === roundedFactor(other.factor)
      || roundedFactor(1 / other.factor) === roundedFactor(one.factor);
}

/** Whether these conversions lead from one unit to another, over however many. */
function isWay(conversions: readonly Conversion[], from: string, to: string): boolean {
  const reached = new Set([from]);
  // A set also goes through what is added meanwhile.
  for (const unit of reached) {
    conversions.filter((conversion) => conversion.from === unit || conversion.to === unit)
      .forEach((conversion) => reached.add(conversion.from).add(conversion.to));
  }
  return reached.has(to);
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

function textIn(row: GrocyRow, column: string): string | undefined {
  const value = row[column];
  return typeof value === 'string' ? value : undefined;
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
