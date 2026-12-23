import type { BarcodeCreateRequest, BarcodeResponse, BarcodeUpdateRequest, UnitRef } from '@/api';
import { plainDecimal } from '@/shared/format';
import { jsonResponse, noContent, type FakeServer } from '@/test/fakeServer';
import {
  invalid, missing, page, problem, refusedVersion, replaceProperties, takenValue, tooLong, versionOf, type Violation,
} from '@/test/masterData/masterDataServer';
import type { StoredUnit, UnitsState } from '@/test/units/unitsServer';

/**
 * Test support only: the barcodes API of the backend (ProductBarcodeController, BarcodeController, ProductBarcodeService,
 * BarcodeConversions) as a stand-in for `FakeServer`; the conversion of a barcode follows its content (FM-P-4, D40 (e)).
 */
export const BARCODES_PATH = '/api/v1/barcodes';

export interface StoredBarcode {
  id: number;
  version: number;
  productId: number;
  barcode: string;
  amount?: number | undefined;
  unitId?: number | undefined;
  storeId?: number | undefined;
  lastPrice?: number | undefined;
  note?: string | undefined;
}

interface Owner {
  id: number;
  name: string;
  active: boolean;
  stockTracked: boolean;
  stockUnitId: number;
  purchaseUnitId?: number | undefined;
}

export interface BarcodesOptions {
  barcodes: StoredBarcode[];
  units: UnitsState;
  products: () => readonly Owner[];
  stores: () => readonly { id: number; name: string; active: boolean }[];
  unitRef: (id: number) => UnitRef;
  nextId: () => number;
}

const MAX_LENGTH = 64;
const MEASURES: readonly StoredUnit['kind'][] = ['WEIGHT', 'VOLUME', 'KITCHEN'];
const AMOUNT = /^-?\d{1,11}(\.\d{1,4})?$/;
const PRICE = /^-?\d{1,8}(\.\d{1,4})?$/;

const storedCode = (code: string): string => code.replaceAll(/[\p{Zs}\t\n\v\f\r]+/gu, '');

/** `BarcodeCodes.key`. */
export function barcodeKey(code: string): string {
  const stored = storedCode(code);
  return /^[0-9]{12,14}$/.test(stored) ? stored.padStart(14, '0') : stored.toUpperCase();
}

/** `BarcodeCodes.violation`. */
function codeViolation(code: string): Violation[] {
  const stored = storedCode(code);
  if (stored === '') {
    return [{ field: 'barcode', code: 'REQUIRED' }];
  }
  if (!/^[!-~]+$/.test(stored) || /[/\\;%]/.test(stored) || !/[0-9A-Za-z]/.test(stored) || stored.length > MAX_LENGTH) {
    return [{ field: 'barcode', code: 'BARCODE_INVALID', args: [String(MAX_LENGTH)] }];
  }
  return /^(grocman|grcy):/i.test(stored) ? [{ field: 'barcode', code: 'BARCODE_IS_LABEL' }] : [];
}

/** Bean validation of the request records. */
function violations(body: BarcodeCreateRequest): Violation[] {
  const { amount, lastPrice } = body;
  return [
    ...missing(body, 'barcode'),
    ...(amount !== undefined && amount <= 0 ? [{ field: 'amount', code: 'POSITIVE' }] : []),
    ...(amount !== undefined && !AMOUNT.test(plainDecimal(amount)) ? [{ field: 'amount', code: 'AMOUNT' }] : []),
    ...(lastPrice !== undefined && lastPrice < 0 ? [{ field: 'lastPrice', code: 'POSITIVE_OR_ZERO' }] : []),
    ...(lastPrice !== undefined && !PRICE.test(plainDecimal(lastPrice)) ? [{ field: 'lastPrice', code: 'PRICE' }] : []),
    ...tooLong('note', body.note),
  ];
}

