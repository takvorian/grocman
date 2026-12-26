import type { UnitResponse } from '@/api';
import type { Conversion } from '@/shared/units';
import type { Barcode } from './barcodesApi';
import { areConvertible } from './productConversionsApi';
import type { Product } from './productsApi';

/** Why a barcode has no conversion (FM-P-4, D40 (e)). `OUTDATED`: it should have one, and gets it when it is saved. */
export type NoConversionReason = 'NO_CONTENT' | 'SAME_UNIT' | 'MEASURE' | 'NO_PACKAGE_UNIT' | 'OUTDATED';

/** A barcode with the conversion the server keeps with it, or why there is none. */
export type BarcodeRow = Barcode & { conversion?: Conversion | undefined; reason?: NoConversionReason | undefined };

interface Identified { readonly id: number }
type WithUnit = { readonly unit?: Identified | undefined };
/** The units of a product, saved or as its form has them. */
export type PackageUnits = { readonly purchaseUnit?: Identified | undefined; readonly stockUnit: Identified };

const MEASURES: readonly UnitResponse['kind'][] = ['WEIGHT', 'VOLUME', 'KITCHEN'];

/**
 * That there is no conversion says the server; the reason follows from the units of the product and of the content, with
 * the kinds the units have now. The server looks at the kinds only when the product or the barcode is saved: where they
 * would allow a conversion today, a kind was changed since.
 */
export function reasonOf({ unit }: WithUnit, { purchaseUnit, stockUnit }: PackageUnits, units: readonly UnitResponse[]):
  NoConversionReason {
  if (unit === undefined) {
    return 'NO_CONTENT';
  }
  const packageUnit = purchaseUnit ?? stockUnit;
  if (unit.id === packageUnit.id) {
    return 'SAME_UNIT';
  }
  const kind = units.find(({ id }) => id === packageUnit.id)?.kind;
  if (purchaseUnit === undefined) {
    return kind === 'PACKAGE' ? 'OUTDATED' : 'NO_PACKAGE_UNIT';
  }
  return kind !== undefined && MEASURES.includes(kind) ? 'MEASURE' : 'OUTDATED';
}

export function barcodeRows(barcodes: readonly Barcode[], conversions: readonly Conversion[], product: Product,
  units: readonly UnitResponse[]): BarcodeRow[] {
  return barcodes.map((barcode) => {
    const conversion = conversions.find((entry) => entry.barcode?.id === barcode.id);
    return { ...barcode, conversion, reason: conversion === undefined ? reasonOf(barcode, product, units) : undefined };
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
