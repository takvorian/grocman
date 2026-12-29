<script setup lang="ts">
import { computed } from 'vue';
import { BookingHeadFields, useBookingHead } from '@/shared/booking/form';
import type { Form } from '@/shared/form';
import { useText } from '@/shared/i18n';
import { UiCheckbox, UiSelectField } from '@/shared/ui';
import type { CreationForm } from './creationForm';
import { STOCK_BOOKING } from './initialStock';
import type { Product } from './productsApi';

/**
 * W05.4, FM-P-6, FM-BK-4: how the first stock is booked. Without a key chosen here the server takes its key "initial stock",
 * whatever it is called now; the contract does not say which one that is, so the choice names it in words.
 */
const props = defineProps<{ form: Form<CreationForm, Product> }>();
const { t } = useText();
const inBooking = (field: string): string => `${STOCK_BOOKING}.${field}`;
const head = useBookingHead(() => props.form.values.initialStockBooking.type);
const booking = { head, form: { bind: <V = string>(field: string) => props.form.bind<V>(inBooking(field)),
  idOf: (field: string) => props.form.idOf(inBooking(field)) } };
const PATHS = { type: inBooking('type'), useDefaults: inBooking('useDefaults') };
const types = computed(() => [
  { value: 'INVENTORY', label: t('web.lookup.stock.type.inventory') },
  { value: 'PURCHASE', label: t('web.lookup.stock.type.purchase') },
]);
</script>

<template>
  <div class="initial-stock-head" role="group" :aria-label="t('web.lookup.stock.booking')">
    <strong aria-hidden="true">{{ t('web.lookup.stock.booking') }}</strong>
    <UiCheckbox v-bind="form.bind<boolean>(PATHS.useDefaults)" :label="t('web.lookup.stock.useDefaults')"
      :hint="t('web.lookup.stock.useDefaultsHint')" />
    <UiSelectField v-bind="form.bind(PATHS.type)" :label="t('web.lookup.stock.type')" :options="types"
      :hint="t('web.lookup.stock.typeHint')" />
    <BookingHeadFields :booking="booking" :automatic-key="t('web.lookup.stock.automaticKey')" />
  </div>
</template>

<style scoped>
.initial-stock-head {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  padding-top: var(--app-space-4);
  border-top: 1px solid var(--app-border);
}
</style>