/**
 * `BarcodeConversions.update` for the saved barcode, or for those of the saved product: the others keep what they have, also
 * when the kind of a unit was changed since. The conversions of deleted barcodes go with them.
 */
export function updateBarcodeConversions({ barcodes, units, products, nextId }: BarcodesOptions,
  isSaved: (barcode: StoredBarcode) => boolean): void {
  const kindOf = (id: number) => units.units.find((unit) => unit.id === id)?.kind;
  units.conversions = units.conversions.filter(({ scope, barcodeId }) => scope !== 'BARCODE'
    || barcodes.some(({ id }) => id === barcodeId));
  for (const { id, productId, amount, unitId } of barcodes.filter(isSaved)) {
    const product = products().find((entry) => entry.id === productId);
    const purchaseKind = product?.purchaseUnitId === undefined ? undefined : kindOf(product.purchaseUnitId);
    const packageUnitId = purchaseKind !== undefined
      ? MEASURES.includes(purchaseKind) ? undefined : product?.purchaseUnitId
      : product !== undefined && kindOf(product.stockUnitId) === 'PACKAGE' ? product.stockUnitId : undefined;
    const current = units.conversions.find((entry) => entry.barcodeId === id);
    if (packageUnitId === undefined || unitId === undefined || amount === undefined || packageUnitId === unitId) {
      units.conversions = units.conversions.filter((entry) => entry !== current);
    } else if (current === undefined) {
      units.conversions.push({ id: nextId(), version: 0, scope: 'BARCODE', barcodeId: id, fromUnitId: packageUnitId,
        toUnitId: unitId, factor: amount });
    } else {
      replaceProperties(current, { fromUnitId: packageUnitId, toUnitId: unitId, factor: amount });
    }
  }
}

