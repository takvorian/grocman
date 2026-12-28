<script setup lang="ts">
import type { StockEntryResponse } from '@/api';
import { useText } from '@/shared/i18n';
import { useStockTexts, type DueType } from './stockTexts';

/**
 * W19.2, W20.3: all that tells an entry apart in a choice: place, state, opened, purchase, amount with its second unit, due date. The slot
 * says more about it (what is taken from it, why it cannot be chosen); what stands there on a line of its own has `flex: 1 1 100%`.
 */
defineProps<{ entry: StockEntryResponse; dueType?: DueType | undefined }>();
const { t } = useText();
const texts = useStockTexts();
</script>

<template>
  <span class="entry-facts">
    <span class="entry-facts__place">{{ texts.place(entry) }}</span>{{ ' ' }}
    <span class="entry-facts__amount">{{ texts.amount(entry.stockAmount) }}</span>{{ ' ' }}
    <span>{{ texts.due(entry) }}<strong v-if="texts.isExpired(entry)"
      class="entry-facts__expired">{{ ' ' }}{{ dueType === 'USE_BY' ? t('web.booking.stock.pastUseBy') : t('web.booking.stock.pastDate') }}</strong></span>{{ ' ' }}
    <slot />
  </span>
</template>

<style scoped>
.entry-facts {
  display: flex;
  flex-wrap: wrap;
  gap: 0 var(--app-space-3);
}

.entry-facts__place {
  flex: 1 1 12rem;
  overflow-wrap: anywhere;
}

.entry-facts__amount {
  font-weight: 600;
}

.entry-facts__expired {
  color: var(--app-danger);
}
</style>
