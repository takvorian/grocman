import type {
  PriceHistoryResponse, PriceStatisticsResponse, ProductPriceCreateRequest, ProductPricePatchRequest, ProductPriceResponse,
  UnitRef,
} from '@/api';
import { plainDecimal } from '@/shared/format';
import { jsonResponse, noContent, type FakeServer } from '@/test/fakeServer';
import {
  invalid, missing, problem, problemWith, refusedVersion, replaceProperties, tooLong, versionOf, type Violation,
} from '@/test/masterData/masterDataServer';
import { follow, pathBetween, storedAmount } from '@/test/units/resolution';
import type { ConversionOwners } from '@/test/units/unitsServer';
import { barcodeKey } from './barcodesServer';
import { PRODUCTS_PATH, type ProductsState, type StoredProduct } from './productsServer';

/**
 * Test support only: the prices API of the backend (ProductPriceController, ProductPriceService, PriceHistoryService,
 * PriceConversions) as a stand-in for `FakeServer`: codes, statuses and the order of the checks are those of the backend.
 * It calculates with the numbers of JavaScript, so tests use amounts these show exactly.
 */
export interface StoredPrice {
  id: number;
  version: number;
  productId: number;
  date: string;
  storeId?: number | undefined;
  packPrice: number;
  packAmount: number;
  packUnitId: number;
  /** The frozen content (FM-PR-8). */
  stockAmount: number;
  unitId: number;
  productBarcodeId?: number | undefined;
  source: ProductPriceResponse['source'];
  /** The booking of the purchase that recorded it. */
  stockTransactionId?: number | undefined;
  discounted: boolean;
  excluded: boolean;
  note?: string | undefined;
}

export interface PricesOptions {
  /** The day of the installation. */
  today: string;
}

type Refusal = Response;
const PRICE = /^-?\d{1,8}(\.\d{1,4})?$/;
const AMOUNT = /^-?\d{1,11}(\.\d{1,4})?$/;
const PRICE_LIMIT = 1e8;
const PERCENT = 100;
const CENTS = 100;

