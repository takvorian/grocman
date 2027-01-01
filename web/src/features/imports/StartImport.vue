<script setup lang="ts">
import { computed } from 'vue';
import { useFormat } from '@/shared/format';
import { FormStatus } from '@/shared/form';
import { enumKey, useText } from '@/shared/i18n';
import { UiButton } from '@/shared/ui';
import type { Answers } from './answers';
import type { ShownPreview } from './importPreview';
import { scopeText, sumOf } from './runTexts';

/** W26.4: what the import would do, what it still waits for, and the button that starts it. */
const props = defineProps<{
  preview: ShownPreview;
  answers: Answers;
  /** Something newer than the last start is said on the page: its message goes. */
  isRefusalOver: boolean;
  blocked: boolean;
}>();
const emit = defineEmits<{ start: [] }>();
const { t } = useText();
const format = useFormat();

const summary = computed(() => {
  const { created, updated, skipped, failed } = sumOf(props.preview.answer.stages.flatMap(({ counts }) => counts));
  return t('web.import.start.numbers', [created, updated, skipped, failed].map((number) => format.number(number)));
});
/** The first question without a usable answer, by its record. */
const missing = computed(() => {
  const [first] = props.answers.open.value;
  const question = first === undefined ? undefined : props.answers.asked.value[first];
  return question === undefined ? undefined : t('web.import.start.missing',
    [format.number(props.answers.open.value.length), question.recordName || question.externalId, question.text]);
});
</script>

<template>
  <div class="start-import">
    <dl class="start-import__facts">
      <dt>{{ t('web.import.start.from') }}</dt>
      <dd>{{ preview.answer.sourceAddress }}</dd>
      <dt>{{ t('web.import.scope.label') }}</dt>
      <dd>{{ scopeText(preview.request.scope, t) }}</dd>
      <dt>{{ t('web.import.behaviour.label') }}</dt>
      <dd>{{ t(enumKey('ImportBehaviour', preview.request.behaviour)) }}</dd>
    </dl>
    <p>{{ summary }}</p>
    <p v-if="missing !== undefined">{{ missing }}</p>
    <FormStatus v-if="!isRefusalOver" :form="answers.form" />
    <UiButton :label="t('web.import.start.button')" :busy="answers.form.busy.value" :blocked="blocked"
      @click="emit('start')" />
  </div>
</template>

<style scoped>
.start-import {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: var(--app-space-3);
  max-width: 48rem;
}

.start-import p {
  margin: 0;
}

.start-import__facts {
  display: grid;
  grid-template-columns: max-content minmax(0, 1fr);
  gap: var(--app-space-1) var(--app-space-4);
  margin: 0;
}

.start-import__facts dt {
  color: var(--app-text-muted);
}

.start-import__facts dd {
  margin: 0;
  overflow-wrap: anywhere;
}
</style>
