import {
  api, call, isApiError, type ConversionResolutionResponse, type NutritionOfAmountResponse,
} from '@/api';
import { loadAllPages } from '@/shared/list';
import type { Conversion } from '@/shared/units';

/** W04.3: the conversions of a product and what is computed with them. */
export type ConversionResult = ConversionResolutionResponse;
export type NutritionOfAmount = NutritionOfAmountResponse;

/** 422 (FM-U-4): no chain of conversions connects the units. */
export const CONVERSION_NOT_FOUND = 'CONVERSION_NOT_FOUND';
/** 422: the result is too large or too small to be stored. */
export const CONVERSION_OUT_OF_RANGE = 'CONVERSION_OUT_OF_RANGE';

/** The number of conversions of the product and of its barcodes. */
export async function countConversions(productId: number, signal: AbortSignal): Promise<number> {
  return (await call(api.listUnitConversions({ query: { productId, size: 1 }, signal }))).totalElements;
}

/** FM-P-4: the conversions the server keeps with the barcodes of a product. */
export function loadBarcodeConversions(productId: number, signal: AbortSignal): Promise<Conversion[]> {
  return loadAllPages((paging) => call(api.listUnitConversions({ query: { ...paging, productId, scope: 'BARCODE' }, signal })));
}

export interface ResolutionQuery {
  productId: number;
  amount: number;
  fromUnitId: string;
  toUnitId: string;
  /** The code of a barcode of the product. */
  barcode?: string | undefined;
}

/** FM-U-3: converts an amount for a product, with the path of the calculation. */
export function resolveConversion({ productId, amount, fromUnitId, toUnitId, barcode }: ResolutionQuery,
  signal: AbortSignal): Promise<ConversionResult> {
  return call(api.resolveUnitConversion({ query: { productId, amount, from: fromUnitId, to: toUnitId, barcode }, signal }));
}

/** FM-U-4: whether the server finds a way between two units for a product; a result out of range has one. */
export async function areConvertible(productId: number, fromUnitId: number, toUnitId: number, signal: AbortSignal):
  Promise<boolean> {
  try {
    await resolveConversion({ productId, amount: 1, fromUnitId: String(fromUnitId), toUnitId: String(toUnitId) }, signal);
    return true;
  } catch (error) {
    if (isApiError(error, CONVERSION_NOT_FOUND)) {
      return false;
    }
    if (isApiError(error, CONVERSION_OUT_OF_RANGE)) {
      return true;
    }
    throw error;
  }
}

/** FM-NU-5: the nutrition values of one of a unit. */
export function loadNutritionOfOne(productId: number, unitId: number, signal: AbortSignal): Promise<NutritionOfAmount> {
  return call(api.getProductNutrition({ path: { id: productId }, query: { amount: 1, unit: String(unitId) }, signal }));
}
