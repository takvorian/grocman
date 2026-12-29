<script setup lang="ts">
import { computed } from 'vue';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import type { JournalTotal } from './journalApi';
import type { JournalSums } from './journalTotals';

/** W21.1, FM-BK-18: the sums of everything the filters leave, on all pages, as the server gives them. */
const props = defineProps<{ sums: JournalSums; nextField: string }>();
const { t } = useText();
const format = useFormat();

const parts = computed(() => {
  const totals = props.sums.current.value;
  return totals === undefined ? undefined : [
    { label: textKey('web.journal.totals.receipts'), total: totals.receipts },
    { label: textKey('web.journal.totals.consumption'), total: totals.consumption },
    { label: textKey('web.journal.totals.spoilage'), total: totals.spoilage },
    { label: textKey('web.journal.totals.increase'), total: totals.corrections.increase },
    { label: textKey('web.journal.totals.decrease'), total: totals.corrections.decrease },
  ];
});

const amountsOf = ({ amounts }: JournalTotal): string =>
  amounts.map(({ amount, unit }) => format.amount(amount, unit.abbreviation)).join(' · ');
const withoutPrice = ({ rowsWithoutPrice: rows }: JournalTotal): string => (rows === 1
  ? t('web.journal.totals.oneWithoutPrice') : t('web.journal.totals.withoutPrice', [format.number(rows)]));
</script>

<template>
  <ReferenceFailure :list="sums.reading" :text="t('web.journal.totals.failed')" :next-field="nextField" />
  <template v-if="parts !== undefined">
    <dl class="journal-summary">
      <div v-for="{ label, total } in parts" :key="label">
        <dt>{{ t(label) }}</dt>
        <template v-if="total.amounts.length > 0">
          <dd class="journal-summary__value">{{ format.price(total.value) }}</dd>
          <dd>{{ amountsOf(total) }}</dd>
          <dd v-if="total.rowsWithoutPrice > 0">{{ withoutPrice(total) }}</dd>
        </template>
        <dd v-else>{{ t('web.journal.totals.none') }}</dd>
      </div>
    </dl>
    <p class="journal-summary__hint">{{ t('web.journal.totals.hint') }}</p>
  </template>
  <p v-else-if="!sums.reading.failed.value" class="journal-summary__hint">{{ t('web.journal.totals.loading') }}</p>
</template>

<style scoped>
.journal-summary {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(11rem, 1fr));
  gap: var(--app-space-3);
  margin: 0;
}

dt,
.journal-summary__hint {
  color: var(--app-text-muted);
}

dd {
  margin: 0;
  font-variant-numeric: tabular-nums;
  overflow-wrap: anywhere;
}

.journal-summary__value {
  font-weight: 600;
}

.journal-summary__hint {
  margin: var(--app-space-1) 0 0;
  font-size: 0.875rem;
}
</style>
