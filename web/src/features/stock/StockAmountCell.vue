<script setup lang="ts">
import { computed } from 'vue';
import { useText } from '@/shared/i18n';
import { amountOf, type StockLine } from './stockLines';
import { useStockTexts } from './stockTexts';

/**
 * W03.2: the amount of a line with its second unit (FM-U-8), and for a product how much of it is in a state (FM-ST-5) and
 * how much there is in all when the filters leave a part of it. Every amount is the server's.
 */
const props = defineProps<{ line: StockLine }>();
const { t } = useText();
const texts = useStockTexts();

const amount = computed(() => amountOf(props.line));
const inStates = computed(() => (props.line.entry !== undefined ? []
  : props.line.row.amountsByState.flatMap(({ state, stockAmount }) => (state === undefined ? []
    : [t('web.stock.ofWhich', [texts.single(stockAmount), state.name])]))));
const total = computed(() => {
  const { row, entry } = props.line;
  return entry !== undefined || row.totalAmount.amount === row.stockAmount.amount ? undefined
    : t('web.stock.ofTotal', [texts.amount(row.totalAmount)]);
});
</script>

<template>
  <!-- in one line of the source: the space between the two amounts is part of the text -->
  <div class="stock-amount">
    <span>{{ texts.single(amount) }}</span> <span v-if="amount.second !== undefined" class="stock-amount__muted">{{
      t('web.stock.secondAmount', [texts.single(amount.second)]) }}</span>
  </div>
  <div v-for="part in inStates" :key="part" class="stock-amount__muted">{{ part }}</div>
  <div v-if="total !== undefined" class="stock-amount__muted">{{ total }}</div>
</template>

<style scoped>
/* Where the width is short, the second amount goes below the first; no amount breaks in itself (`format.amount`). */
.stock-amount {
  white-space: normal;
}

.stock-amount__muted {
  font-size: 0.875rem;
  color: var(--app-text-muted);
}
</style>
