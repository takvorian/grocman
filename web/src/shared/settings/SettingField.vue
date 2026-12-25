<script setup lang="ts">
import { computed } from 'vue';
import { useText } from '@/shared/i18n';
import {
  UiButton, UiCheckbox, UiComboField, UiDecimalField, UiMultiSelect, UiSelectField, UiTextField, UiTimeField,
} from '@/shared/ui';
import { useSettingDisplay } from './settingDisplay';
import { toEditor, type EditorValue, type SettingType } from './settingValues';
import { settingFieldId, type SettingEntry } from './useSettingEntries';

/**
 * FM-SET: one setting as a field of its type, with its help text, its default and "reset to default" (below the
 * field). A setting the user may not change is shown as text (read-only). One that names a record is a choice.
 */
const props = defineProps<{ entry: SettingEntry; readonly: boolean }>();
const emit = defineEmits<{ input: [value: EditorValue]; reset: [] }>();
const { t } = useText();
const display = useSettingDisplay();

/** DECIMAL settings: the field accepts as many decimals as the server checks (the contract does not say how many). */
const DECIMAL_DIGITS = 6;
const CHOICES: readonly SettingType[] = ['ENUM', 'CHOICE'];
const FIELDS_WITHOUT_HINT: readonly SettingType[] = ['BOOLEAN', 'ENUM', 'CHOICE', 'ENUM_SET'];

const setting = computed(() => props.entry.setting);
const id = computed(() => settingFieldId(setting.value.key));
const label = computed(() => t(props.entry.texts.label));
const options = computed(() => props.entry.choices ?? display.options(setting.value, props.entry.input));
const isChoice = computed(() => props.entry.choices !== undefined || CHOICES.includes(setting.value.type));
const defaultValue = computed(() => toEditor(setting.value.type, setting.value.defaultValue));
const hasDefault = computed(() => setting.value.defaultValue !== undefined);
const hint = computed(() => (hasDefault.value
  ? t('web.settings.helpWithDefault', [t(props.entry.texts.help), textOf(defaultValue.value)])
  : t(props.entry.texts.help)));
/** A value as text: the record it names, else as its type says. */
function textOf(value: EditorValue): string {
  const { choices } = props.entry;
  return choices === undefined ? display.text(setting.value, value)
    : choices.find((choice) => choice.value === value)?.label ?? '';
}

/** "Reset" is offered while a value of its own is stored (and not already being reset) or typed. */
const resettable = computed(() => hasDefault.value && !props.readonly && ((setting.value.value !== undefined
  && !props.entry.resetRequested) || JSON.stringify(props.entry.input) !== JSON.stringify(defaultValue.value)));

/** Fields without a hint of their own (check box, choices) get the help text below them. */
const helpBelow = computed(() => isChoice.value || FIELDS_WITHOUT_HINT.includes(setting.value.type));

const text = computed({
  get: () => (typeof props.entry.input === 'string' ? props.entry.input : ''),
  set: (value: string) => emit('input', value),
});
const flag = computed({
  get: () => props.entry.input === true,
  set: (value: boolean) => emit('input', value),
});
const chosen = computed({
  get: () => (Array.isArray(props.entry.input) ? props.entry.input : []),
  set: (value: readonly string[]) => emit('input', [...value]),
});
</script>

<template>
  <div class="setting-field">
    <div v-if="readonly" class="setting-field__control">
      <span :id="id" class="setting-field__label">{{ label }}</span>
      <p class="setting-field__value">{{ textOf(entry.input) }}</p>
      <small class="setting-field__help">{{ hint }}</small>
    </div>
    <div v-else class="setting-field__control">
      <UiCheckbox v-if="setting.type === 'BOOLEAN'" :id="id" v-model="flag" :label="label" :errors="entry.errors" />
      <UiSelectField v-else-if="isChoice" :id="id" v-model="text"
        :label="label" :options="options" :errors="entry.errors" />
      <UiMultiSelect v-else-if="setting.type === 'ENUM_SET'" :id="id" v-model="chosen" :label="label"
        :options="options" :errors="entry.errors" />
      <UiDecimalField v-else-if="setting.type === 'INTEGER' || setting.type === 'DECIMAL'" :id="id" v-model="text"
        :label="label" :fraction-digits="setting.type === 'INTEGER' ? 0 : DECIMAL_DIGITS" :errors="entry.errors"
        :hint="hint" />
      <UiTimeField v-else-if="setting.type === 'TIME_OF_DAY'" :id="id" v-model="text" :label="label"
        :errors="entry.errors" :hint="hint" />
      <UiComboField v-else-if="setting.type === 'TIME_ZONE' || setting.type === 'CURRENCY'" :id="id" v-model="text"
        :label="label" :options="options" :errors="entry.errors" :hint="hint" />
      <UiTextField v-else :id="id" v-model="text" :label="label" :errors="entry.errors" :hint="hint" />
      <small v-if="helpBelow" class="setting-field__help">
        {{ hint }}
      </small>
      <small v-if="entry.resetRequested" class="setting-field__help">{{ t('web.settings.resetPending') }}</small>
      <!-- below the field, so that the field keeps its width when the button comes and goes -->
      <UiButton v-if="resettable" class="setting-field__reset" variant="quiet" icon="reload"
        :label="t('web.settings.reset')" :aria-label="t('web.settings.resetOf', [label])" @click="emit('reset')" />
    </div>
  </div>
</template>

<style scoped>
.setting-field__control {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-1);
  max-width: 32rem;
}

.setting-field__label {
  font-size: 0.875rem;
  color: var(--app-text-muted);
}

.setting-field__value {
  margin: 0;
}

.setting-field__help {
  color: var(--app-text-muted);
  font-size: 0.8125rem;
}

.setting-field__reset {
  align-self: flex-start;
}
</style>
