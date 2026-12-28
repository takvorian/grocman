import type { SettingChangeRequest, SettingResponse } from '@/api';
import { fitsApiNumber, fromApiNumber, integerDigitsOf, isCanonicalDecimal, toApiNumber } from '@/shared/format';

/** The value types of settings (backend SettingCodecs, FM-SET). */
export type SettingType = SettingResponse['type'];
/** A setting's value as the API carries it. */
export type ApiSettingValue = NonNullable<SettingResponse['value']>;
/** A setting's value as its field edits it: text (also numbers as canonical decimals), a flag or a set of values. */
export type EditorValue = string | boolean | string[];
/**
 * How a value is edited where the contract's type alone does not say it. `ids`: a TEXT that lists the ids of records
 * (`3,17`, backend SettingCodecs.ids) is a set of ids. `inverted`: an ENUM_SET that names what is not wanted is edited
 * as what is wanted, i.e. the allowed values it does not name.
 */
export type SettingEditing = 'plain' | 'ids' | 'inverted';
/** What the conversions between the API's and the field's value need to know of a setting. */
export interface EditedSetting {
  readonly setting: Pick<SettingResponse, 'type' | 'allowedValues'>;
  readonly editing: SettingEditing;
}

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

const ID_SEPARATOR = ',';

/** Ids in the order the server stores them, so that the order of choosing is no change. */
function sortedIds(ids: readonly string[]): string[] {
  return [...ids].sort((left, right) => Number(left) - Number(right));
}

/** What is allowed and not named, in the order of the contract. */
function restOf({ setting }: EditedSetting, named: readonly string[]): string[] {
  return (setting.allowedValues ?? []).filter((value) => !named.includes(value));
}

/** The field's value for an API value; `undefined` (nothing stored, no default) is the empty value of the type. */
export function toEditor(edited: EditedSetting, value: SettingResponse['value']): EditorValue {
  const plain = plainEditorValue(edited.setting.type, value);
  if (edited.editing === 'ids' && typeof plain === 'string') {
    return sortedIds(plain.split(ID_SEPARATOR).filter((id) => id !== ''));
  }
  return edited.editing === 'inverted' && Array.isArray(plain) ? restOf(edited, plain) : plain;
}

function plainEditorValue(type: SettingType, value: SettingResponse['value']): EditorValue {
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
export function currentEditorValue(edited: EditedSetting & { readonly setting: SettingResponse }): EditorValue {
  return toEditor(edited, edited.setting.value ?? edited.setting.defaultValue);
}

/** A field's value as it is kept: sets of ids in one order, whatever the order of choosing. */
export function keptEditorValue({ editing }: EditedSetting, value: EditorValue): EditorValue {
  return editing === 'ids' && Array.isArray(value) ? sortedIds(value) : value;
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
export function toApiValue(edited: EditedSetting, value: EditorValue): ApiSettingValue {
  if (NUMBER_TYPES.includes(edited.setting.type) && typeof value === 'string') {
    return toApiNumber(value) ?? 0;
  }
  if (!Array.isArray(value)) {
    return value;
  }
  if (edited.editing === 'ids') {
    return value.join(ID_SEPARATOR);
  }
  return edited.editing === 'inverted' ? restOf(edited, value) : [...value];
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
