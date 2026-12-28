<script setup lang="ts">
import { computed, watch } from 'vue';
import type { DivisionPreviewLineResponse } from '@/api';
import { useStockTexts } from '@/shared/booking/form';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { UiLiveRegion, useAnnouncer } from '@/shared/ui';

/**
 * W19.4, FM-BK-10: what an opening would do, in the words and numbers of the server's preview; `undefined`: not known yet. It changes
 * while the user is elsewhere in the form, so it is announced as well; the list itself stays a list.
 */
const props = defineProps<{ line: DivisionPreviewLineResponse | undefined }>();
const { t } = useText();
const format = useFormat();
const texts = useStockTexts();
const announcer = useAnnouncer();
const dateText = (date: string | undefined): string => (date === undefined ? t('web.bookings.opening.noDate') : format.date(date));

const sentences = computed<string[]>(() => {
  const { parts: [opened], rest } = props.line ?? { parts: [] };
  if (opened === undefined) {
    return [];
  }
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
watch(() => sentences.value.join('. '), (text) => {
  if (text !== '') {
    announcer.announce(text);
  }
}, { immediate: true });
</script>

<template>
  <div>
    <ul v-if="sentences.length > 0" class="opening-effect" :aria-label="t('web.bookings.opening.effect')">
      <li v-for="sentence in sentences" :key="sentence">{{ sentence }}</li>
    </ul>
    <UiLiveRegion :announcer="announcer" />
  </div>
</template>

<style scoped>
.opening-effect {
  margin: 0;
  padding-inline-start: var(--app-space-4);
}
</style>