export function installBarcodesServer(server: FakeServer, productsPath: string, options: BarcodesOptions): void {
  const { barcodes, units, products, stores, unitRef, nextId } = options;
  const LIST = new RegExp(`^${productsPath}/(\\d+)/barcodes$`);
  const ONE = new RegExp(`^${productsPath}/(\\d+)/barcodes/(\\d+)$`);
  const LOOKUP = new RegExp(`^${BARCODES_PATH}/([^/]+)$`);
  const productOf = (match: RegExpExecArray) => products().find(({ id }) => id === Number(match[1]));
  const find = (match: RegExpExecArray) => barcodes.find(({ id, productId }) => id === Number(match[2])
    && productId === Number(match[1]));
  const storeName = (id: number | undefined) => stores().find((store) => store.id === id)?.name;

  function response({ id, version, barcode, amount, unitId, storeId, lastPrice, note }: StoredBarcode): BarcodeResponse {
    return { id, version, barcode, amount, unit: unitId === undefined ? undefined : unitRef(unitId),
      store: storeId === undefined ? undefined : { id: storeId, name: storeName(storeId) ?? '' }, lastPrice, note };
  }

  /** `ProductBarcodes.check`, then `requireFree`. */
  function refused(body: BarcodeCreateRequest, current?: StoredBarcode): Response | undefined {
    function reference(field: 'unitId' | 'storeId', records: readonly { id: number; active: boolean }[], unknown: string):
      Violation[] {
      const found = records.find(({ id }) => id === body[field]);
      if (body[field] === undefined || (found !== undefined && (found.active || current?.[field] === found.id))) {
        return [];
      }
      return [{ field, code: found === undefined ? unknown : 'REFERENCE_INACTIVE' }];
    }
    const found = [
      ...codeViolation(body.barcode),
      ...(body.amount === undefined && body.unitId !== undefined ? [{ field: 'amount', code: 'CONTENT_INCOMPLETE' }] : []),
      ...(body.amount !== undefined && body.unitId === undefined ? [{ field: 'unitId', code: 'CONTENT_INCOMPLETE' }] : []),
      ...reference('unitId', units.units, 'UNIT_UNKNOWN'), ...reference('storeId', stores(), 'UNKNOWN_ID'),
    ];
    if (found.length > 0) {
      return invalid(...found);
    }
    return barcodes.some((entry) => entry !== current && barcodeKey(entry.barcode) === barcodeKey(body.barcode))
      ? takenValue('barcode', 'BARCODE_NOT_UNIQUE') : undefined;
  }

  /** Every field is replaced: an absent one is cleared. */
  const stored = ({ barcode, amount, unitId, storeId, lastPrice, note }: BarcodeCreateRequest) => ({
    barcode: storedCode(barcode), amount, unitId, storeId, lastPrice, note });

  server.on('GET', LIST, (request, match) => {
    if (productOf(match) === undefined) {
      return problem(404, 'NOT_FOUND');
    }
    const params = new URL(request.url).searchParams;
    const last = params.get('sort')?.endsWith(',desc') === true ? '' : '\uffff';
    const lastNumber = last === '' ? -Infinity : Infinity;
    return page(barcodes.filter(({ productId }) => productId === Number(match[1])), params, {
      barcode: ({ barcode }) => barcodeKey(barcode), amount: ({ amount }) => amount ?? lastNumber,
      store: ({ storeId }) => storeName(storeId)?.toLowerCase() ?? last, lastPrice: ({ lastPrice }) => lastPrice ?? lastNumber,
    }, response);
  });
  server.on('POST', LIST, async (request, match) => {
    const body = await request.json() as BarcodeCreateRequest;
    const wrong = violations(body);
    if (wrong.length > 0) {
      return invalid(...wrong);
    }
    if (productOf(match) === undefined) {
      return problem(404, 'NOT_FOUND');
    }
    const refusal = refused(body);
    if (refusal !== undefined) {
      return refusal;
    }
    const created: StoredBarcode = { ...stored(body), id: nextId(), version: 0, productId: Number(match[1]) };
    barcodes.push(created);
    updateBarcodeConversions(options, (barcode) => barcode === created);
    return jsonResponse(response(created), { status: 201 });
  });
  server.on('GET', ONE, (_request, match) => {
    const found = find(match);
    return found === undefined ? problem(404, 'NOT_FOUND') : jsonResponse(response(found));
  });
  server.on('PUT', ONE, async (request, match) => {
    const { version, ...body } = await request.json() as BarcodeUpdateRequest;
    const wrong = violations(body);
    if (wrong.length > 0) {
      return invalid(...wrong);
    }
    const found = find(match);
    const refusal = refusedVersion(version, found) ?? refused(body, found);
    if (found === undefined || refusal !== undefined) {
      return refusal ?? problem(404, 'NOT_FOUND');
    }
    replaceProperties(found, stored(body));
    updateBarcodeConversions(options, (barcode) => barcode === found);
    return jsonResponse(response(found));
  });
  server.on('DELETE', ONE, (request, match) => {
    const found = find(match);
    const refusal = refusedVersion(versionOf(request), found);
    if (found === undefined || refusal !== undefined) {
      return refusal ?? problem(404, 'NOT_FOUND');
    }
    barcodes.splice(barcodes.indexOf(found), 1);
    updateBarcodeConversions(options, () => false);
    return noContent();
  });
  server.on('GET', LOOKUP, (_request, match) => {
    const code = decodeURIComponent(match[1] ?? '');
    const found = codeViolation(code).length > 0 ? undefined
      : barcodes.find(({ barcode }) => barcodeKey(barcode) === barcodeKey(code));
    const product = products().find(({ id }) => id === found?.productId);
    if (found === undefined || product === undefined) {
      return problem(404, 'BARCODE_NOT_FOUND');
    }
    const { id, barcode, amount, unit, lastPrice } = response(found);
    return jsonResponse({ barcodeId: id, barcode, amount, unit, lastPrice, product: { id: product.id, name: product.name,
      active: product.active, stockTracked: product.stockTracked, stockUnit: unitRef(product.stockUnitId) } });
  });
}
