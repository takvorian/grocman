<script setup lang="ts">
import { computed } from 'vue';
import { AMOUNT, AmountFields, FreezerConfirmation, PRICE } from '@/shared/booking/form';
import { installationCurrency, useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { UiButton, UiCheckbox, UiDateField, UiDecimalField, UiSelectField, UiTextField } from '@/shared/ui';
import { NO_STOCK_LINE, stockLineAt, type InitialStockLine } from './initialStock';
import type { InitialStock } from './useInitialStock';

/** W05.4: the fields of one entry; an empty one the server fills in says so. */
const props = defineProps<{ stock: InitialStock; index: number; code: string }>();
const { t } = useText();
const format = useFormat();
const { form, rows, freezer } = props.stock;
const at = computed(() => Object.fromEntries((Object.keys(NO_STOCK_LINE) as (keyof InitialStockLine)[])
  .map((field) => [field, stockLineAt(props.index, field)])) as Record<keyof InitialStockLine, string>);
const name = computed(() => t('web.lookup.stock.entry', [format.number(props.index + 1)]));
const locations = computed(() => props.stock.options('locationId'));
const stores = computed(() => props.stock.options('storeId'));
const containerTypes = computed(() => props.stock.options('containerTypeId'));
const isPurchase = computed(() => form.values.initialStockBooking.type === 'PURCHASE');
const isAutomatic = computed(() => form.values.initialStockBooking.useDefaults);
const byProduct = computed(() => (isAutomatic.value ? t('web.lookup.stock.empty.byProduct') : t('web.lookup.stock.empty.stays')));
const dueHint = computed(() => (isAutomatic.value ? t('web.lookup.stock.empty.byProduct') : t('web.bookings.purchase.noDueDate')));
const purchasedHint = computed(() => (isAutomatic.value ? t('web.lookup.stock.empty.bookingDay') : t('web.lookup.stock.empty.stays')));
</script>

<template>
  <div class="initial-stock-line" role="group" :aria-label="name">
    <div class="initial-stock-line__head">
      <strong aria-hidden="true">{{ name }}</strong>
      <UiButton variant="quiet" icon="close" :label="t('web.lookup.stock.remove', [format.number(index + 1)])"
        :blocked="form.busy.value" @click="stock.remove(index)" />
    </div>
    <AmountFields :amount="form.bind(at.amount)" :unit="form.bind(at.unit)" :units="stock.units.value" />
    <UiCheckbox v-if="code !== ''" v-bind="form.bind<boolean>(at.isOfPackage)" :label="t('web.lookup.stock.ofPackage', [code])"
      :hint="t('web.lookup.stock.ofPackageHint')" />
    <div class="initial-stock-line__fields">
      <UiSelectField v-bind="form.bind(at.locationId)" :label="t('web.booking.record.location')"
        :options="locations" :placeholder="t('web.booking.record.choose')" required />
      <UiDecimalField v-bind="form.bind(at.price)" :label="t('web.bookings.purchase.price', [installationCurrency])"
        :fraction-digits="PRICE.fractionDigits" :min="0" :hint="isPurchase ? undefined : t('web.lookup.stock.priceHint')" />
      <UiSelectField v-bind="form.bind(at.storeId)" :label="t('web.booking.record.store')"
        :options="stores" :placeholder="t('web.booking.record.none')" />
    </div>
    <FreezerConfirmation v-if="freezer.isAsked(rows.key(index))" :confirmation="form.bind<boolean>(at.confirmNotFreezable)"
      :product="form.values.name" />
    <div class="initial-stock-line__fields">
      <p v-if="form.values.neverExpires" class="initial-stock-line__note">{{ t('web.bookings.purchase.neverExpires') }}</p>
      <UiDateField v-else v-bind="form.bind(at.dueDate)" :label="t('web.booking.date.due')" :hint="dueHint" />
      <UiDateField v-bind="form.bind(at.chillFrom)" :label="t('web.booking.date.chillFrom')" :hint="byProduct" />
      <UiDateField v-bind="form.bind(at.purchasedOn)" :label="t('web.bookings.purchase.purchasedOn')" :hint="purchasedHint" />
    </div>
    <UiCheckbox v-bind="form.bind<boolean>(at.opened)" :label="t('web.bookings.purchase.opened')" />
    <div class="initial-stock-line__fields">
      <UiSelectField v-bind="form.bind(at.containerTypeId)" :label="t('web.booking.record.containerType')"
        :options="containerTypes"
        :placeholder="isAutomatic ? t('web.lookup.stock.asProduct') : t('web.booking.record.none')" />
      <UiDecimalField v-bind="form.bind(at.tareWeight)" :label="t('web.booking.record.tareWeight')"
        :fraction-digits="AMOUNT.fractionDigits" :min="0" :hint="byProduct" />
    </div>
    <UiTextField v-bind="form.bind(at.note)" :label="t('web.bookings.purchase.entryNote')" />
  </div>
</template>

<style scoped>
.initial-stock-line {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  min-width: 0;
}

.initial-stock-line + .initial-stock-line {
  padding-top: var(--app-space-4);
  border-top: 1px solid var(--app-border);
}

.initial-stock-line__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--app-space-2);
}

.initial-stock-line__fields {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 12rem), 1fr));
  gap: var(--app-space-3);
  align-items: start;
}

.initial-stock-line__note {
  margin: 0;
  color: var(--app-text-muted);
}
</style>
