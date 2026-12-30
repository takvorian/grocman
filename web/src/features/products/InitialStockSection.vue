<script setup lang="ts">
import { computed } from 'vue';
import { PreviewStatus } from '@/shared/booking/form';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { UiButton, UiMessage } from '@/shared/ui';
import { stockLineAt } from './initialStock';
import InitialStockHead from './InitialStockHead.vue';
import InitialStockLineFields from './InitialStockLineFields.vue';
import ProductSection from './ProductSection.vue';
import type { InitialStock } from './useInitialStock';

/** W05.4, FM-P-6: the first stock of a new product, any number of entries, booked together with it or not at all. */
const props = defineProps<{ stock: InitialStock; /** The barcode entered, `''` for none. */ code: string }>();
const emit = defineEmits<{
  /** To the field that keeps the product from taking stock, which may not be shown yet. */
  lead: [field: 'active' | 'stockTracked'];
}>();
const { t } = useText();
const obstacle = computed(() => (props.stock.obstacle.value === 'inactive'
  ? { field: 'active' as const, reason: t('web.lookup.stock.inactive'), label: t('web.products.active') }
  : { field: 'stockTracked' as const, reason: t('web.lookup.stock.notTracked'),
    label: t('web.products.stockTracked') }));
const firstField = props.stock.form.idOf(stockLineAt(0, 'amount'));
</script>

<template>
  <ProductSection :title="t('web.lookup.stock.title')">
    <p class="initial-stock__note">{{ t('web.lookup.stock.intro') }}</p>
    <template v-if="stock.obstacle.value !== undefined">
      <UiMessage tone="info" politeness="polite">{{ obstacle.reason }}</UiMessage>
      <div>
        <UiButton variant="secondary" :label="t('web.lookup.stock.lead', [obstacle.label])"
          @click="emit('lead', obstacle.field)" />
      </div>
    </template>
    <ReferenceFailure v-if="stock.rows.items.length > 0" :list="stock.lists.containerTypes"
      :text="t('web.booking.record.containerTypesFailed')" :next-field="firstField" />
    <UiMessage v-if="stock.missing.value.length > 0" tone="info" politeness="polite">
      {{ t('web.lookup.stock.incomplete', [stock.missing.value.map((label) => t(label)).join(', ')]) }}
    </UiMessage>
    <PreviewStatus v-if="stock.rows.items.length > 0" :preview="stock.proposed.preview" :next-field="firstField" />
    <InitialStockLineFields v-for="(_line, index) in stock.rows.items" :key="stock.rows.key(index)" :stock="stock" :index="index"
      :code="code" />
    <div v-if="stock.canAdd.value">
      <UiButton :id="stock.addButtonId" variant="secondary" icon="add" :label="t('web.lookup.stock.add')"
        :blocked="stock.form.busy.value" @click="stock.add()" />
    </div>
    <InitialStockHead v-if="stock.rows.items.length > 0" :stock="stock" />
  </ProductSection>
</template>

<style scoped>
.initial-stock__note {
  margin: 0;
  color: var(--app-text-muted);
}
</style>
