<script setup lang="ts">
import { computed } from 'vue';
import type { DivisionPreviewLineResponse } from '@/api';
import { useStockTexts } from '@/shared/booking/form';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';

/** W19.4, FM-BK-10: what an opening would do, in the words and numbers of the server's preview. */
const props = defineProps<{ line: DivisionPreviewLineResponse }>();
const { t } = useText();
const format = useFormat();
const texts = useStockTexts();
const part = computed(() => props.line.parts[0]);
const dateText = (date: string | undefined): string => (date === undefined ? t('web.bookings.opening.noDate') : format.date(date));

const sentences = computed<string[]>(() => {
  const opened = part.value;
  if (opened === undefined) {
    return [];
  }
  const { rest } = props.line;
  return [
    rest === undefined ? t('web.bookings.opening.effectWhole', [texts.amount(opened.stockAmount)])
      : t('web.bookings.opening.effectPart', [texts.amount(opened.stockAmount), texts.amount(rest.stockAmount)]),
    ...(opened.location.id === opened.locationFrom.id ? [] : [t('web.bookings.opening.effectMove', [opened.locationFrom.name, opened.location.name])]),
    ...(opened.freezing ? [t('web.bookings.opening.effectFreezing')] : []),
    ...(opened.thawing ? [t('web.bookings.opening.effectThawing')] : []),
    ...(opened.dueDate === opened.dueDateOld ? []
      : [t('web.bookings.opening.effectDue', [dateText(opened.dueDateOld), dateText(opened.dueDate)])]),
    ...(opened.chillFrom === opened.chillFromOld ? []
      : [t('web.bookings.opening.effectChill', [dateText(opened.chillFromOld), dateText(opened.chillFrom)])]),
  ];
});
</script>

<template>
  <ul class="opening-effect" role="status">
    <li v-for="sentence in sentences" :key="sentence">{{ sentence }}</li>
  </ul>
</template>

<style scoped>
.opening-effect {
  margin: 0;
  padding-inline-start: var(--app-space-4);
}
</style>
