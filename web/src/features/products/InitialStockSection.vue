<script setup lang="ts">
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
const { t } = useText();
const firstField = props.stock.form.idOf(stockLineAt(0, 'amount'));
</script>

<template>
  <ProductSection :title="t('web.lookup.stock.title')">
    <p class="initial-stock__note">{{ t('web.lookup.stock.intro') }}</p>
    <UiMessage v-if="stock.obstacle.value !== undefined" tone="info" politeness="polite">
      {{ stock.obstacle.value === 'inactive' ? t('web.lookup.stock.inactive') : t('web.lookup.stock.notTracked') }}
    </UiMessage>
    <ReferenceFailure v-if="stock.rows.items.length > 0" :list="stock.lists.containerTypes"
      :text="t('web.booking.record.containerTypesFailed')" :next-field="firstField" />
    <InitialStockLineFields v-for="(_line, index) in stock.rows.items" :key="stock.rows.key(index)" :stock="stock" :index="index"
      :code="code" />
    <div v-if="stock.canAdd.value">
      <UiButton :id="stock.addButtonId" variant="secondary" icon="add" :label="t('web.lookup.stock.add')"
        :blocked="stock.form.busy.value" @click="stock.add()" />
    </div>
    <InitialStockHead v-if="stock.rows.items.length > 0" :form="stock.form" />
  </ProductSection>
</template>

<style scoped>
.initial-stock__note {
  margin: 0;
  color: var(--app-text-muted);
}
</style>
