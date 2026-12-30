<script setup lang="ts">
import { computed } from 'vue';
import type { ImportQuestionResponse } from '@/api';
import type { FieldBinding } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { PREFILLED_FIELD_CLASS, UiDecimalField, UiSelectField, UiTextField, type FieldMessage } from '@/shared/ui';

/**
 * W26.3: one question of the preview in the form the server names. The proposal is marked as one until the user changes
 * it; so is an answer from an earlier import.
 */
const props = defineProps<{
  question: ImportQuestionResponse;
  binding: FieldBinding;
  /** The user has answered: the field holds no proposal. */
  isAnswered: boolean;
  /** What the preview says about the question as long as the proposal counts. */
  hints: readonly string[];
  /** What the last import said about the answer that is in the field. */
  messages: readonly FieldMessage[];
}>();
const { t } = useText();
const format = useFormat();

const isProposed = computed(() => !props.isAnswered && props.question.proposal !== undefined);

/** The proposal as the user reads it. */
const proposed = computed(() => {
  const { proposal, choices } = props.question;
  return choices.find(({ choice }) => choice === proposal)?.label ?? proposal ?? '';
});

const range = computed(() => {
  const { form, minimum, maximum } = props.question;
  return form === 'WHOLE_NUMBER' && minimum !== undefined && maximum !== undefined
    ? t('web.import.question.range', [format.number(minimum), format.number(maximum)]) : undefined;
});

const origin = computed(() => {
  if (isProposed.value) {
    return props.question.answeredBefore ? t('web.import.question.answeredBefore') : t('web.import.question.proposed');
  }
  if (!props.question.required && props.question.proposal !== undefined && props.binding.modelValue === '') {
    return t('web.import.question.emptyMeans', [proposed.value]);
  }
  return props.question.answeredBefore ? t('web.import.question.before', [proposed.value]) : undefined;
});

const hint = computed(() => [origin.value, range.value, ...(isProposed.value ? props.hints : [])]
  .filter((text) => text !== undefined).join(' ') || undefined);

const field = computed(() => ({
  ...(props.binding as FieldBinding<string>),
  label: props.question.text,
  required: props.question.required,
  errors: [...props.binding.errors, ...props.messages],
  class: { [PREFILLED_FIELD_CLASS]: isProposed.value },
  ...(hint.value === undefined ? {} : { hint: hint.value }),
}));
const options = computed(() => props.question.choices.map(({ choice, label }) => ({ value: choice, label })));
</script>

<template>
  <UiSelectField v-if="question.form === 'CHOICE'" v-bind="{ ...field,
    ...(question.proposal === undefined ? { placeholder: t('web.import.question.choose') } : {}) }"
    :options="options" />
  <UiDecimalField v-else-if="question.form === 'WHOLE_NUMBER'" v-bind="field" :fraction-digits="0"
    :min="question.minimum ?? 0" />
  <UiTextField v-else v-bind="field" autocomplete="off" />
</template>
