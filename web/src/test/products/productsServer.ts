import type {
  NutritionRequest, NutritionResponse, ProductCreateRequest, ProductResponse, ProductUpdateRequest, SettingResponse,
  UnitRef,
} from '@/api';
import { dateIn, plainDecimal } from '@/shared/format';
import { comparisonKey } from '@/shared/list';
import { FakeServer, jsonResponse } from '@/test/fakeServer';
import { installKeysServer, shippedKeys, type KeysState } from '@/test/keys/keysServer';
import { household as storage, installLocationsServer, type LocationsState } from '@/test/locations/locationsServer';
import {
  invalid, missing, page, problem, refusedVersion, replaceProperties, versionOf, type SortKeys, type Violation,
} from '@/test/masterData/masterDataServer';
import { refusedPicture } from '@/test/masterData/pictures';
import { installNamedRecords, refusedName } from '@/test/masterData/recordsServer';
import { household as shops, installStoresServer, type StoresState } from '@/test/stores/storesServer';
import { installBulkChange } from './bulkChangeServer';
import { installProductFile } from './importServer';
import {
  bookedRows, initialStockOf, installCreation, installEntries, installFirstBookings, installPreview, stockFormViolations, type CreationExtras,
  type InitialBooking,
} from './initialStock';
import { refusedStockUnit, stockUnitsOf, type StoredStock } from './stockUnits';
import { contextOf, follow, pathBetween, storedAmount } from '@/test/units/resolution';
import { installUnitsServer, type ConversionOwners, type StoredUnit } from '@/test/units/unitsServer';
import {
  barcodeKey, installBarcodesServer, updateBarcodeConversions, type BarcodesOptions, type StoredBarcode,
} from './barcodesServer';

/**
 * Test support only: the products API of the backend (ProductController, ProductService, ProductReferenceFinder) as a
 * stand-in for `FakeServer`, with everything a product refers to. Codes and the order of the checks are those of the
 * backend. The state is plain data the tests read and change.
 */
export const PRODUCTS_PATH = '/api/v1/products';

type Body = Omit<ProductUpdateRequest, 'version'>;
/** A product as stored: what it refers to by id, and who uses it apart from its children. */
export type StoredProduct = Body & { id: number; version: number; pictureFileId?: number; stockEntries: number };

export interface ProductsState {
  products: StoredProduct[];
  /** The barcodes of every product; their conversions are among `locations.units.conversions`. */
  barcodes: StoredBarcode[];
  locations: LocationsState;
  stores: StoresState;
  keys: KeysState;
  /** The stock entries of the products (FM-U-6, FM-P-6). */
  stock: StoredStock[];
  /** What was booked with new products. */
  initialBookings: InitialBooking[];
  /** When a product was created, by its id; the others are old and of the same age. */
  createdAt: Record<number, string>;
  /**
   * What bookings and prices recorded in packages of a barcode, beside the entries in `stock`: a test adds it (`PackageContents`,
   * FM-U-3).
   */
  recordedPackages: { barcodeId: number; unitId: number }[];
  nextId: number;
}

const DEFAULTS = {
  kind: 'FOOD', keyIds: [], active: true, stockTracked: true, checkStockInRecipes: true, freezable: true,
  openedCountsAsMissing: false, moveOnOpen: false, dueType: 'BEST_BEFORE', neverExpires: false, chillMode: 'NONE',
} as const satisfies Partial<Body>;
const GRAM = 1;
const MILLILITRE = 3;

function product(id: number, name: string, stockUnitId: number, extra: Partial<StoredProduct> = {}): StoredProduct {
  return { ...DEFAULTS, keyIds: [], id, version: 0, name, stockUnitId, stockEntries: 0, ...extra };
}

const PIECE: StoredUnit = { id: 8, version: 0, name: 'Piece', namePlural: 'Pieces', abbreviation: 'pc', kind: 'COUNT',
  decimals: 0, active: true };

