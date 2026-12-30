<script setup lang="ts">
import { computed } from 'vue';
import { AMOUNT, AmountFields, FreezerConfirmation, PRICE, useStockTexts } from '@/shared/booking/form';
import { installationCurrency, useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { PREFILLED_FIELD_CLASS, UiButton, UiCheckbox, UiDateField, UiDecimalField, UiSelectField, UiTextField } from '@/shared/ui';
import { NO_STOCK_LINE, stockLineAt, type InitialStockLine } from './initialStock';
import type { InitialStock } from './useInitialStock';

/** W05.4, D66: the fields of one entry; what the server proposes is marked until the user changes it. */
const props = defineProps<{ stock: InitialStock; index: number; code: string }>();
const { t } = useText();
const format = useFormat();
const texts = useStockTexts();
const { form, rows, freezer, proposed } = props.stock;
const at = computed(() => Object.fromEntries((Object.keys(NO_STOCK_LINE) as (keyof InitialStockLine)[])
  .map((field) => [field, stockLineAt(props.index, field)])) as Record<keyof InitialStockLine, string>);
const name = computed(() => t('web.lookup.stock.entry', [format.number(props.index + 1)]));
const locations = computed(() => props.stock.options('locationId'));
const stores = computed(() => props.stock.options('storeId'));
const containerTypes = computed(() => props.stock.options('containerTypeId'));
const isPurchase = computed(() => form.values.initialStockBooking.type === 'PURCHASE');

/** The mark of a proposal; `otherwise`: the hint of the field without one. */
function mark(path: string, otherwise?: string): { class?: string; hint?: string } {
  return proposed.proposals.isProposed(path) ? { class: PREFILLED_FIELD_CLASS, hint: t('web.booking.proposal.hint') }
    : otherwise === undefined ? {} : { hint: otherwise };
}

/** What the server makes of the entry as it is now, beside its fields. */
const answer = computed(() => (proposed.preview.pending.value ? undefined : proposed.answered(rows.key(props.index))));
const converted = computed(() => {
  const { stockAmount, pricePerUnit } = answer.value ?? {};
  if (stockAmount === undefined) {
    return undefined;
  }
  return pricePerUnit === undefined ? t('web.bookings.purchase.stockAmount', [texts.amount(stockAmount)])
    : t('web.bookings.purchase.stockAmountAndPrice', [texts.amount(stockAmount), format.price(pricePerUnit), stockAmount.unit.abbreviation]);
});
const days = computed(() => {
  const { openedOn, frozenOn } = answer.value ?? {};
  return [openedOn === undefined ? undefined : t('web.lookup.stock.openedOn', [format.date(openedOn)]),
    frozenOn === undefined ? undefined : t('web.lookup.stock.frozenOn', [format.date(frozenOn)])].filter((text) => text !== undefined);
});
</script>

<template>
  <div class="initial-stock-line" role="group" :aria-label="name">
    <div class="initial-stock-line__head">
      <strong aria-hidden="true">{{ name }}</strong>
      <UiButton variant="quiet" icon="close" :label="t('web.lookup.stock.remove', [format.number(index + 1)])"
        :blocked="form.busy.value" @click="stock.remove(index)" />
    </div>
    <AmountFields :amount="form.bind(at.amount)" :unit="{ ...form.bind(at.unit), ...mark(at.unit) }" :units="stock.units(index)" />
    <p v-if="converted !== undefined" class="initial-stock-line__note">{{ converted }}</p>
    <UiCheckbox v-if="code !== ''" v-bind="form.bind<boolean>(at.isOfPackage)" :label="t('web.lookup.stock.ofPackage', [code])"
      :hint="t('web.lookup.stock.ofPackageHint')" />
    <div class="initial-stock-line__fields">
      <UiSelectField v-bind="{ ...form.bind(at.locationId), ...mark(at.locationId) }" :label="t('web.booking.record.location')"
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
      <UiDateField v-else v-bind="{ ...form.bind(at.dueDate), ...mark(at.dueDate, t('web.bookings.purchase.noDueDate')) }"
        :label="t('web.booking.date.due')" />
      <UiDateField v-bind="{ ...form.bind(at.chillFrom), ...mark(at.chillFrom) }" :label="t('web.booking.date.chillFrom')" />
      <UiDateField v-bind="{ ...form.bind(at.purchasedOn), ...mark(at.purchasedOn) }"
        :label="t('web.bookings.purchase.purchasedOn')" />
    </div>
    <UiCheckbox v-bind="form.bind<boolean>(at.opened)" :label="t('web.bookings.purchase.opened')" />
    <p v-for="day in days" :key="day" class="initial-stock-line__note">{{ day }}</p>
    <div class="initial-stock-line__fields">
      <UiSelectField v-bind="{ ...form.bind(at.containerTypeId), ...mark(at.containerTypeId) }" :label="t('web.booking.record.containerType')"
        :options="containerTypes" :placeholder="t('web.booking.record.none')" />
      <UiDecimalField v-bind="{ ...form.bind(at.tareWeight), ...mark(at.tareWeight) }"
        :label="t('web.booking.record.tareWeight')" :fraction-digits="AMOUNT.fractionDigits" :min="0" />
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
