import { computed, type ComputedRef } from 'vue';
import { useText } from '@/shared/i18n';
import { useSettingDisplay } from './settingDisplay';
import { toEditor, type EditorValue } from './settingValues';
import type { SettingEntry } from './useSettingEntries';

export interface SettingHint {
  /** The help text of the setting with its default. */
  readonly hint: ComputedRef<string>;
  /** "Reset" is offered while a value of its own is stored (and not already being reset) or typed. */
  readonly isResettable: ComputedRef<boolean>;
  /** A value as text: the records it names, else as its type says. */
  readonly textOf: (value: EditorValue) => string;
}

/** FM-SET: what every way of showing a setting says about it: help, default, whether it can be reset. */
export function useSettingHint(entry: () => SettingEntry): SettingHint {
  const { t } = useText();
  const display = useSettingDisplay();
  const hasDefault = computed(() => entry().setting.defaultValue !== undefined);
  const defaultValue = computed(() => toEditor(entry(), entry().setting.defaultValue));

  function textOf(value: EditorValue): string {
    const { choices, setting } = entry();
    if (choices === undefined || (Array.isArray(value) && value.length === 0)) {
      return display.text(setting, value);
    }
    return choices.filter((choice) => [value].flat().includes(choice.value)).map(({ label }) => label).join(', ');
  }

  return {
    textOf,
    hint: computed(() => (hasDefault.value
      ? t('web.settings.helpWithDefault', [t(entry().texts.help), textOf(defaultValue.value)])
      : t(entry().texts.help))),
    isResettable: computed(() => hasDefault.value && ((entry().setting.value !== undefined && !entry().resetRequested)
      || JSON.stringify(entry().input) !== JSON.stringify(defaultValue.value))),
  };
}
