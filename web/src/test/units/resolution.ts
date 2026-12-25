import type { ConversionStepResponse, UnitRef } from '@/api';
import { plainDecimal } from '@/shared/format';
import { jsonResponse } from '@/test/fakeServer';
import { invalid, problemWith, type Violation } from '@/test/masterData/masterDataServer';
import type { ConversionOwners, StoredConversion, UnitsState } from './unitsServer';

/**
 * Test support only: the backend's `UnitConverter` for the test servers: per pair of units the most specific level, then
 * the shortest chain. Of D32 only this exact pair rule is modelled, not the wider one ("the same said in another unit"):
 * the pages show what the server answers and know neither.
 */
type Level = ConversionStepResponse['level'];
const LEVELS: readonly Level[] = ['BARCODE', 'PRODUCT', 'PARENT_PRODUCT', 'GLOBAL'];
const AMOUNT = /^-?\d{1,11}(\.\d{1,4})?$/;
const AMOUNT_LIMIT = 1e11;
const SCALE = 1e4;

interface Step {
  conversion: StoredConversion;
  level: Level;
  inverse: boolean;
}

/** An amount as stored: four decimals, half up; `undefined` when it does not fit. */
export function storedAmount(value: number): number | undefined {
  const rounded = Math.round((value + Number.EPSILON) * SCALE) / SCALE;
  return Math.abs(rounded) >= AMOUNT_LIMIT ? undefined : rounded;
}

export function follow(steps: readonly Step[], amount: number): number {
  return steps.reduce((value, { conversion, inverse }) =>
    (inverse ? value / conversion.factor : value * conversion.factor), amount);
}

/** Which product and barcode count, both checked; `undefined` ids: only the global conversions. */
export interface ResolutionContext {
  productId?: number | undefined;
  barcodeId?: number | undefined;
}

/** `ConversionContexts.find`. */
export function contextOf(owners: ConversionOwners, productId: number | undefined, code: string | null):
  ResolutionContext | Violation[] {
  const product = productId === undefined ? undefined : owners.product(productId);
  const barcode = code === null ? undefined : owners.barcodeWithCode(code);
  const violations: Violation[] = [
    ...(productId !== undefined && product === undefined ? [{ field: 'productId', code: 'UNKNOWN_ID' }] : []),
    ...(code !== null && barcode === undefined ? [{ field: 'barcode', code: 'BARCODE_UNKNOWN' }] : []),
    ...(barcode !== undefined && product !== undefined && barcode.productId !== product.id
      ? [{ field: 'barcode', code: 'BARCODE_NOT_OF_PRODUCT' }] : []),
  ];
  return violations.length > 0 ? violations : { productId: barcode?.productId ?? productId, barcodeId: barcode?.id };
}

export function pathBetween(state: UnitsState, owners: ConversionOwners, from: number, to: number,
  { productId, barcodeId }: ResolutionContext): Step[] | undefined {
  const parentId = productId === undefined ? undefined : owners.product(productId)?.parentProductId;
  const levelOf = (entry: StoredConversion): Level | undefined => {
    switch (entry.scope) {
      case 'GLOBAL': return 'GLOBAL';
      case 'BARCODE': return barcodeId !== undefined && entry.barcodeId === barcodeId ? 'BARCODE' : undefined;
      case 'PRODUCT':
        if (entry.productId === undefined) {
          return undefined;
        }
        return entry.productId === productId ? 'PRODUCT' : entry.productId === parentId ? 'PARENT_PRODUCT' : undefined;
    }
  };
  const chosen = new Map<string, { conversion: StoredConversion; level: Level }>();
  for (const level of LEVELS) {
    for (const conversion of state.conversions.filter((entry) => levelOf(entry) === level)) {
      const pair = [conversion.fromUnitId, conversion.toUnitId].sort((left, right) => left - right).join('-');
      if (!chosen.has(pair)) {
        chosen.set(pair, { conversion, level });
      }
    }
  }
  const paths = new Map<number, Step[]>([[from, []]]);
  const queue = [from];
  while (queue.length > 0 && !paths.has(to)) {
    const unit = queue.shift() as number;
    for (const { conversion, level } of chosen.values()) {
      const inverse = conversion.toUnitId === unit;
      const next = inverse ? conversion.fromUnitId : conversion.toUnitId;
      if ((inverse || conversion.fromUnitId === unit) && !paths.has(next)) {
        paths.set(next, [...paths.get(unit) ?? [], { conversion, level, inverse }]);
        queue.push(next);
      }
    }
  }
  return paths.get(to);
}

/** A unit by id or abbreviation (API-C-9). */
function named(state: UnitsState, name: string | null) {
  return state.units.find(({ id, abbreviation }) => String(id) === name || abbreviation === name);
}

/** `GET /unit-conversions/resolve`. */
export function resolve(state: UnitsState, owners: ConversionOwners, unitRef: (id: number) => UnitRef,
  params: URLSearchParams): Response {
  const amount = Number(params.get('amount'));
  if (!AMOUNT.test(plainDecimal(amount))) {
    return invalid({ field: 'amount', code: 'AMOUNT' });
  }
  const [from, to] = [named(state, params.get('from')), named(state, params.get('to'))];
  if (from === undefined || to === undefined) {
    return invalid(...(from === undefined ? [{ field: 'from', code: 'UNIT_UNKNOWN' }] : []),
      ...(to === undefined ? [{ field: 'to', code: 'UNIT_UNKNOWN' }] : []));
  }
  const productId = params.get('productId');
  const context = contextOf(owners, productId === null ? undefined : Number(productId), params.get('barcode'));
  if (Array.isArray(context)) {
    return invalid(...context);
  }
  const steps = pathBetween(state, owners, from.id, to.id, context);
  if (steps === undefined) {
    const product = context.productId === undefined ? undefined : owners.product(context.productId);
    return problemWith(422, 'CONVERSION_NOT_FOUND', from.name, to.name, product?.name ?? '–');
  }
  const result = storedAmount(follow(steps, amount));
  if (result === undefined || (amount !== 0 && result === 0)) {
    return problemWith(422, 'CONVERSION_OUT_OF_RANGE', from.name, to.name);
  }
  return jsonResponse({ amount, fromUnit: unitRef(from.id), toUnit: unitRef(to.id), result,
    steps: steps.map(({ conversion, level, inverse }): ConversionStepResponse => ({
      conversionId: conversion.id, factor: conversion.factor, inverse, level,
      fromUnit: unitRef(inverse ? conversion.toUnitId : conversion.fromUnitId),
      toUnit: unitRef(inverse ? conversion.fromUnitId : conversion.toUnitId),
    })) });
}