/** The units with "Piece", the global conversions, one of Cheese (1 Package = 0.25 kg) and one of a barcode of Milk. */
function storageWithConversions(): LocationsState {
  const state = storage();
  const { units, conversions } = state.units;
  return { ...state, units: { ...state.units, units: [...units, PIECE], conversions: [
    ...conversions.filter(({ scope }) => scope === 'GLOBAL'),
    { id: 23, version: 0, scope: 'BARCODE', barcodeId: 11, fromUnitId: 4, factor: 1000, toUnitId: MILLILITRE },
    { id: 24, version: 0, scope: 'PRODUCT', productId: 3, fromUnitId: 4, factor: 0.25, toUnitId: 2 },
  ] } };
}

/** The shipped keys with those of stocktakings and the kinds of "initial stock" (FM-K-2, FM-P-6). */
function keysWithInitialStock(): KeysState {
  const state = shippedKeys();
  const inventory: KeysState['types'][number] = { id: 4, version: 0, name: 'Stocktaking reason', usage: 'BOOKING', system: true,
    required: true, bookingTypes: ['INVENTORY'], keyCount: 0, usageCount: 0 };
  const key = (type: { id: number; name: string }, id: number, name: string): KeysState['keys'][number] => ({ id, version: 0,
    keyType: { id: type.id, name: type.name }, name, color: '#6B7280', sortOrder: id % 10, isDefault: false, active: true, usageCount: 0 });
  return { ...state, types: [...state.types, inventory], keys: [...state.keys,
    key({ id: 1, name: 'Purchase kind' }, 13, 'Initial purchase'), { ...key(inventory, 41, 'Count correction'), isDefault: true },
    key(inventory, 44, 'Initial stock')], shipped: { ...state.shipped, PURCHASE_KIND_INITIAL_STOCK: 13,
    INVENTORY_REASON_COUNT_CORRECTION: 41, INVENTORY_REASON_INITIAL_STOCK: 44 } };
}

/** Milk (1, in use), Flour (2, unused), Cheese (3) with its child Gouda (4), Salt (5) and the inactive Crème (6). */
export function household(): ProductsState {
  return {
    products: [
      product(1, 'Milk', MILLILITRE, { description: 'Whole milk', labelText: 'Milk 3.5', productGroupId: 3, keyIds: [81],
        purchaseUnitId: 4, minStockAmount: 1000, defaultLocationId: 1, defaultStoreId: 1, dueType: 'USE_BY',
        defaultDueDays: 7, dueDaysAfterOpen: 3, chillMode: 'DAYS_BEFORE_DUE', chillDays: 2, pictureFileId: 7,
        stockEntries: 2, nutrition: { refAmount: 100, refUnitId: MILLILITRE, energyKcal: 64, fat: 3.5, saturatedFat: 2.3,
          carbohydrates: 4.8, sugar: 4.8, protein: 3.3, salt: 0.1 } }),
      product(2, 'Flour', GRAM, { productGroupId: 2, defaultLocationId: 3, defaultDueDays: 180 }),
      product(3, 'Cheese', GRAM, { keyIds: [82] }),
      product(4, 'Gouda', GRAM, { parentProductId: 3 }),
      product(5, 'Salt', GRAM, { stockTracked: false, neverExpires: true }),
      product(6, 'Crème', GRAM, { active: false }),
    ],
    barcodes: [
      { id: 11, version: 0, productId: 1, barcode: '4001234567893', amount: 1000, unitId: MILLILITRE, storeId: 1,
        lastPrice: 1.19 },
      { id: 12, version: 0, productId: 1, barcode: 'MILK-2', note: 'From the farm' },
    ],
    locations: storageWithConversions(), stores: shops(), keys: keysWithInitialStock(), nextId: 100,
    stock: [
      { id: 51, productId: 1, amount: 2000, locationId: 1, barcodeId: 11 },
      { id: 52, productId: 1, amount: 500, locationId: 1, barcodeId: 11 },
    ],
    initialBookings: [], createdAt: {}, recordedPackages: [],
  };
}

/**
 * Two unused products (7, 8) that between them have a value of its own in every property and every flag both on and
 * off: a property that is lost, fixed or swapped on the way through the page shows up in what is sent.
 */
