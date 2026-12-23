import {
  api, call, type ConversionCreateRequest, type ConversionResponse, type ConversionUpdateRequest, type UnitCreateRequest,
  type UnitResponse, type UnitUpdateRequest,
} from '@/api';

/** The resources of W07 under the names the page uses. */
export type Unit = UnitResponse;
export type UnitKind = UnitResponse['kind'];
export type Conversion = ConversionResponse;
export type ConversionScope = ConversionResponse['scope'];

/** What the conversion dialog edits: a conversion to change, or a new one with the unit it starts from, if any. */
export interface ConversionEntry {
  conversion?: Conversion;
  fromUnit?: Unit;
}

export function loadUnit(id: number, signal?: AbortSignal): Promise<Unit> {
  return call(api.getUnit({ path: { id }, signal }));
}

export function createUnit(body: UnitCreateRequest): Promise<Unit> {
  return call(api.createUnit({ body }));
}

export function updateUnit(id: number, body: UnitUpdateRequest): Promise<Unit> {
  return call(api.updateUnit({ path: { id }, body }));
}

export function deleteUnit(id: number, headers: Record<string, string>): Promise<unknown> {
  return call(api.deleteUnit({ path: { id }, headers }));
}

export function loadConversion(id: number, signal?: AbortSignal): Promise<Conversion> {
  return call(api.getUnitConversion({ path: { id }, signal }));
}

/** FM-U-1: the API creates global conversions; those of a product or barcode are maintained with the product. */
export function createConversion(body: ConversionCreateRequest): Promise<Conversion> {
  return call(api.createUnitConversion({ body }));
}

export function updateConversion(id: number, body: ConversionUpdateRequest): Promise<Conversion> {
  return call(api.updateUnitConversion({ path: { id }, body }));
}

export function deleteConversion(id: number, headers: Record<string, string>): Promise<unknown> {
  return call(api.deleteUnitConversion({ path: { id }, headers }));
}
