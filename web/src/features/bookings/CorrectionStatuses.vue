<script setup lang="ts">
import { computed, watch } from 'vue';
import type { CorrectionPreviewLineResponse } from '@/api';
import { enumKey, useText } from '@/shared/i18n';
import StatusBadge from '@/shared/stock/StatusBadge.vue';
import { UiLiveRegion, useAnnouncer } from '@/shared/ui';

/**
 * D59, FM-S-3: the statuses of the entry before and after a correction, as the preview says them; `undefined`: not known yet. They change while
 * the user is elsewhere in the form, so they are announced, too, but only when the correction changes them, and when it no longer does. An entry used up has none.
 * `untouched`: nothing is corrected any more, so everything is as before. `version`: that of the entry; what was said of another state of it
 * says nothing about this one.
 */
const props = defineProps<{ line: CorrectionPreviewLineResponse | undefined; untouched: boolean; version: string }>();
const { t } = useText();
const announcer = useAnnouncer();

const moments = computed(() => {
  const { line } = props;
  return line?.before === undefined ? [] : [{ label: t('web.bookings.correction.statusBefore'), statuses: line.before.statuses },
    ...(line.warnings.includes('CLOSES_ENTRY') ? [] : [{ label: t('web.bookings.correction.statusAfter'), statuses: line.after.statuses }])];
});
type Statuses = CorrectionPreviewLineResponse['after']['statuses'];
const words = (statuses: Statuses): string => (statuses.length === 0 ? t('web.bookings.correction.noStatus')
  : statuses.map((status) => t(enumKey('StockStatus', status))).join(', '));
/** The preview comes and goes with every pause in typing: what is announced is only what differs from what was said last (Q-UX-1). */
let said: { before: Statuses; after: string } | undefined;
function announce(before: Statuses, after: string): void {
  if (after !== (said === undefined ? words(before) : said.after)) {
    said = after === words(before) ? undefined : { before, after };
    announcer.announce(`${t('web.bookings.correction.statusBefore')}: ${words(before)}. ${t('web.bookings.correction.statusAfter')}: ${after}.`);
  }
}
watch([() => props.line, () => props.untouched, () => props.version], ([line, isUntouched, version], [, , before]) => {
  if (version !== before) {
    said = undefined;
    announcer.clear();
  }
  if (isUntouched) {
    if (said !== undefined) {
      announce(said.before, words(said.before));
    }
  } else if (line?.before !== undefined && !line.warnings.includes('CLOSES_ENTRY')) {
    announce(line.before.statuses, words(line.after.statuses));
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