export function completeProducts(): [StoredProduct, StoredProduct] {
  const references = { productGroupId: 1, parentProductId: 3, purchaseUnitId: 4, consumeUnitId: 5,
    defaultContainerTypeId: 2, defaultLocationId: 1, consumeLocationId: 2, defaultStoreId: 3 };
  const nutrition = { refAmount: 250, refUnitId: MILLILITRE, energyKcal: 91, fat: 9.1, saturatedFat: 1.2,
    carbohydrates: 13.4, sugar: 5.6, fibre: 2.3, protein: 7.8, salt: 0.9 };
  return [
    product(7, 'Stew', 2, { ...references, nutrition, kind: 'DISH', description: 'From the pot', labelText: 'STEW',
      keyIds: [82], active: true, stockTracked: true, checkStockInRecipes: false, freezable: true,
      openedCountsAsMissing: true, moveOnOpen: false, dueType: 'USE_BY', neverExpires: false, minStockAmount: 12.5,
      quickConsumeAmount: 3.25, tareWeight: 345.5, defaultDueDays: 11, dueDaysAfterOpen: 12, dueDaysAfterFreezing: 13,
      dueDaysAfterThawing: 14, chillMode: 'DAYS_BEFORE_DUE', chillDays: 5 }),
    product(8, 'Vinegar', MILLILITRE, { active: false, stockTracked: false, checkStockInRecipes: true, freezable: false,
      openedCountsAsMissing: false, moveOnOpen: true, neverExpires: true, chillMode: 'DAYS_AFTER_PURCHASE',
      chillDays: 21 }),
  ];
}

/** What the pages send of a stored product: every property but those with requests of their own, and the version. */
export function sentOf(entry: StoredProduct): object {
  return Object.fromEntries(Object.entries(entry)
    .filter(([field]) => !['id', 'pictureFileId', 'stockEntries'].includes(field)));
}

/** D36 (a): the settings with the ids of the defaults of a new product; 0 is none. */
export function defaultSettings(unitId: number, locationId: number): SettingResponse[] {
  return [['stock.defaultUnitId', unitId] as const, ['stock.defaultLocationId', locationId] as const]
    .map(([key, value]) => ({ key, type: 'INTEGER', secret: false, stored: true, changeable: false, defaultValue: 0,
      value }));
}

const ZONE = 'Europe/Berlin';
const AMOUNT = /^-?\d{1,11}(\.\d{1,4})?$/;
const MAX_DAYS = 36_500;
const DAYS = ['defaultDueDays', 'dueDaysAfterOpen', 'dueDaysAfterFreezing', 'dueDaysAfterThawing'] as const;
const NUTRIENTS = ['energyKcal', 'fat', 'saturatedFat', 'carbohydrates', 'sugar', 'fibre', 'protein', 'salt'] as const;

function amount(field: string, value: number | undefined, more: 'POSITIVE' | 'POSITIVE_OR_ZERO'): Violation[] {
  if (value === undefined) {
    return [];
  }
  const tooSmall = more === 'POSITIVE' ? value <= 0 : value < 0;
  return [...(tooSmall ? [{ field, code: more }] : []),
    ...(AMOUNT.test(plainDecimal(value)) ? [] : [{ field, code: 'AMOUNT' }])];
}

const longerThan = (field: string, text: string | undefined, max: number): Violation[] =>
  ((text ?? '').length > max ? [{ field, code: 'SIZE', args: [String(max), '0'] }] : []);

