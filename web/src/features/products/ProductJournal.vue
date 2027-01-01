<script setup lang="ts">
import { computed, onMounted, useId, useTemplateRef } from 'vue';
import { usePageAccess } from '@/app/navigation/pageAccess';
import { JOURNAL_ROUTE } from '@/shared/booking/reversal';
import { useText } from '@/shared/i18n';
import JournalList from '@/shared/journal/JournalList.vue';
import { SectionHead } from '@/shared/record';
import { guardTabDialog } from './dialogGuard';
import { useListedEntries } from './listedEntries';
import type { ProductPage } from './productPage';
import type { Product } from './productsApi';

/**
 * W04.6, W21: the tab "journal": the bookings of the product as the journal shows them, which it leads to with this
 * filter.
 */
const props = defineProps<{ product: Product; page: ProductPage }>();
const { t } = useText();
const access = usePageAccess();
const headingId = useId();
const head = useTemplateRef<{ heading: HTMLElement | null }>('head');
onMounted(() => props.page.arrived(head.value?.heading ?? null));

/** W00.7: the dialog of a reversal goes with the tab. */
guardTabDialog(useTemplateRef<{ confirmDiscard(): Promise<boolean> }>('list'));
/** W04.1: the number of the bookings comes with the product, which is read again when the list has another one. */
const counted = useListedEntries({ shown: () => props.page.bookings.value, isReading: () => props.page.isReading.value,
  readAgain: () => void props.page.follow() });
const inJournal = computed(() => (access.leadsTo(JOURNAL_ROUTE)
  ? { name: JOURNAL_ROUTE, query: { productId: props.product.id } } : undefined));
</script>

<template>
  <section class="product-journal" :aria-labelledby="headingId">
    <SectionHead :id="headingId" ref="head" :title="t('web.products.tab.journal')">
      <RouterLink v-if="inJournal !== undefined" :to="inJournal">{{ t('web.products.journal.open') }}</RouterLink>
    </SectionHead>
    <JournalList ref="list" :access="access" :product-id="product.id" @counted="counted" />
  </section>
</template>

<style scoped>
.product-journal {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
}
</style>
