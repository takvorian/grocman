<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router';
import { usePageAccess } from '@/app/navigation/pageAccess';
import { BOOKING_KINDS, type BookingKind } from '@/shared/booking';
import { keepingFocus } from '@/shared/composables/focusReturn';
import { useText } from '@/shared/i18n';
import { PageNote } from '@/shared/record';
import StockList from '@/shared/stock/StockList.vue';
import { UiButton, UiPageHeader } from '@/shared/ui';
import { entryTableFilters } from './entryTable/handedOver';

/**
 * W03: the page of the stock. Other pages lead here with filters in the address, called by their keys
 * (`@/shared/stock/stockFilters`): `/stock?status=EXPIRED` (tiles of the start page), `?locationType=COOLING`
 * (leftovers), `?status=TO_CHILL&search=Milk` (a notification).
 */
const STOCK_ROUTE = 'stock';
const ENTRY_TABLE_ROUTE = 'stockEntryTable';
const PURCHASE: BookingKind = 'purchase';
const { t } = useText();
const access = usePageAccess();
const route = useRoute();
const router = useRouter();
const showOwnFilters = (): Promise<unknown> => keepingFocus(() => router.push({ name: STOCK_ROUTE }));
/** W06.6: the same stock as a table to edit, narrowed by the filters both pages know. */
const editAsTable = (filters: Parameters<typeof entryTableFilters>[0]): Promise<unknown> =>
  router.push({ name: ENTRY_TABLE_ROUTE, query: entryTableFilters(filters) });
</script>

<template>
  <StockList :access="access" :preset="route.query">
    <template #head="{ actions, presetActive, filters }">
      <UiPageHeader :title="t('web.stock.title')">
        <template v-if="actions.offers(PURCHASE) || access.leadsTo(ENTRY_TABLE_ROUTE)" #actions>
          <UiButton v-if="access.leadsTo(ENTRY_TABLE_ROUTE)" variant="secondary" :label="t('web.stockEntries.open')"
            @click="editAsTable(filters)" />
          <UiButton v-if="actions.offers(PURCHASE)" :icon="BOOKING_KINDS.purchase.icon" :label="t('web.stock.book')"
            @click="actions.purchase()" />
        </template>
      </UiPageHeader>
      <PageNote v-if="presetActive" class="stock-preset">
        <span>{{ t('web.stock.preset') }}</span>
        <UiButton variant="secondary" icon="resetFilters" :label="t('web.stock.presetEnd')" @click="showOwnFilters" />
      </PageNote>
    </template>
  </StockList>
</template>

<style scoped>
.stock-preset {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--app-space-2) var(--app-space-4);
  margin-bottom: var(--app-space-4);
}
</style>
