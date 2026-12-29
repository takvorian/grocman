<script setup lang="ts">
import { computed, watch } from 'vue';
import type { CorrectionPreviewLineResponse } from '@/api';
import { enumKey, useText } from '@/shared/i18n';
import StatusBadge from '@/shared/stock/StatusBadge.vue';
import { UiLiveRegion, useAnnouncer } from '@/shared/ui';

/**
 * D59, FM-S-3: the statuses of the entry before and after a correction, as the preview says them; `undefined`: not known yet. They change while
 * the user is elsewhere in the form, so they are announced, too, but only when the correction changes them. An entry used up has none.
 */
const props = defineProps<{ line: CorrectionPreviewLineResponse | undefined }>();
const { t } = useText();
const announcer = useAnnouncer();

const moments = computed(() => {
  const { line } = props;
  return line?.before === undefined ? [] : [{ label: t('web.bookings.correction.statusBefore'), statuses: line.before.statuses },
    ...(line.warnings.includes('CLOSES_ENTRY') ? [] : [{ label: t('web.bookings.correction.statusAfter'), statuses: line.after.statuses }])];
});
const announced = computed(() => {
  const words = moments.value.map(({ label, statuses }) => ({ label,
    text: statuses.length === 0 ? t('web.bookings.correction.noStatus') : statuses.map((status) => t(enumKey('StockStatus', status))).join(', ') }));
  return words.length < 2 || words[0]?.text === words[1]?.text ? '' : words.map(({ label, text }) => `${label}: ${text}.`).join(' ');
});
/** Said last: the preview comes and goes with every pause in typing, and the same again is no news (Q-UX-1). */
let said = '';
watch(announced, (text) => {
  if (text !== '' && text !== said) {
    said = text;
    announcer.announce(text);
  }
}, { immediate: true });
</script>

<template>
  <div>
    <dl v-if="moments.length > 0" class="correction-statuses">
      <div v-for="{ label, statuses } in moments" :key="label" class="correction-statuses__moment">
        <dt>{{ label }}</dt>
        <dd v-if="statuses.length === 0">{{ t('web.bookings.correction.noStatus') }}</dd>
        <dd v-for="status in statuses" :key="status"><StatusBadge :status="status" /></dd>
      </div>
    </dl>
    <UiLiveRegion :announcer="announcer" />
  </div>
</template>

<style scoped>
.correction-statuses {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2) var(--app-space-4);
  margin: 0;
}

.correction-statuses__moment {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-1) var(--app-space-2);
  align-items: baseline;
}

.correction-statuses__moment dt {
  color: var(--app-text-muted);
}

.correction-statuses__moment dd {
  margin: 0;
}
</style>