export function installPricesServer(server: FakeServer, state: ProductsState, prices: StoredPrice[],
  { today }: PricesOptions): StoredPrice[] {
  const units = () => state.locations.units.units;
  const owners: ConversionOwners = {
    product: (id) => state.products.find((entry) => entry.id === id),
    barcode: (id) => state.barcodes.find((entry) => entry.id === id),
    barcodeWithCode: (code) => state.barcodes.find(({ barcode }) => barcodeKey(barcode) === barcodeKey(code)),
  };
  const unitRef = (id: number): UnitRef => {
    const { name, namePlural, abbreviation, decimals, kind } = units().find((unit) => unit.id === id) as UnitRef;
    return { id, name, namePlural, abbreviation, decimals, kind };
  };
  const productOf = (match: RegExpExecArray) => state.products.find(({ id }) => id === Number(match[1]));
  const find = (match: RegExpExecArray) => prices.find(({ id, productId }) => id === Number(match[2])
    && productId === Number(match[1]));

  function response(price: StoredPrice): ProductPriceResponse {
    const { id, version, date, storeId, packPrice, packAmount, packUnitId, stockAmount, unitId, productBarcodeId, source,
      discounted, excluded, note, stockTransactionId } = price;
    const store = state.stores.stores.find((entry) => entry.id === storeId);
    const barcode = state.barcodes.find((entry) => entry.id === productBarcodeId);
    return { id, version, date, packPrice, packAmount, packUnit: unitRef(packUnitId), stockAmount, unit: unitRef(unitId),
      pricePerUnit: storedAmount(packPrice / stockAmount) ?? 0, source, discounted, excluded, note, stockTransactionId,
      store: store === undefined ? undefined : { id: store.id, name: store.name, color: store.color },
      barcode: barcode === undefined ? undefined : { id: barcode.id, barcode: barcode.barcode } };
  }

  /** `PriceConversions`: the package of the barcode first, then the conversions of the product. */
  function convert(price: StoredPrice, unitId: number): number | undefined {
    const own = state.locations.units.conversions.find(({ barcodeId, fromUnitId }) => barcodeId !== undefined
      && barcodeId === price.productBarcodeId && fromUnitId === price.unitId);
    const amount = own === undefined ? price.stockAmount : price.stockAmount * own.factor;
    const steps = pathBetween(state.locations.units, owners, own?.toUnitId ?? price.unitId, unitId,
      { productId: price.productId });
    if (steps === undefined) {
      return own?.fromUnitId === unitId ? price.packPrice / price.stockAmount : undefined;
    }
    return price.packPrice / follow(steps, amount);
  }

  function statistics(values: readonly number[]): PriceStatisticsResponse | undefined {
    const [first, last] = [values[0], values.at(-1)];
    if (first === undefined || last === undefined) {
      return undefined;
    }
    const rounded = (value: number) => storedAmount(value) as number;
    return { count: values.length, last: rounded(last), lowest: rounded(Math.min(...values)),
      highest: rounded(Math.max(...values)), mean: rounded(values.reduce((sum, value) => sum + value, 0) / values.length),
      change: rounded(last - first),
      changePercent: first === 0 ? undefined : Math.round((last - first) / first * PERCENT * CENTS) / CENTS };
  }

  /** Bean validation of the request records. */
  function violations(body: Partial<ProductPricePatchRequest>): Violation[] {
    const { packPrice, packAmount } = body;
    const wrong = (field: string, isWrong: boolean, code: string) => (isWrong ? [{ field, code }] : []);
    return [
      ...wrong('packPrice', (packPrice ?? 0) < 0, 'POSITIVE_OR_ZERO'),
      ...wrong('packPrice', !PRICE.test(plainDecimal(packPrice ?? 0)), 'PRICE'),
      ...wrong('packAmount', (packAmount ?? 1) <= 0, 'POSITIVE'),
      ...wrong('packAmount', !AMOUNT.test(plainDecimal(packAmount ?? 1)), 'AMOUNT'),
      ...tooLong('note', body.note ?? undefined),
    ];
  }

  type Draft = Pick<StoredPrice, 'date' | 'storeId' | 'packPrice' | 'packAmount' | 'packUnitId' | 'productBarcodeId'
    | 'discounted' | 'note'>;

  /** `ProductPriceService.check` and `perStockUnit`: the refusal, or the content of the package. */
  function check(productId: number, draft: Draft, current?: StoredPrice): Refusal | Pick<StoredPrice, 'stockAmount' | 'unitId'> {
    const store = state.stores.stores.find(({ id }) => id === draft.storeId);
    const unit = units().find(({ id }) => id === draft.packUnitId);
    const barcode = state.barcodes.find(({ id }) => id === draft.productBarcodeId);
    const inactive = (field: string, record: { id: number; active: boolean } | undefined, now: number | undefined) =>
      (record !== undefined && !record.active && record.id !== now ? [{ field, code: 'REFERENCE_INACTIVE' }] : []);
    const found: Violation[] = [
      ...(draft.date > today ? [{ field: 'date', code: 'DATE_IN_FUTURE' }] : []),
      ...(draft.storeId !== undefined && store === undefined ? [{ field: 'storeId', code: 'UNKNOWN_ID' }] : []),
      ...inactive('storeId', store, current?.storeId),
      ...(unit === undefined ? [{ field: 'packUnitId', code: 'UNIT_UNKNOWN' }] : []),
      ...inactive('packUnitId', unit, current?.packUnitId),
      ...(draft.productBarcodeId !== undefined && barcode === undefined ? [{ field: 'productBarcodeId', code: 'UNKNOWN_ID' }] : []),
      ...(barcode !== undefined && barcode.productId !== productId
        ? [{ field: 'productBarcodeId', code: 'BARCODE_NOT_OF_PRODUCT' }] : []),
    ];
    if (found.length > 0) {
      return invalid(...found);
    }
    const isSamePackage = current !== undefined && current.packAmount === draft.packAmount
      && current.packUnitId === draft.packUnitId && current.productBarcodeId === draft.productBarcodeId;
    const { stockUnitId, name } = state.products.find(({ id }) => id === productId) as StoredProduct;
    const steps = isSamePackage ? [] : pathBetween(state.locations.units, owners, draft.packUnitId, stockUnitId,
      { productId, barcodeId: draft.productBarcodeId });
    if (steps === undefined) {
      return problemWith(422, 'CONVERSION_NOT_FOUND', unitRef(draft.packUnitId).name, unitRef(stockUnitId).name, name);
    }
    const content = isSamePackage ? { stockAmount: current.stockAmount, unitId: current.unitId }
      : { stockAmount: storedAmount(follow(steps, draft.packAmount)) ?? 0, unitId: stockUnitId };
    const perUnit = storedAmount(draft.packPrice / content.stockAmount) ?? PRICE_LIMIT;
    return !Number.isFinite(perUnit) || perUnit >= PRICE_LIMIT || (draft.packPrice > 0 && perUnit === 0)
      ? invalid({ field: 'packPrice', code: 'PRICE_OUT_OF_RANGE' }) : content;
  }

  const LIST = new RegExp(`^${PRODUCTS_PATH}/(\\d+)/prices$`);
  const ONE = new RegExp(`^${PRODUCTS_PATH}/(\\d+)/prices/(\\d+)$`);
  /** `lockProduct`. */
  const refusedProduct = (match: RegExpExecArray): Refusal | undefined => (productOf(match) === undefined
    ? problem(404, 'NOT_FOUND') : productOf(match)?.kind === 'DISH' ? problem(422, 'DISH_HAS_NO_PRICES') : undefined);

  server.on('GET', LIST, (request, match) => {
    const product = productOf(match);
    if (product === undefined) {
      return problem(404, 'NOT_FOUND');
    }
    const params = new URL(request.url).searchParams;
    const [from, to, unit, storeId] = ['from', 'to', 'unit', 'storeId'].map((name) => params.get(name) ?? undefined);
    if (from === undefined && to === undefined) {
      throw new Error('the page always names the period it shows');
    }
    if (from !== undefined && to !== undefined && to < from) {
      return invalid({ field: 'to', code: 'PERIOD_REVERSED' });
    }
    const asked = unit === undefined ? product.stockUnitId : units().find(({ id }) => String(id) === unit)?.id;
    if (asked === undefined) {
      return invalid({ field: 'unit', code: 'UNIT_UNKNOWN' });
    }
    const context = { productId: product.id };
    const packages = state.locations.units.conversions.filter(({ barcodeId, fromUnitId }) => fromUnitId === product.stockUnitId
      && state.barcodes.some((barcode) => barcode.id === barcodeId && barcode.productId === product.id));
    if ([product.stockUnitId, ...packages.map(({ toUnitId }) => toUnitId)]
      .every((start) => pathBetween(state.locations.units, owners, start, asked, context) === undefined)) {
      return problemWith(422, 'CONVERSION_NOT_FOUND', unitRef(product.stockUnitId).name, unitRef(asked).name, product.name);
    }
    const found = product.kind === 'DISH' ? [] : prices.filter((price) => price.productId === product.id
      && (from === undefined || price.date >= from) && (to === undefined || price.date <= to)
      && (storeId === undefined || price.storeId === Number(storeId)))
      .sort((left, right) => (left.date < right.date ? -1 : left.date > right.date ? 1 : left.id - right.id));
    const converted = found.map((price) => ({ price, value: convert(price, asked) }));
    return jsonResponse({
      entries: converted.map(({ price, value }) => ({ entry: response(price),
        price: value === undefined ? undefined : storedAmount(value) })),
      statistics: statistics(converted.filter(({ price }) => !price.excluded).map(({ value }) => value)
        .filter((value) => value !== undefined)),
      unit: unitRef(asked), from, to,
    } satisfies PriceHistoryResponse);
  });
  server.on('POST', LIST, async (request, match) => {
    const body = await request.json() as ProductPriceCreateRequest;
    const wrong = [...missing(body, 'date', 'packPrice', 'packAmount', 'packUnitId'), ...violations(body)];
    if (wrong.length > 0) {
      return invalid(...wrong);
    }
    const productId = Number(match[1]);
    const draft: Draft = { ...body, discounted: body.discounted ?? false };
    const refused = refusedProduct(match);
    const content = refused ?? check(productId, draft);
    if (content instanceof Response) {
      return content;
    }
    state.nextId += 1;
    const created: StoredPrice = { ...draft, ...content, id: state.nextId - 1, version: 0, productId, source: 'MANUAL',
      excluded: false };
    prices.push(created);
    return jsonResponse(response(created), { status: 201 });
  });
  server.on('GET', ONE, (_request, match) => {
    const found = find(match);
    return found === undefined ? problem(404, 'NOT_FOUND') : refusedProduct(match) ?? jsonResponse(response(found));
  });
  server.on('PATCH', ONE, async (request, match) => {
    const { version, excluded, ...changes } = await request.json() as ProductPricePatchRequest;
    const wrong = violations(changes);
    if (wrong.length > 0) {
      return invalid(...wrong);
    }
    const found = find(match);
    const refused = refusedProduct(match) ?? refusedVersion(version ?? undefined, found);
    if (found === undefined || refused !== undefined) {
      return refused ?? problem(404, 'NOT_FOUND');
    }
    if (Object.keys(changes).length > 0) {
      if (found.source !== 'MANUAL') {
        return problem(422, 'PRICE_NOT_MANUAL');
      }
      const draft: Draft = { ...found, ...Object.fromEntries(Object.entries(changes)
        .map(([field, value]) => [field, value ?? undefined])) };
      const content = check(found.productId, draft, found);
      if (content instanceof Response) {
        return content;
      }
      replaceProperties(found, { ...draft, ...content });
    }
    if (excluded !== undefined) {
      replaceProperties(found, { excluded });
    }
    return jsonResponse(response(found));
  });
  server.on('DELETE', ONE, (request, match) => {
    const found = find(match);
    const refused = refusedProduct(match) ?? refusedVersion(versionOf(request), found);
    if (found === undefined || refused !== undefined) {
      return refused ?? problem(404, 'NOT_FOUND');
    }
    if (found.source !== 'MANUAL') {
      return problem(422, 'PRICE_NOT_MANUAL');
    }
    prices.splice(prices.indexOf(found), 1);
    return noContent();
  });
  return prices;
}
