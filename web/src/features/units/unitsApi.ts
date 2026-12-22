import {
  api, call, type ConversionCreateRequest, type ConversionResponse, type ConversionUpdateRequest, type UnitCreateRequest,
  type UnitResponse, type UnitUpdateRequest,
} from '@/api';
import { conflictAtField } from '@/shared/form';
import { MAX_PAGE_SIZE } from '@/shared/list';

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

/** The codes of a value another unit already has (D31 b) and the fields they belong to. */
const TAKEN_VALUES = { NAME_NOT_UNIQUE: 'name', ABBREVIATION_NOT_UNIQUE: 'abbreviation' };

export function loadUnit(id: number, signal?: AbortSignal): Promise<Unit> {
  return call(api.getUnit({ path: { id }, signal }));
}

/** All units by name, active or not, page after page, so that none is missing from the choices. */
export async function loadAllUnits(signal?: AbortSignal): Promise<Unit[]> {
  /** By id: a unit that moved to the next page meanwhile comes twice. */
  const units = new Map<number, Unit>();
  for (let page = 0; ; page += 1) {
    const { content, totalElements } = await call(api.listUnits({
      query: { page, size: MAX_PAGE_SIZE, sort: ['name,asc'] }, signal }));
    content.forEach((unit) => units.set(unit.id, unit));
    if (content.length === 0 || (page + 1) * MAX_PAGE_SIZE >= totalElements) {
      return [...units.values()];
    }
  }
}

export function createUnit(body: UnitCreateRequest): Promise<Unit> {
  return conflictAtField(call(api.createUnit({ body })), TAKEN_VALUES);
}

export function updateUnit(id: number, body: UnitUpdateRequest): Promise<Unit> {
  return conflictAtField(call(api.updateUnit({ path: { id }, body })), TAKEN_VALUES);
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
