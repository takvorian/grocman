<script setup lang="ts">
import type { StockedEntryResponse } from '@/api';
import { useReachable } from '@/app/navigation/reachable';
import type { Reading } from '@/shared/composables/useReading';
import { useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { UiBadge, UiColorMarker, type BadgeTone } from '@/shared/ui';
import HomePanel from './HomePanel.vue';

/**
 * W02.4, FM-S-6: what is to be used up from the cooled locations, by due date as the server gives it, marked as on the stock
 * page: the statuses of the server (expired, opened, …), the state, and what is to be thrown away.
 */
defineProps<{ reading: Reading<{ content: StockedEntryResponse[]; totalElements: number }> }>();
const PANEL_ID = 'home-leftovers';
const PRODUCT = 'product';
const ALL = { name: 'stock', query: { locationType: 'COOLING' } } as const;
const TONES: Readonly<Partial<Record<StockedEntryResponse['statuses'][number], BadgeTone>>> = {
  EXPIRED: 'warning', EXPIRING: 'accent', TO_CHILL: 'accent',
};
const { t } = useText();
const format = useFormat();
const leadsTo = useReachable();

function dueText({ entry: { dueDate }, dueType }: StockedEntryResponse): string {
  if (dueDate === undefined) {
    return t('web.home.neverExpires');
  }
  return dueType === 'USE_BY' ? t('web.home.useBy', [format.date(dueDate)]) : t('web.home.bestBefore', [format.date(dueDate)]);
}
</script>

<template>
  <HomePanel :id="PANEL_ID" :title="t('web.home.leftovers')">
    <ReferenceFailure :list="reading" :text="t('web.home.leftoversFailed')" :next-field="PANEL_ID" />
    <template v-if="reading.value.value !== undefined">
      <p v-if="reading.value.value.content.length === 0">{{ t('web.home.noLeftovers') }}</p>
      <ul v-else class="home-wide home-lines">
        <li v-for="stocked in reading.value.value.content" :key="stocked.entry.id">
          <RouterLink v-if="leadsTo(PRODUCT, { id: stocked.entry.product.id })"
            :to="{ name: PRODUCT, params: { id: stocked.entry.product.id } }">{{ stocked.entry.product.name }}</RouterLink>
          <span v-else>{{ stocked.entry.product.name }}</span>
          <span>{{ format.amount(stocked.entry.stockAmount.amount, stocked.entry.stockAmount.unit.abbreviation) }}</span>
          <span>{{ dueText(stocked) }}</span>
          <UiColorMarker v-if="stocked.entry.state !== undefined" :color="stocked.entry.state.color" :label="stocked.entry.state.name" />
          <UiBadge v-for="status in stocked.statuses" :key="status" :tone="TONES[status] ?? 'neutral'">
            {{ t(enumKey('StockStatus', status)) }}
          </UiBadge>
          <UiBadge v-if="stocked.discard" tone="warning">{{ t('web.stock.discard') }}</UiBadge>
        </li>
      </ul>
      <RouterLink v-if="reading.value.value.totalElements > reading.value.value.content.length" :to="ALL">
        {{ t('web.home.allLeftovers', [format.number(reading.value.value.totalElements)]) }}
      </RouterLink>
    </template>
  </HomePanel>
</template>
