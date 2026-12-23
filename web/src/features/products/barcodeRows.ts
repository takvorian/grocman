import type { Conversion } from '@/shared/units';
import type { Barcode } from './barcodesApi';
import { areConvertible } from './productConversionsApi';
import type { Product } from './productsApi';

/** Why the content of a barcode is no conversion (FM-P-4, D40 (e)). */
export type NoConversionReason = 'NO_CONTENT' | 'SAME_UNIT' | 'MEASURE' | 'NO_PACKAGE_UNIT';

/** A barcode with the conversion the server keeps with it, or why there is none. */
export type BarcodeRow = Barcode & { conversion?: Conversion | undefined; reason?: NoConversionReason | undefined };

/**
 * That there is no conversion says the server; the reason follows from the units of the product and of the content: only
 * a purchase unit that is a measure, or a stock unit that is no package unit in place of a missing one, is left.
 */
function reasonOf({ unit }: Barcode, { purchaseUnit, stockUnit }: Product): NoConversionReason {
  if (unit === undefined) {
    return 'NO_CONTENT';
  }
  if (unit.id === (purchaseUnit ?? stockUnit).id) {
    return 'SAME_UNIT';
  }
  return purchaseUnit === undefined ? 'NO_PACKAGE_UNIT' : 'MEASURE';
}

export function barcodeRows(barcodes: readonly Barcode[], conversions: readonly Conversion[], product: Product): BarcodeRow[] {
  return barcodes.map((barcode) => {
    const conversion = conversions.find((entry) => entry.barcode?.id === barcode.id);
    return { ...barcode, conversion, reason: conversion === undefined ? reasonOf(barcode, product) : undefined };
  });
}

/**
 * D40 (e): whether the content of a barcode cannot be told in the stock unit, because the product has neither a purchase
 * unit nor a conversion of its own. The server is asked once per unit.
 */
export async function lacksConversion(rows: readonly BarcodeRow[], { id, stockUnit }: Product, signal: AbortSignal):
  Promise<boolean> {
  const unitIds = new Set(rows.filter(({ reason }) => reason === 'NO_PACKAGE_UNIT').map(({ unit }) => unit?.id)
    .filter((unitId) => unitId !== undefined));
  const convertible = await Promise.all([...unitIds].map((unitId) => areConvertible(id, unitId, stockUnit.id, signal)));
  return convertible.includes(false);
}
