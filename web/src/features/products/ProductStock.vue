<script setup lang="ts">
import { computed, onMounted, useId, useTemplateRef, watch } from 'vue';
import { usePageAccess } from '@/app/navigation/pageAccess';
import { BOOKING_KINDS, useStockRevision, type BookingKind, type BookingProduct } from '@/shared/booking';
import { useText } from '@/shared/i18n';
import { SectionHead } from '@/shared/record';
import StockList from '@/shared/stock/StockList.vue';
import { UiButton } from '@/shared/ui';
import type { ProductPage } from './productPage';
import type { Product } from './productsApi';
import RelatedStock from './RelatedStock.vue';

/**
 * W04.6, W03: the tab "stock": the entries of the product as the stock page shows them, with the same actions; what can be done
 * with the product itself stands beside the heading. Stock of child products belongs to them (D73) and is only led to.
 */
const props = defineProps<{ product: Product; page: ProductPage }>();
const PURCHASE: BookingKind = 'purchase';
const { t } = useText();
const access = usePageAccess();
const headingId = useId();
const head = useTemplateRef<{ heading: HTMLElement | null }>('head');
onMounted(() => props.page.arrived(head.value?.heading ?? null));

const booked = computed<BookingProduct>(() => {
  const { id, name, kind, stockUnit } = props.product;
  return { id, name, kind, stockUnit };
});

/** The stock has changed since all entries were counted: a list with filters says nothing about how many there are now. */
let isOutdated = false;
watch(useStockRevision(), () => {
  isOutdated = true;
}, { flush: 'sync' });
function counted(entries: number, isFiltered: boolean): void {
  if (!isFiltered) {
    isOutdated = false;
    props.page.stockCounted(entries);
  } else if (isOutdated) {
    props.page.stockCounted(undefined);
  }
}
</script>

<template>
  <section class="product-stock" :aria-labelledby="headingId">
    <StockList :access="access" :product="booked" @counted="counted">
      <template #head="{ actions }">
        <SectionHead :id="headingId" ref="head" :title="t('web.products.tab.stock')">
          <UiButton v-if="actions.offers(PURCHASE)" :icon="BOOKING_KINDS.purchase.icon" :label="t('web.stock.book')"
            @click="actions.purchase(booked)" />
          <UiButton v-for="action in actions.ofProduct(booked, product.usage.stockEntries > 0)" :key="action.id" variant="secondary"
            :icon="action.icon" :label="action.label" @click="action.select()" />
        </SectionHead>
        <RelatedStock :product="product" :next-field="headingId" />
      </template>
    </StockList>
  </section>
</template>

<style scoped>
.product-stock {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}
</style>
