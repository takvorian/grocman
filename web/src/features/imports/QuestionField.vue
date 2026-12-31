<script lang="ts">
/** What the last import said at a question. */
export interface SaidOfAnswer {
  /** About the answer that is in the field. */
  present: readonly FieldMessage[];
  /** About another answer than the one in the field. */
  earlier: readonly string[];
  /** The answer `earlier` is about, where the page knows it. */
  sent: string | undefined;
}
</script>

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
  said: SaidOfAnswer;
  /** The language of the server's texts, where it is not that of the page. */
  textLanguage: string | undefined;
}>();
const { t } = useText();
const format = useFormat();

const isProposed = computed(() => !props.isAnswered && props.question.proposal !== undefined);

/** An answer as the user reads it. */
const readable = (answer: string | undefined): string =>
  props.question.choices.find(({ choice }) => choice === answer)?.label ?? answer ?? '';
const proposed = computed(() => readable(props.question.proposal));

/** A message about another answer than the one in the field must not look like one about the input. */
const earlier = computed(() => props.said.earlier.map((message) => (props.said.sent === undefined
  ? t('web.import.question.saidOfEarlier', [message])
  : t('web.import.question.saidOf', [readable(props.said.sent), message]))));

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

/** The page's own hint and that of the server, each in its language. */
const ownHint = computed(() => [...earlier.value, origin.value, range.value].filter((text) => text !== undefined).join(' '));
const serverHint = computed(() => (isProposed.value ? props.hints.join(' ') : ''));
const hint = computed(() => [ownHint.value, serverHint.value].filter((text) => text !== '').join(' ') || undefined);

const field = computed(() => ({
  ...(props.binding as FieldBinding<string>),
  label: props.question.text,
  labelLang: props.textLanguage,
  required: props.question.required,
  errors: [...props.binding.errors, ...props.said.present],
  class: { [PREFILLED_FIELD_CLASS]: isProposed.value },
  ...(hint.value === undefined ? {} : { hint: hint.value }),
}));
const options = computed(() => props.question.choices.map(({ choice, label }) => ({ value: choice, label,
  ...(props.textLanguage === undefined ? {} : { lang: props.textLanguage }) })));
/** Without a proposal the field starts empty; an optional question may stay so. One the user has emptied stays empty beside a later proposal. */
const placeholder = computed(() => (props.question.proposal !== undefined && props.binding.modelValue !== '' ? {}
  : { placeholder: props.question.required ? t('web.import.question.choose') : t('web.import.question.none') }));
</script>

<template>
  <UiSelectField v-if="question.form === 'CHOICE'" v-bind="{ ...field, ...placeholder }" :options="options">
    <template #hint>{{ ownHint }} <span :lang="textLanguage">{{ serverHint }}</span></template>
  </UiSelectField>
  <UiDecimalField v-else-if="question.form === 'WHOLE_NUMBER'" v-bind="field" :fraction-digits="0"
    :min="question.minimum ?? 0">
    <template #hint>{{ ownHint }} <span :lang="textLanguage">{{ serverHint }}</span></template>
  </UiDecimalField>
  <UiTextField v-else v-bind="field" autocomplete="off">
    <template #hint>{{ ownHint }} <span :lang="textLanguage">{{ serverHint }}</span></template>
  </UiTextField>
</template>