/** Bean validation of the request records; a new product needs only its name. */
function violations(body: Body): Violation[] {
  return [
    ...missing(body, 'name', 'kind', 'keyIds', 'active', 'stockTracked', 'checkStockInRecipes', 'freezable',
      'openedCountsAsMissing', 'moveOnOpen', 'dueType', 'neverExpires', 'chillMode'),
    ...longerThan('description', body.description, 2000),
    ...amount('minStockAmount', body.minStockAmount, 'POSITIVE_OR_ZERO'),
    ...amount('quickConsumeAmount', body.quickConsumeAmount, 'POSITIVE'),
    ...amount('tareWeight', body.tareWeight, 'POSITIVE_OR_ZERO'),
    ...[...DAYS, 'chillDays' as const].flatMap((field) => {
      const days = body[field] ?? 0;
      return days < 0 ? [{ field, code: 'MIN', args: ['0'] }]
        : days > MAX_DAYS ? [{ field, code: 'MAX', args: [String(MAX_DAYS)] }] : [];
    }),
    ...amount('nutrition.refAmount', body.nutrition?.refAmount, 'POSITIVE'),
    ...NUTRIENTS.flatMap((field) => amount(`nutrition.${field}`, body.nutrition?.[field], 'POSITIVE_OR_ZERO')),
  ];
}

/** `ShelfLife.violations` (D35, FM-CH-1). */
function shelfLifeViolations(body: Body): Violation[] {
  const needsDueDate = [...DAYS.filter((field) => body[field] !== undefined),
    ...(body.chillMode === 'DAYS_BEFORE_DUE' ? ['chillMode'] : [])];
  return [
    ...(body.neverExpires ? needsDueDate.map((field) => ({ field, code: 'NEVER_EXPIRES' })) : []),
    ...(body.chillMode !== 'NONE' && body.chillDays === undefined ? [{ field: 'chillDays', code: 'NOT_NULL' }] : []),
  ];
}

const gramsOf = ({ refAmount = 100, refUnitId }: NutritionRequest): number | undefined =>
  (refUnitId === GRAM ? refAmount : undefined);

/** `NutritionValues.warnings` (FM-NU-4); the sum only where the reference amount is known in grams. */
function warningsOf(nutrition: NutritionRequest): NonNullable<NutritionResponse['warnings']> {
  const { fat, saturatedFat, carbohydrates, sugar, fibre, protein, salt } = nutrition;
  const exceeds = (part: number | undefined, whole: number | undefined) =>
    part !== undefined && whole !== undefined && part > whole;
  const sum = [fat, carbohydrates, fibre, protein, salt].reduce<number>((total, value) => total + (value ?? 0), 0);
  return [
    ...(exceeds(saturatedFat, fat)
      ? [{ code: 'SATURATED_FAT_EXCEEDS_FAT' as const, field: 'nutrition.saturatedFat' }] : []),
    ...(exceeds(sugar, carbohydrates)
      ? [{ code: 'SUGAR_EXCEEDS_CARBOHYDRATES' as const, field: 'nutrition.sugar' }] : []),
    ...(exceeds(sum, gramsOf(nutrition)) ? [{ code: 'SUM_EXCEEDS_REFERENCE' as const, field: 'nutrition.refAmount' }] : []),
  ];
}

interface Named {
  id: number;
  name: string;
  active: boolean;
}

/** `BaseEntity.createdAt` of the products there are at first. */
const CREATED_AT = '2026-01-15T09:30:00Z';

