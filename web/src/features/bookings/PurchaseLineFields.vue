<script setup lang="ts">
import { computed } from 'vue';
import { AMOUNT, AmountFields, FreezerConfirmation, lineAt, PRICE, useStockTexts } from '@/shared/booking/form';
import { installationCurrency, useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { PREFILLED_FIELD_CLASS, UiButton, UiCheckbox, UiDateField, UiDecimalField, UiSelectField, UiTextField } from '@/shared/ui';
import type { Purchase } from './purchase';
import PurchasePackage from './PurchasePackage.vue';

/** W19.5, FM-BK-7: the fields of one entry a purchase makes. What the server proposes is marked until the user changes it. */
const props = defineProps<{ purchase: Purchase; index: number }>();
const { t } = useText();
const format = useFormat();
const texts = useStockTexts();
const { booking: { form }, product, rows, units, locations, containerTypes, freezer, proposals, effect } = props.purchase;
const key = computed(() => rows.key(props.index));
const line = computed(() => rows.items[props.index]);
/** The paths of the fields of this line. */
const at = computed(() => {
  const path = lineAt(props.index);
  return { package: `${path}.productBarcodeId`, amount: `${path}.amount`, unit: `${path}.unit`, price: `${path}.price`, locationId: `${path}.locationId`,
    confirmation: `${path}.confirmNotFreezable`, dueDate: `${path}.dueDate`, chillFrom: `${path}.chillFrom`, opened: `${path}.opened`,
    containerTypeId: `${path}.containerTypeId`, tareWeight: `${path}.tareWeight`, note: `${path}.note` };
});
const answer = computed(() => props.purchase.shown(key.value));

/** The marks of a proposal; `otherwise`: the hint of the field without one; `unknown`: of an empty one while nobody knows whether it stays so (D62). */
function mark(path: string, otherwise?: string, unknown?: string): { class?: string; hint?: string } {
  if (proposals.isProposed(path)) {
    return { class: PREFILLED_FIELD_CLASS, hint: path === at.value.price ? priceOrigin.value : t('web.booking.proposal.hint') };
  }
  if (unknown !== undefined && form.bind(path).modelValue === '' && line.value?.answered !== true) {
    return effect.failed.value ? { hint: unknown } : {};
  }
  return otherwise === undefined ? {} : { hint: otherwise };
}

/** D62: where the price comes from, as far as the server says it. */
const priceOrigin = computed(() => {
  const proposal = answer.value?.priceProposal;
  if (proposal === undefined) {
    return t('web.booking.proposal.hint');
  }
  if (proposal.date === undefined) {
    return t('web.bookings.purchase.priceOfBarcode');
  }
  return proposal.store === undefined ? t('web.bookings.purchase.priceOfDay', [format.date(proposal.date)])
    : t('web.bookings.purchase.priceOfStore', [format.date(proposal.date), proposal.store.name]);
});

/** FM-U-5, FM-BK-7, D62: what the server makes of the amount and of the price that stands in the field, entered or proposed. */
const converted = computed(() => {
  const { stockAmount, pricePerUnit: ofEntered, proposedPricePerUnit } = answer.value ?? {};
  if (stockAmount === undefined) {
    return undefined;
  }
  const pricePerUnit = ofEntered ?? (proposals.isProposed(at.value.price) ? proposedPricePerUnit : undefined);
  return pricePerUnit === undefined ? t('web.bookings.purchase.stockAmount', [texts.amount(stockAmount)])
    : t('web.bookings.purchase.stockAmountAndPrice', [texts.amount(stockAmount), format.price(pricePerUnit), stockAmount.unit.abbreviation]);
});
</script>

<template>
  <div v-if="line !== undefined" class="purchase-line" role="group" data-focus-home tabindex="-1"
    :aria-label="t('web.bookings.purchase.entry', [format.number(index + 1)])">
    <div v-if="rows.items.length > 1" class="purchase-line__head">
      <strong aria-hidden="true">{{ t('web.bookings.purchase.entry', [format.number(index + 1)]) }}</strong>
      <UiButton variant="quiet" icon="close" :label="t('web.bookings.purchase.removeEntry', [format.number(index + 1)])"
        :blocked="form.busy.value" @click="purchase.removeLine(index)" />
    </div>
    <PurchasePackage v-if="line.productBarcodeId !== ''" v-bind="form.bind(at.package)" :scanned="purchase.packageOf(line.productBarcodeId)"
      :blocked="form.busy.value" @remove="purchase.removePackage(index)" />
    <AmountFields :amount="form.bind(at.amount)" :unit="{ ...form.bind(at.unit), ...mark(at.unit) }"
      :units="units.choices(at.unit)"
      :units-loading="units.isLoading(at.unit)" />
    <p v-if="converted !== undefined" class="purchase-line__converted">{{ converted }}</p>
    <div class="purchase-line__fields">
      <UiDecimalField v-bind="{ ...form.bind(at.price), ...mark(at.price) }" :fraction-digits="PRICE.fractionDigits" :min="0"
        :label="t('web.bookings.purchase.price', [installationCurrency])" />
      <UiSelectField v-bind="{ ...form.bind(at.locationId), ...mark(at.locationId) }" :label="t('web.booking.record.location')"
        :options="locations.options(line.locationId)" :placeholder="t('web.booking.record.choose')" required />
    </div>
    <FreezerConfirmation v-if="freezer.isAsked(key)" :confirmation="form.bind<boolean>(at.confirmation)"
      :product="product.chosen.value?.name ?? ''" />
    <div class="purchase-line__fields">
      <p v-if="product.details.value.value?.neverExpires === true" class="purchase-line__note">
        {{ t('web.bookings.purchase.neverExpires') }}
      </p>
      <UiDateField v-else v-bind="{ ...form.bind(at.dueDate), ...mark(at.dueDate, t('web.bookings.purchase.noDueDate'), t('web.booking.proposal.unknownDay')) }"
        :label="t('web.booking.date.due')" />
      <UiDateField v-bind="{ ...form.bind(at.chillFrom), ...mark(at.chillFrom, undefined, t('web.booking.proposal.unknownDay')) }" :label="t('web.booking.date.chillFrom')" />
    </div>
    <UiCheckbox v-bind="form.bind<boolean>(at.opened)" :label="t('web.bookings.purchase.opened')" />
    <div class="purchase-line__fields">
      <UiSelectField v-bind="{ ...form.bind(at.containerTypeId), ...mark(at.containerTypeId, undefined, t('web.booking.proposal.unknown')) }"
        :label="t('web.booking.record.containerType')" :options="containerTypes.options(line.containerTypeId)"
        :placeholder="t('web.booking.record.none')" />
      <UiDecimalField v-bind="{ ...form.bind(at.tareWeight), ...mark(at.tareWeight, undefined, t('web.booking.proposal.unknown')) }" :fraction-digits="AMOUNT.fractionDigits"
        :min="0" :label="t('web.booking.record.tareWeight')" />
    </div>
    <UiTextField v-bind="form.bind(at.note)" :label="t('web.bookings.purchase.entryNote')" />
  </div>
</template>

<style scoped>
.purchase-line {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-3);
  outline: none;
}

.purchase-line + .purchase-line {
  padding-top: var(--app-space-4);
  border-top: 1px solid var(--app-border);
}

.purchase-line__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--app-space-2);
}

.purchase-line__fields {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 12rem), 1fr));
  gap: var(--app-space-3);
  align-items: start;
}

.purchase-line__converted,
.purchase-line__note {
  margin: 0;
  color: var(--app-text-muted);
}
</style>
