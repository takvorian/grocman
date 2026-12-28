<script setup lang="ts">
import { computed } from 'vue';
import { useText } from '@/shared/i18n';
import { FieldErrors, UiButton, UiCheckbox, type ChoiceOption } from '@/shared/ui';
import { useSettingHint } from './settingHint';
import type { EditorValue } from './settingValues';
import { settingFieldId, type SettingEntry } from './useSettingEntries';

/**
 * One setting as a row of `<SettingTable>`: its name with help, default and "reset", and a check box for each value it
 * allows; the cell of any other value is empty.
 */
const props = defineProps<{ entry: SettingEntry; columns: readonly ChoiceOption[] }>();
const emit = defineEmits<{ input: [value: EditorValue]; reset: [] }>();
const { t } = useText();
const { hint, isResettable } = useSettingHint(() => props.entry);

const id = computed(() => settingFieldId(props.entry.setting.key));
const label = computed(() => t(props.entry.texts.label));
const errorsId = computed(() => `${id.value}-errors`);
const isInvalid = computed(() => props.entry.errors.length > 0);
const chosen = computed(() => (Array.isArray(props.entry.input) ? props.entry.input : []));

const allowed = computed(() => props.entry.setting.allowedValues ?? []);

/** The first box has the id of the setting: a refusal leads there. */
function boxId(value: string): string {
  const [first] = props.columns.filter((column) => allowed.value.includes(column.value));
  return value === first?.value ? id.value : `${id.value}-${value}`;
}

function choose(value: string, isChosen: boolean): void {
  const others = chosen.value.filter((other) => other !== value);
  const kept = isChosen ? [...others, value] : others;
  // in the order of the contract; a value that has no box here stays chosen
  emit('input', [...allowed.value.filter((known) => kept.includes(known)),
    ...kept.filter((other) => !allowed.value.includes(other))]);
}
</script>

<template>
  <tr class="setting-row">
    <th scope="row" :aria-labelledby="`${id}-label`">
      <span :id="`${id}-label`" class="setting-row__label">{{ label }}</span>
      <small class="setting-row__help">{{ hint }}</small>
      <small v-if="entry.resetRequested" class="setting-row__help">{{ t('web.settings.resetPending') }}</small>
      <FieldErrors :id="errorsId" :errors="entry.errors" />
      <UiButton v-if="entry.setting.changeable && isResettable" variant="quiet" icon="reload"
        :label="t('web.settings.reset')" :aria-label="t('web.settings.resetOf', [label])" @click="emit('reset')" />
    </th>
    <td v-for="column in columns" :key="column.value">
      <template v-if="!allowed.includes(column.value)" />
      <UiCheckbox v-else-if="entry.setting.changeable" :id="boxId(column.value)" class="setting-row__box" label-hidden
        :label="t('web.settings.tableCell', [label, column.label])" :model-value="chosen.includes(column.value)"
        :invalid="isInvalid" :described-by="isInvalid ? errorsId : undefined"
        @update:model-value="choose(column.value, $event)" />
      <template v-else>{{ chosen.includes(column.value) ? t('web.settings.yes') : t('web.settings.no') }}</template>
    </td>
  </tr>
</template>

<style scoped>
.setting-row th,
.setting-row td {
  padding: var(--app-space-2);
  font-weight: 400;
  text-align: start;
  vertical-align: top;
  border-bottom: 1px solid var(--app-border);
}

.setting-row td {
  text-align: center;
}

.setting-row__label {
  display: block;
  font-weight: 600;
}

.setting-row__help {
  display: block;
  color: var(--app-text-muted);
  font-size: 0.8125rem;
}

.setting-row__box {
  align-items: center;
}
</style>
