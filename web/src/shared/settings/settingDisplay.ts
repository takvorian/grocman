import type { SettingResponse } from '@/api';
import { currencyName, isCanonicalDecimal, knownCurrencies, knownTimeZones, useFormat } from '@/shared/format';
import {
  DECLARED_ENUMS, enumKey, useText, type DeclaredEnum, type EnumValue, type TextKey,
} from '@/shared/i18n';
import type { ChoiceOption } from '@/shared/ui';
import type { EditorValue } from './settingValues';

function isDeclared(enumName: string | undefined): enumName is DeclaredEnum {
  return enumName !== undefined && Object.hasOwn(DECLARED_ENUMS, enumName);
}

const ENUM_TYPES: readonly SettingResponse['type'][] = ['ENUM', 'ENUM_SET'];

function enumValuesOf(setting: SettingResponse): unknown[] {
  return [...(setting.allowedValues ?? []), setting.value, setting.defaultValue].flat()
    .filter((value) => value !== undefined);
}

/**
 * Whether the web app can label every value of an enum setting: its enum is declared in shared/i18n/dynamicKeys.ts
 * (checked against the texts by the key-consistency test) and knows all values the server sends. A setting it cannot
 * label is treated like a setting without texts: not shown, never a raw key or a key built from data.
 */
export function knowsValues(setting: SettingResponse): boolean {
  if (!ENUM_TYPES.includes(setting.type)) {
    return true;
  }
  const { enumName } = setting;
  if (!isDeclared(enumName)) {
    return false;
  }
  const declared: readonly string[] = DECLARED_ENUMS[enumName];
  return enumValuesOf(setting).every((value) => typeof value === 'string' && declared.includes(value));
}

/** The label of a value of a known enum (see {@link knowsValues}): `common.enum.<EnumName>.<VALUE>`. */
function enumLabelKey(enumName: string | undefined, value: string): TextKey {
  if (!isDeclared(enumName)) {
    throw new Error(`Enum not declared in dynamicKeys.ts: ${String(enumName)}`);
  }
  return enumKey(enumName, value as EnumValue<typeof enumName>);
}

/** Values plus the ones the list must hold even if the browser does not know them (stored, default, typed). */
function withValues(values: readonly string[], extra: readonly unknown[]): string[] {
  const strings = extra.filter((value): value is string => typeof value === 'string' && value !== '');
  return [...new Set([...values, ...strings])].sort();
}

/** The options and the shown text of setting values, in the current language. */
export function useSettingDisplay() {
  const { t, locale } = useText();
  const format = useFormat();

  function enumLabel(enumName: string | undefined, value: string): string {
    const key = enumLabelKey(enumName, value);
    return t(key);
  }

  function currencyLabel(code: string): string {
    const name = currencyName(locale.value, code);
    return name === code ? code : t('web.settings.currencyOption', [code, name]);
  }

  /** The choices of a setting (enum labels, currencies with their names, time zones as they are). */
  function options(setting: SettingResponse, input: EditorValue): ChoiceOption[] {
    const allowed = setting.allowedValues ?? [];
    switch (setting.type) {
      case 'ENUM':
      case 'ENUM_SET':
        return allowed.map((value) => ({ value, label: enumLabel(setting.enumName, value) }));
      case 'TIME_ZONE':
        return withValues(knownTimeZones(), [setting.value, setting.defaultValue, input])
          .map((value) => ({ value, label: value }));
      case 'CURRENCY':
        return withValues(knownCurrencies(), [setting.value, setting.defaultValue, input])
          .map((value) => ({ value, label: currencyLabel(value) }));
      default:
        // CHOICE: fixed, language-independent values shown as they are (backend SettingCodecs.choice).
        return allowed.map((value) => ({ value, label: value }));
    }
  }

  /** A value as text (read-only entries, the default): labelled, formatted, never raw enum values. */
  function text(setting: SettingResponse, value: EditorValue): string {
    if (typeof value === 'boolean') {
      return value ? t('web.settings.yes') : t('web.settings.no');
    }
    if (Array.isArray(value)) {
      return value.length === 0 ? t('web.settings.noneChosen')
        : value.map((entry) => enumLabel(setting.enumName, entry)).join(', ');
    }
    if (value === '') {
      return t('web.settings.empty');
    }
    switch (setting.type) {
      case 'ENUM':
        return enumLabel(setting.enumName, value);
      case 'CURRENCY':
        return currencyLabel(value);
      case 'INTEGER':
      case 'DECIMAL':
        return isCanonicalDecimal(value) ? format.number(value) : value;
      default:
        return value;
    }
  }

  return { options, text };
}