/** Installs the products API and those it refers to on the fake server; returns the state they work on. */
export function installProductsServer(server: FakeServer, state: ProductsState): ProductsState {
  installLocationsServer(server, state.locations);
  installStoresServer(server, state.stores);
  installKeysServer(server, state.keys);
  const units = () => state.locations.units.units;
  const childrenOf = (id: number) => state.products.filter(({ parentProductId }) => parentProductId === id);
  const nextId = () => {
    state.nextId += 1;
    return state.nextId - 1;
  };

  const unitRef = (id: number): UnitRef => {
    const { name, namePlural, abbreviation, decimals, kind } = units().find((unit) => unit.id === id) as UnitRef;
    return { id, name, namePlural, abbreviation, decimals, kind };
  };
  const createdAt = ({ id }: StoredProduct): string => state.createdAt[id] ?? CREATED_AT;
  const optionalUnit = (id: number | undefined) => (id === undefined ? undefined : unitRef(id));
  const ref = (records: readonly Named[] | readonly StoredProduct[], id: number | undefined) => {
    const found = records.find((entry) => entry.id === id);
    return found === undefined ? undefined : { id: found.id, name: found.name };
  };

  function nutritionOf(entry: StoredProduct, withWarnings: boolean): NutritionResponse | undefined {
    if (entry.nutrition === undefined) {
      return undefined;
    }
    const { refAmount = 100, refUnitId = GRAM, energyKcal, ...values } = entry.nutrition;
    return { refAmount, refUnit: unitRef(refUnitId), energyKcal, ...values,
      energyKj: energyKcal === undefined ? undefined : Math.round(energyKcal * 4.184),
      warnings: withWarnings ? warningsOf(entry.nutrition) : undefined };
  }

  function response(entry: StoredProduct, withWarnings = true): ProductResponse {
    const { productGroupId, parentProductId, stockUnitId, purchaseUnitId, consumeUnitId, defaultContainerTypeId,
      defaultLocationId, consumeLocationId, defaultStoreId, keyIds, stockEntries, ...own } = entry;
    const children = childrenOf(entry.id).length;
    const bookings = bookedRows(state, entry.id);
    return {
      ...own, nutrition: nutritionOf(entry, withWarnings),
      keys: state.keys.keys.filter(({ id }) => keyIds.includes(id))
        .map(({ id, name, color, active }) => ({ id, name, color, active })),
      productGroup: ref(state.stores.groups, productGroupId), parentProduct: ref(state.products, parentProductId),
      stockUnit: unitRef(stockUnitId), purchaseUnit: optionalUnit(purchaseUnitId),
      consumeUnit: optionalUnit(consumeUnitId),
      defaultContainerType: ref(state.locations.containerTypes, defaultContainerTypeId),
      defaultLocation: ref(state.locations.locations, defaultLocationId),
      consumeLocation: ref(state.locations.locations, consumeLocationId),
      defaultStore: ref(state.stores.stores, defaultStoreId),
      usage: { bookings, children, recipes: 0, shoppingItems: 0, stockEntries, total: bookings + children + stockEntries },
      createdAt: createdAt(entry),
    };
  }

  /** `ProductReferenceFinder.find`: every record exists and is active, or the product has it already. */
  function referenceViolations(body: Body, current: StoredProduct | undefined, products = state.products): Violation[] {
    function check(field: string, id: number | undefined, now: number | undefined, records: readonly Named[],
      unknown = 'UNKNOWN_ID'): Violation[] {
      const found = records.find((entry) => entry.id === id);
      if (id === undefined || (found !== undefined && (found.active || id === now))) {
        return [];
      }
      return [{ field, code: found === undefined ? unknown : 'REFERENCE_INACTIVE' }];
    }
    const unit = (field: 'stockUnitId' | 'purchaseUnitId' | 'consumeUnitId') =>
      check(field, body[field], current?.[field], units(), 'UNIT_UNKNOWN');
    const location = (field: 'defaultLocationId' | 'consumeLocationId') =>
      check(field, body[field], current?.[field], state.locations.locations);
    return [
      ...unit('stockUnitId'),
      ...((body.stockUnitId as number | undefined) === undefined ? [{ field: 'stockUnitId', code: 'NOT_NULL' }] : []),
      ...check('productGroupId', body.productGroupId, current?.productGroupId, state.stores.groups),
      ...check('parentProductId', body.parentProductId, current?.parentProductId, products),
      ...hierarchyViolations(body, current, products),
      ...unit('purchaseUnitId'),
      ...unit('consumeUnitId'),
      ...check('defaultContainerTypeId', body.defaultContainerTypeId, current?.defaultContainerTypeId,
        state.locations.containerTypes),
      ...location('defaultLocationId'),
      ...location('consumeLocationId'),
      ...check('defaultStoreId', body.defaultStoreId, current?.defaultStoreId, state.stores.stores),
      ...check('nutrition.refUnitId', body.nutrition?.refUnitId, current?.nutrition?.refUnitId, units(), 'UNIT_UNKNOWN'),
    ];
  }

  /** FM-P-2: one level only, by the hierarchy all changes of a request lead to. */
  function hierarchyViolations({ parentProductId }: Body, current: StoredProduct | undefined,
    products: readonly StoredProduct[]): Violation[] {
    const parent = products.find(({ id }) => id === parentProductId);
    const field = 'parentProductId';
    if (parent === undefined) {
      return [];
    }
    if (parent.id === current?.id) {
      return [{ field, code: 'PARENT_IS_SELF' }];
    }
    if (parent.parentProductId !== undefined) {
      return [{ field, code: 'PARENT_IS_CHILD' }];
    }
    return current !== undefined && products.some((entry) => entry.parentProductId === current.id) ? [{ field, code: 'PRODUCT_HAS_CHILDREN' }] : [];
  }

  /** `ProductReferenceFinder.checkKeys` (FM-K-4). */
  function keyViolations({ keyIds }: Body, current: StoredProduct | undefined): Violation[] {
    return keyIds.flatMap((id, index): Violation[] => {
      const field = `keyIds[${index}]`;
      const key = state.keys.keys.find((entry) => entry.id === id);
      if (key === undefined) {
        return [{ field, code: 'UNKNOWN_ID' }];
      }
      if (state.keys.types.find((type) => type.id === key.keyType.id)?.usage !== 'PRODUCT') {
        return [{ field, code: 'KEY_NOT_FOR_PRODUCTS' }];
      }
      return key.active || current?.keyIds.includes(id) === true ? [] : [{ field, code: 'REFERENCE_INACTIVE' }];
    });
  }

  function violationsAfterName(body: Body, current: StoredProduct | undefined, products = state.products): Violation[] {
    return [
      ...(!body.stockTracked && (body.minStockAmount ?? 0) > 0 ? [{ field: 'minStockAmount', code: 'STOCK_NOT_TRACKED' }] : []),
      ...shelfLifeViolations(body), ...referenceViolations(body, current, products), ...keyViolations(body, current),
    ];
  }

  function refusedAfterName(body: Body, current: StoredProduct | undefined): Response | undefined {
    const found = [...stockUnits.violations(current, body), ...violationsAfterName(body, current),
      ...(current === undefined ? initialStock.check(body, body as CreationExtras) : [])];
    if (found.length > 0) {
      return refusedStockUnit(found) ?? invalid(...found);
    }
    if (current !== undefined) { // the last check before it is saved: with the conversions there are until then
      stockUnits.restate(current, body.stockUnitId);
    }
    return undefined;
  }

  /** What a request stores: every property but the picture; a table without reference gets it (FM-NU-2). */
  function stored(body: Body): Body {
    const { nutrition } = body;
    const liquid = units().find(({ id }) => id === body.stockUnitId)?.kind === 'VOLUME';
    const absent: Partial<Record<keyof Body, undefined>> = Object.fromEntries(['description', 'labelText', 'productGroupId',
      'parentProductId', 'purchaseUnitId', 'consumeUnitId', 'defaultContainerTypeId', 'defaultLocationId',
      'consumeLocationId', 'defaultStoreId', 'minStockAmount', 'quickConsumeAmount', 'tareWeight', 'chillDays', ...DAYS]
      .map((field) => [field, undefined]));
    return { ...absent, ...body, nutrition: nutrition === undefined ? undefined : { ...nutrition,
      refAmount: nutrition.refAmount ?? 100, refUnitId: nutrition.refUnitId ?? (liquid ? MILLILITRE : GRAM) } };
  }

  const owners: ConversionOwners = {
    product: (id) => state.products.find((entry) => entry.id === id),
    barcode: (id) => state.barcodes.find((entry) => entry.id === id),
    barcodeWithCode: (code) => state.barcodes.find(({ barcode }) => barcodeKey(barcode) === barcodeKey(code)),
  };
  const stockUnits = stockUnitsOf(state.locations.units, owners, state);
  const initialStock = initialStockOf(state, owners);
  installUnitsServer(server, state.locations.units, owners); // again, now that products and barcodes are known
  const barcodes: BarcodesOptions = { barcodes: state.barcodes, units: state.locations.units,
    products: () => state.products, stores: () => state.stores.stores, unitRef, nextId };
  installBarcodesServer(server, PRODUCTS_PATH, barcodes);
  installNutrition(server, state, owners, unitRef);
  installList(server, state, (entry) => response(entry, false));
  installNamedRecords<StoredProduct, Body>(server, {
    path: PRODUCTS_PATH, records: () => state.products, inUseCode: 'PRODUCT_IN_USE',
    violations: (body) => [...violations(body), ...stockFormViolations(body as CreationExtras)],
    changed: ({ id }) => followProduct(barcodes, id),
    refused: ({ name }) => refusedName(name), refusedAfterName, store: stored,
    uses: ({ id, stockEntries }) => stockEntries + childrenOf(id).length, response, nextId,
    created: (id, body) => {
      state.createdAt[id] = new Date().toISOString();
      const values: ProductCreateRequest & Body & CreationExtras = { ...stored(body) };
      (['useDefaults', 'barcodes', 'initialStock', 'initialStockBooking', 'isPreview'] as const) // what goes with the product, not what it is
        .forEach((field) => delete values[field]);
      return { ...values, id, version: 0, stockEntries: 0 };
    },
  });
  installCreation(server, PRODUCTS_PATH, state, initialStock);
  installPreview(server, PRODUCTS_PATH, () => {
    const copy = new FakeServer();
    installProductsServer(copy, structuredClone(state));
    return copy;
  });
  installEntries(server, state);
  installFirstBookings(server, state);
  installPictures(server, state, response, nextId);
  installProductFile(server, PRODUCTS_PATH, state, { defaults: DEFAULTS, violations, violationsAfterName, store: stored, warningsOf, nextId,
    stockUnits, changed: (id) => followProduct(barcodes, id) });
  installBulkChange(server, PRODUCTS_PATH, { products: () => state.products, violations, violationsAfterName, store: stored,
    changed: (id) => followProduct(barcodes, id), response, stockUnits });
  return state;
}

