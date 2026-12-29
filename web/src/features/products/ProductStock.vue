<script setup lang="ts">
import { computed, onMounted, ref, useId, useTemplateRef, watch } from 'vue';
import { usePageAccess } from '@/app/navigation/pageAccess';
import { BOOKING_KINDS, useStockRevision, type BookingKind, type BookingProduct } from '@/shared/booking';
import { useText } from '@/shared/i18n';
import { PageNote, SectionHead } from '@/shared/record';
import StockList from '@/shared/stock/StockList.vue';
import { UiButton } from '@/shared/ui';
import type { ProductPage } from './productPage';
import type { Product } from './productsApi';
import RelatedStock from './RelatedStock.vue';

/**
 * W04.6, W03: the tab "stock": the entries of the product as the stock page shows them, with the same actions; what can
 * be done with the product itself stands beside the heading. Stock of child products belongs to them (D73) and is only
 * led to.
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

/**
 * Why the server would book nothing in (FM-P-3); what is still there of an inactive product can be used up all the
 * same. A dish is no reason: it gets its stock from cooking (FM-CK-9), but the server takes a purchase of it as of any
 * product, only without a price entry.
 */
const obstacle = computed(() => {
  if (!props.product.active) {
    return { reason: t('web.products.stock.inactive'), remedy: t('web.products.stock.inactive.remedy') };
  }
  return props.product.stockTracked ? undefined
    : { reason: t('web.products.stock.notTracked'), remedy: t('web.products.stock.notTracked.remedy') };
});

/** W03.4: there is something to take from, as far as the list has read; `usage` counts what is used up as well. */
const hasStock = ref(false);
/**
 * The stock has changed since all entries were read: whether there is something then only a list without filters can
 * say.
 */
let isOutdated = false;
/** All entries as the list has read them last; `undefined`: the stock has changed since. */
const listed = ref<number>();
watch(useStockRevision(), () => {
  isOutdated = true;
  listed.value = undefined;
}, { flush: 'sync' });
/**
 * W04.1: someone else has booked if the list has another number than the tab: the key figures are read again, once for each answer of the
 * list, and until they are there the tab shows no number.
 */
let isCompared = false;
watch([listed, props.page.figures.openEntries], ([entries, shown]) => {
  if (entries !== undefined && shown !== undefined && entries !== shown && !isCompared) {
    isCompared = true;
    void props.page.figures.reading.load();
  }
});
/**
 * Only an answer without filters tells how many there are; none that match says nothing about the others. After a
 * change of the stock it is not known then whether there are any, and consuming is offered: its dialog says what is in
 * stock, while a button that is missing would hide stock that is there.
 */
function counted(entries: number, isFiltered: boolean): void {
  if (!isFiltered) {
    listed.value = entries;
    isCompared = false;
    isOutdated = false;
    hasStock.value = entries > 0;
  } else if (entries > 0 || isOutdated) {
    hasStock.value = true;
  }
}
</script>

<template>
  <section class="product-stock" :aria-labelledby="headingId">
    <StockList :access="access" :product="booked" @counted="counted">
      <template #head="{ actions }">
        <SectionHead :id="headingId" ref="head" :title="t('web.products.tab.stock')">
          <UiButton v-if="obstacle === undefined && actions.offers(PURCHASE)" :icon="BOOKING_KINDS.purchase.icon"
            :label="t('web.stock.book')"
            @click="actions.purchase(booked)" />
          <UiButton v-for="action in actions.ofProduct(booked, hasStock && product.stockTracked)" :key="action.id"
            variant="secondary" :icon="action.icon" :label="action.label" @click="action.select()" />
        </SectionHead>
        <PageNote v-if="obstacle !== undefined && actions.offers(PURCHASE)">
          {{ obstacle.reason }} <template v-if="page.canWrite">{{ obstacle.remedy }}</template>
        </PageNote>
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
