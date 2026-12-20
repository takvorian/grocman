import type { SettingResponse } from '@/api';
import { currencyName, isCanonicalDecimal, knownCurrencies, knownTimeZones, useFormat } from '@/shared/format';
import {
  DECLARED_ENUMS, enumKey, useText, type DeclaredEnum, type EnumValue, type TextKey,
} from '@/shared/i18n';
import type { ChoiceOption } from '@/shared/ui';
import type { EditorValue } from './settingValues';

function isDeclared(enumName: string): enumName is DeclaredEnum {
  return Object.hasOwn(DECLARED_ENUMS, enumName);
}

/**
 * The label of an enum value: `common.enum.<EnumName>.<VALUE>` (CLAUDE.md), never the raw value. Enums of the general
 * settings are declared in shared/i18n/dynamicKeys.ts (checked by the key-consistency test); an enum of a setting the
 * web app does not know yet still gets its server text, which the server delivers with every `common.*` text.
 */
export function enumLabelKey(enumName: string | undefined, value: string): TextKey {
  if (enumName !== undefined && isDeclared(enumName)) {
    return enumKey(enumName, value as EnumValue<typeof enumName>);
  }
  return `common.enum.${enumName ?? ''}.${value}` as TextKey;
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
