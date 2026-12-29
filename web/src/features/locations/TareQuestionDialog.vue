<script setup lang="ts">
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { UiButton, UiDialog } from '@/shared/ui';
import { AMOUNT_FRACTION_DIGITS } from './limits';
import type { OpenTareQuestion } from './tareQuestion';

/** W08.4, FM-CT-2: whether the stock entries with the old tare of a container type get the new one. */
const props = defineProps<{ question: OpenTareQuestion }>();
const { t } = useText();
const format = useFormat();
const cancel = (): void => props.question.answer('cancel');
const keep = (): void => props.question.answer('keep');
const follow = (): void => props.question.answer('follow');
</script>

<template>
  <UiDialog open :title="t('web.locations.tare.title')" :close-label="t('web.dialog.close')" role="alertdialog" @close="cancel">
    <p class="tare-question__line">
      {{ t('web.locations.tare.change', [format.number(question.before, AMOUNT_FRACTION_DIGITS), format.number(question.after, AMOUNT_FRACTION_DIGITS)]) }}
    </p>
    <p class="tare-question__line">{{ t('web.locations.tare.following', [format.number(question.use.following)]) }}</p>
    <p v-if="question.use.ownTare > 0" class="tare-question__line">{{ t('web.locations.tare.own', [format.number(question.use.ownTare)]) }}</p>
    <p class="tare-question__line tare-question__hint">{{ t('web.locations.tare.limit') }}</p>
    <template #footer>
      <UiButton variant="secondary" :label="t('web.form.cancel')" @click="cancel" />
      <UiButton variant="secondary" :label="t('web.locations.tare.keep')" @click="keep" />
      <UiButton :label="t('web.locations.tare.follow')" @click="follow" />
    </template>
  </UiDialog>
</template>

<style scoped>
.tare-question__line {
  margin: 0 0 var(--app-space-2);
}

.tare-question__hint {
  color: var(--app-text-muted);
}
</style>
