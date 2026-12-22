import type { UnitCreateRequest } from '@/api';
import { maxLength, required, type FormRules, type Validator } from '@/shared/form';
import { textKey } from '@/shared/i18n';
import { UNIT_ABBREVIATION_MAX_LENGTH, UNIT_DESCRIPTION_MAX_LENGTH, UNIT_NAME_MAX_LENGTH } from './limits';
import type { Unit, UnitKind } from './unitsApi';

/** W07.1: the values of a unit as its form edits them (dialog and panel); selections hold strings. */
export interface UnitForm {
  name: string;
  namePlural: string;
  abbreviation: string;
  /** `''` until one is chosen for a new unit. */
  kind: UnitKind | '';
  decimals: string;
  description: string;
  active: boolean;
}

export const NEW_UNIT: UnitForm = {
  name: '', namePlural: '', abbreviation: '', kind: '', decimals: '0', description: '', active: true,
};

const DIGITS_ONLY = /^[0-9]+$/;

/** D31 h: digits only would name a unit by its id; compared as the server does (full-width digits count too). */
const notNumeric: Validator = (value) => (typeof value === 'string' && DIGITS_ONLY.test(value.normalize('NFKD').trim())
  ? { code: 'ABBREVIATION_NUMERIC', key: textKey('web.units.unit.abbreviationNumeric') } : undefined);

export const UNIT_RULES: FormRules = {
  name: [required(), maxLength(UNIT_NAME_MAX_LENGTH)],
  namePlural: [required(), maxLength(UNIT_NAME_MAX_LENGTH)],
  abbreviation: [required(), maxLength(UNIT_ABBREVIATION_MAX_LENGTH), notNumeric],
  kind: [required()],
  decimals: [required()],
  description: [maxLength(UNIT_DESCRIPTION_MAX_LENGTH)],
};

export function unitValues(unit: Unit): UnitForm {
  return {
    name: unit.name, namePlural: unit.namePlural, abbreviation: unit.abbreviation, kind: unit.kind,
    decimals: String(unit.decimals), description: unit.description ?? '', active: unit.active,
  };
}

/** The request of the values; the rules have made sure that a kind is chosen. An empty description is left out. */
export function unitBody(values: UnitForm): UnitCreateRequest {
  return {
    name: values.name.trim(), namePlural: values.namePlural.trim(), abbreviation: values.abbreviation.trim(),
    kind: values.kind as UnitKind, decimals: Number(values.decimals),
    description: values.description.trim() || undefined, active: values.active,
  };
}
