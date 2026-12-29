<script setup lang="ts">
import { computed } from 'vue';
import type { FieldBinding } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { useText, textKey, type TextKey } from '@/shared/i18n';
import { UiDateField, UiRadioGroup } from '@/shared/ui';
import type { DueDateRule } from './dueDateChoice';

/** W20.3, FM-BK-14: the earliest, the latest or an own due date, with the dates of the server's preview (`useDueDateChoice`). */
const props = defineProps<{
  rule: FieldBinding<string>;
  /** The binding of the date; it may carry `class` and `hint` (the marks of a proposal). */
  date: FieldBinding<string>;
  earliest: string | undefined;
  latest: string | undefined;
  /** D35: a product that never expires takes only a date one of its entries has already. */
  withoutOwn?: boolean;
}>();
const { t } = useText();
const format = useFormat();
interface Choice {
  readonly value: DueDateRule;
  readonly label: TextKey;
  readonly date?: string | undefined;
}
const choices = computed<readonly Choice[]>(() => [
  { value: 'EARLIEST', label: textKey('web.booking.date.earliest'), date: props.earliest },
  { value: 'LATEST', label: textKey('web.booking.date.latest'), date: props.latest },
  ...(props.withoutOwn ? [] : [{ value: 'OWN', label: textKey('web.booking.date.own') } as const]),
]);
</script>

<template>
  <UiRadioGroup v-bind="rule" :label="t('web.booking.date.choice')" :options="choices">
    <template #option="{ option }">
      {{ option.date === undefined ? t(option.label) : t('web.booking.date.ofChoice', [t(option.label), format.date(option.date)]) }}
    </template>
  </UiRadioGroup>
  <UiDateField v-if="!withoutOwn" v-bind="date" :label="t('web.booking.date.due')" :required="rule.modelValue === 'OWN'" />
</template>
