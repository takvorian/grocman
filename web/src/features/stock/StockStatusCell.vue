<script setup lang="ts">
import { computed } from 'vue';
import { useFormat } from '@/shared/format';
import { enumKey, textKey, useText, type TextKey } from '@/shared/i18n';
import { UiBadge, type BadgeTone } from '@/shared/ui';
import type { StockedEntry, StockStatus } from './stockApi';
import { entriesOf, statusesOf, type StockLine } from './stockLines';

/**
 * FM-S-3, W03.2: the statuses the server gives a line, each as a word (Q-UX-4: the colour only repeats it). Expired stock
 * says beside it which date has passed, and what is past its use-by date that it is to be thrown away.
 */
const props = defineProps<{ line: StockLine }>();
const { t } = useText();
const format = useFormat();

const TONES: Readonly<Record<StockStatus, BadgeTone>> = {
  EXPIRED: 'warning', EXPIRING: 'accent', TO_CHILL: 'accent', OPENED: 'neutral', BELOW_MIN: 'warning', OUT_OF_STOCK: 'muted',
};

/** Short, for the narrow column: the German names of the enum are too long for it. */
const PASSED: Readonly<Record<StockedEntry['dueType'], TextKey>> = {
  BEST_BEFORE: textKey('web.stock.passedBestBefore'), USE_BY: textKey('web.stock.passedUseBy'),
};

const statuses = computed(() => statusesOf(props.line).map((status) => ({ status, tone: TONES[status],
  label: t(enumKey('StockStatus', status)), passed: status === 'EXPIRED' ? passedDate() : undefined })));
const discard = computed(() => entriesOf(props.line).some((entry) => entry.discard));
/** What is missing up to the minimum stock; a part shows only what is true of itself. */
const minimum = computed(() => {
  const { row, isPart } = props.line;
  return isPart || !row.statuses.includes('BELOW_MIN') ? undefined : row.minimumStock;
});

/** Of an entry; the entries of a product may have different ones. */
function passedDate(): string | undefined {
  const { entry } = props.line;
  return entry === undefined ? undefined : t(PASSED[entry.dueType]);
}

const amountText = (amount: number): string => format.amount(amount, props.line.row.stockAmount.unit.abbreviation);
</script>

<template>
  <template v-if="statuses.length > 0 || discard">
    <ul class="stock-status" :aria-label="t('web.stock.status')">
      <li v-for="{ status, tone, label, passed } in statuses" :key="status">
        <UiBadge :tone="tone">{{ label }}</UiBadge>
        <span v-if="passed !== undefined" class="stock-status__muted">{{ ` ${passed}` }}</span>
      </li>
      <li v-if="discard"><UiBadge tone="warning">{{ t('web.stock.discard') }}</UiBadge></li>
    </ul>
    <div v-if="minimum !== undefined" class="stock-status__muted">
      {{ t('web.stock.minimum', [amountText(minimum.amount), amountText(minimum.missing)]) }}
      <template v-if="minimum.incomplete">{{ t('web.stock.minimumIncomplete') }}</template>
    </div>
  </template>
  <template v-else>–</template>
</template>

<style scoped>
.stock-status {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-1);
  padding: 0;
  margin: 0;
  list-style: none;
}

.stock-status__muted {
  font-size: 0.875rem;
  color: var(--app-text-muted);
}
</style>