/** FM-P-4, D40 (f): barcodes and conversions go with their product, those of the barcodes follow its units. */
function followProduct(options: BarcodesOptions, savedId: number): void {
  const exists = (id: number | undefined) => options.products().some((entry) => entry.id === id);
  options.barcodes.splice(0, options.barcodes.length, ...options.barcodes.filter(({ productId }) => exists(productId)));
  options.units.conversions = options.units.conversions
    .filter(({ scope, productId }) => scope !== 'PRODUCT' || exists(productId));
  updateBarcodeConversions(options, ({ productId }) => productId === savedId);
}

/** `GET /products/{id}/nutrition` (FM-NU-5). */
function installNutrition(server: FakeServer, state: ProductsState, owners: ConversionOwners,
  unitRef: (id: number) => UnitRef): void {
  server.on('GET', new RegExp(`^${PRODUCTS_PATH}/(\\d+)/nutrition$`), (request, match) => {
    const params = new URL(request.url).searchParams;
    const found = state.products.find(({ id }) => id === Number(match[1]));
    if (found === undefined) {
      return problem(404, 'NOT_FOUND');
    }
    const given = state.locations.units.units.find(({ id }) => String(id) === params.get('unit'));
    if (given === undefined) {
      return invalid({ field: 'unit', code: 'UNIT_UNKNOWN' });
    }
    const context = contextOf(owners, found.id, params.get('barcode'));
    if (Array.isArray(context)) {
      return invalid(...context);
    }
    const base = { amount: Number(params.get('amount')), unit: unitRef(given.id) };
    const { nutrition } = found;
    if (nutrition === undefined) {
      return jsonResponse({ ...base, computable: false, reason: 'NO_NUTRITION_TABLE' });
    }
    const { refAmount = 100, refUnitId = GRAM } = nutrition;
    const steps = pathBetween(state.locations.units, owners, given.id, refUnitId, context);
    if (steps === undefined) {
      return jsonResponse({ ...base, computable: false, reason: 'NO_CONVERSION' });
    }
    const converted = follow(steps, base.amount);
    const values = NUTRIENTS.flatMap((field) => (nutrition[field] === undefined ? []
      : [[field, storedAmount(nutrition[field] * converted / refAmount)] as const]));
    if (values.some(([, value]) => value === undefined)) {
      return jsonResponse({ ...base, computable: false, reason: 'OUT_OF_RANGE' });
    }
    const byField = Object.fromEntries(values) as Partial<Record<(typeof NUTRIENTS)[number], number>>;
    return jsonResponse({ ...base, computable: true, ...byField,
      energyKj: byField.energyKcal === undefined ? undefined : Math.round(byField.energyKcal * 4.184) });
  });
}

