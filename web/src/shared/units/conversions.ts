import {
  api, call, type ConversionCreateRequest, type ConversionResponse, type ConversionUpdateRequest, type Ref as RecordRef,
  type UnitResponse,
} from '@/api';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { FACTOR_FRACTION_DIGITS } from './limits';

/** FM-U: the conversions as the pages of the units (W07) and of a product (W04.3) show and edit them. */
export type Conversion = ConversionResponse;
export type ConversionScope = ConversionResponse['scope'];

/** A unit a new conversion can start with; an inactive one is dropped (D31 g). */
export type StartUnit = Pick<UnitResponse, 'id' | 'name' | 'abbreviation' | 'active'>;

/** What the conversion dialog edits: a conversion to change, or a new one with the units it starts from, if any. */
export interface ConversionEntry {
  conversion?: Conversion;
  fromUnit?: StartUnit | undefined;
  toUnit?: StartUnit | undefined;
  /** FM-U-1: the product a new conversion belongs to; without it the conversion is global. */
  product?: RecordRef;
}

export function loadConversion(id: number, signal?: AbortSignal): Promise<Conversion> {
  return call(api.getUnitConversion({ path: { id }, signal }));
}

export function createConversion(body: ConversionCreateRequest): Promise<Conversion> {
  return call(api.createUnitConversion({ body }));
}

export function updateConversion(id: number, body: ConversionUpdateRequest): Promise<Conversion> {
  return call(api.updateUnitConversion({ path: { id }, body }));
}

export function deleteConversion(id: number, headers: Record<string, string>): Promise<unknown> {
  return call(api.deleteUnitConversion({ path: { id }, headers }));
}

type Sides = Pick<Conversion, 'fromUnit' | 'toUnit' | 'factor'>;

/** FM-U-1: a conversion as it is read, "1 Package = 500 g", as a whole and by its sides. */
export function useConversionText() {
  const { t } = useText();
  const format = useFormat();
  const from = ({ fromUnit }: Sides): string => format.amount(1, fromUnit.name);
  /** With every decimal the factor has (up to six), never rounded to nothing. */
  const to = ({ factor, toUnit }: Sides): string => format.amount(factor, toUnit.abbreviation, FACTOR_FRACTION_DIGITS);
  return { from, to, equation: (sides: Sides): string => t('web.units.conversions.equation', [from(sides), to(sides)]) };
}
