import type { SettingChangeRequest, SettingResponse } from '@/api';
import { fitsApiNumber, fromApiNumber, integerDigitsOf, isCanonicalDecimal, toApiNumber } from '@/shared/format';

/** The value types of settings (backend SettingCodecs, FM-SET). */
export type SettingType = SettingResponse['type'];
/** A setting's value as the API carries it. */
export type ApiSettingValue = NonNullable<SettingResponse['value']>;
/** A setting's value as its field edits it: text (also numbers as canonical decimals), a flag or a set of values. */
export type EditorValue = string | boolean | string[];

/** Why a value cannot be sent; the field shows the text `web.settings.invalid.<reason>`. */
export type EditorProblem = 'required' | 'number' | 'wholeNumber' | 'tooManyDigits' | 'notExact';

/**
 * The most digits before the decimal point of an INTEGER or DECIMAL setting: a JSON number (a double) carries 15
 * digits exactly; a longer value would be changed on the way, so it is refused, never rounded (W00.7).
 */
export const MAX_INTEGER_DIGITS = 15;

const NUMBER_TYPES: readonly SettingType[] = ['INTEGER', 'DECIMAL'];
/** Types whose field may not stay empty (an empty text is a value of its own). */
const VALUE_REQUIRED: readonly SettingType[] = ['INTEGER', 'DECIMAL', 'TIME_OF_DAY', 'TIME_ZONE', 'CURRENCY',
  'CHOICE', 'ENUM'];
const WHOLE_NUMBER = /^-?\d+$/;

/** The field's value for an API value; `undefined` (nothing stored, no default) is the empty value of the type. */
export function toEditor(type: SettingType, value: SettingResponse['value']): EditorValue {
  switch (type) {
    case 'BOOLEAN':
      return value === true;
    case 'ENUM_SET':
      return Array.isArray(value) ? value.map(String) : [];
    case 'INTEGER':
    case 'DECIMAL':
      return typeof value === 'number' ? fromApiNumber(value) : '';
    default:
      return typeof value === 'string' ? value : '';
  }
}

/** What the field shows when nothing is changed: the stored value, else the default. */
export function currentEditorValue(entry: SettingResponse): EditorValue {
  return toEditor(entry.type, entry.value ?? entry.defaultValue);
}

/** Whether the field's value cannot be sent as it is (checked before saving; the server checks the rest). */
export function editorProblem(type: SettingType, value: EditorValue): EditorProblem | undefined {
  if (VALUE_REQUIRED.includes(type) && value === '') {
    return 'required';
  }
  if (!NUMBER_TYPES.includes(type) || typeof value !== 'string') {
    return undefined;
  }
  return numberProblem(type, value);
}

function numberProblem(type: SettingType, value: string): EditorProblem | undefined {
  if (!isCanonicalDecimal(value)) {
    return 'number';
  }
  if (type === 'INTEGER' && !WHOLE_NUMBER.test(value)) {
    return 'wholeNumber';
  }
  if (integerDigitsOf(value) > MAX_INTEGER_DIGITS) {
    return 'tooManyDigits';
  }
  return fitsApiNumber(value) ? undefined : 'notExact';
}

/** The API value of a field's value (without problem, see {@link editorProblem}). */
export function toApiValue(type: SettingType, value: EditorValue): ApiSettingValue {
  if (NUMBER_TYPES.includes(type) && typeof value === 'string') {
    return toApiNumber(value) ?? 0;
  }
  return Array.isArray(value) ? [...value] : value;
}

export function sameEditorValue(left: EditorValue, right: EditorValue): boolean {
  if (Array.isArray(left) && Array.isArray(right)) {
    return left.length === right.length && left.every((value, index) => value === right[index]);
  }
  return left === right;
}

/** One entry of `PUT /settings`: the version read with the setting (absent when it had none, API-C-6). */
export function changeOf(entry: SettingResponse, value: ApiSettingValue | null): SettingChangeRequest {
  return { key: entry.key, value, ...(entry.version === undefined ? {} : { version: entry.version }) };
}