/** `GET /products`: the filters of `ProductSpecifications`; products without a value of the sort property come last. */
function installList(server: FakeServer, state: ProductsState, response: (entry: StoredProduct) => unknown): void {
  server.on('GET', PRODUCTS_PATH, (request) => {
    const params = new URL(request.url).searchParams;
    const search = comparisonKey(params.get('q') ?? '');
    const topLevel = params.get('topLevel');
    const same = (name: string, value: unknown) => params.get(name) === null || params.get(name) === String(value);
    const matching = state.products.filter((entry) => comparisonKey(entry.name).includes(search)
      && same('active', entry.active) && same('kind', entry.kind) && same('productGroupId', entry.productGroupId)
      && same('parentProductId', entry.parentProductId) && same('locationId', entry.defaultLocationId)
      && same('hasBarcode', state.barcodes.some(({ productId }) => productId === entry.id))
      && dateIn(ZONE, new Date(state.createdAt[entry.id] ?? CREATED_AT)) >= (params.get('createdSince') ?? '')
      && same('storeId', entry.defaultStoreId) && same('stockTracked', entry.stockTracked)
      && (topLevel === null || String(entry.parentProductId === undefined) === topLevel)
      && (params.get('keyId') === null || entry.keyIds.includes(Number(params.get('keyId')))));
    const descending = params.get('sort')?.endsWith(',desc') ?? false;
    const nameIn = (records: readonly Named[], id: number | undefined) => {
      const found = records.find((entry) => entry.id === id);
      return found === undefined ? (descending ? '' : '\uffff') : comparisonKey(found.name);
    };
    const sortKeys: SortKeys<StoredProduct> = {
      name: ({ name }) => comparisonKey(name), kind: ({ kind }) => kind, active: ({ active }) => active,
      stockTracked: ({ stockTracked }) => stockTracked, createdAt: ({ id }) => state.createdAt[id] ?? CREATED_AT,
      minStockAmount: ({ minStockAmount }) => minStockAmount ?? (descending ? -Infinity : Infinity),
      productGroup: ({ productGroupId }) => nameIn(state.stores.groups, productGroupId),
      defaultLocation: ({ defaultLocationId }) => nameIn(state.locations.locations, defaultLocationId),
      defaultStore: ({ defaultStoreId }) => nameIn(state.stores.stores, defaultStoreId),
    };
    return page(matching, params, sortKeys, response, 'name');
  });
}

/** `ProductPictureService`: the picture is checked first, then the product and its version. */
function installPictures(server: FakeServer, state: ProductsState, response: (entry: StoredProduct) => unknown,
  nextId: () => number): void {
  const PICTURE = new RegExp(`^${PRODUCTS_PATH}/(\\d+)/picture$`);
  function setPicture(request: Request, match: RegExpExecArray, fileId: () => number | undefined): Response {
    const found = state.products.find(({ id }) => id === Number(match[1]));
    const refusal = refusedVersion(versionOf(request), found);
    if (found === undefined || refusal !== undefined) {
      return refusal ?? problem(404, 'NOT_FOUND');
    }
    replaceProperties(found, { pictureFileId: fileId() });
    return jsonResponse(response(found));
  }
  server.on('PUT', PICTURE, async (request, match) => await refusedPicture(request)
    ?? setPicture(request, match, nextId));
  server.on('DELETE', PICTURE, (request, match) => setPicture(request, match, () => undefined));
}
