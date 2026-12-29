<script setup lang="ts">
import { computed, useTemplateRef } from 'vue';
import { useSessionStore } from '@/app/stores/session';
import type { BookingRequest, BookingResult } from '@/shared/booking';
import { BookingFields, BookingHeadFields, PreviewStatus, ProductChoice, type ChosenProduct } from '@/shared/booking/form';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { anyCode, CameraScan } from '@/shared/scan';
import { PREFILLED_FIELD_CLASS, UiButton, UiDateField, UiMessage, UiSelectField } from '@/shared/ui';
import { usePurchase } from './purchase';
import PurchaseLineFields from './PurchaseLineFields.vue';

/** W19.5, FM-BK-7: the form of a purchase, in the dialog of the stock page and as a page of its own. */
const props = defineProps<{ start: Pick<BookingRequest<'purchase'>, 'product'> }>();
const emit = defineEmits<{ booked: [result: BookingResult]; changed: []; cancel: [] }>();
const { t } = useText();
const format = useFormat();
const session = useSessionStore();
/** W05, D45: as on every other page that offers it. */
const mayCreate = computed(() => session.holdsAny(['MASTERDATA_WRITE']));
const choice = useTemplateRef('choice');
const fields = useTemplateRef('fields');
const purchase = usePurchase(props.start, { booked: (result) => emit('booked', result), changed: () => emit('changed') });
const { booking, product, given, choose, effect, rows, units, stores, locations, containerTypes, proposals } = purchase;
const { form } = booking;
async function chooseProduct(next: ChosenProduct | undefined): Promise<void> {
  const said = await choose(next);
  if (said !== undefined) {
    fields.value?.say(said);
  }
}
const isDayProposed = computed(() => proposals.isProposed('purchasedOn'));
/** The press waits for the units: it books nothing before the unit is on the page. */
const isPressWaiting = computed(() => form.busy.value && purchase.isUnitAwaited.value);
const isChosen = computed(() => product.chosen.value !== undefined);

defineExpose({ confirmDiscard: () => booking.confirmDiscard(), startAnew: () => choose(undefined) });
</script>

<template>
  <BookingFields ref="fields" :booking="booking" :book-label="t('web.bookings.purchase.book')" :given="given" :incomplete="!isChosen"
    :further-scan="isChosen ? purchase.furtherScan : undefined" @scan="choice?.takeScan($event)" @cancel="emit('cancel')">
    <ProductChoice :id="form.idOf('productId')" ref="choice" :chosen="product.chosen.value" :may-create="mayCreate"
      :blocked="form.busy.value" @choose="chooseProduct" />
    <template v-if="isChosen">
      <ReferenceFailure :list="product.details" :text="t('web.booking.product.detailsFailed')" :next-field="booking.frameId" />
      <ReferenceFailure :list="units.list" :text="t('web.booking.amount.unitsFailed')"
        :next-field="form.idOf('lines[0].amount')" />
      <ReferenceFailure :list="locations.list" :text="t('web.booking.record.locationsFailed')"
        :next-field="form.idOf('lines[0].locationId')" />
      <ReferenceFailure :list="containerTypes.list" :text="t('web.booking.record.containerTypesFailed')"
        :next-field="form.idOf('lines[0].containerTypeId')" />
      <PurchaseLineFields v-for="(_line, index) in rows.items" :key="rows.key(index)" :purchase="purchase" :index="index" />
      <div class="purchase-form__further">
        <UiButton variant="secondary" icon="add" :label="t('web.bookings.purchase.addEntry')" :blocked="form.busy.value"
          @click="purchase.addLine()" />
        <CameraScan :check="anyCode" :blocked="form.busy.value" @read="fields?.takeScan($event)" />
      </div>
      <UiMessage v-if="isPressWaiting" politeness="polite">{{ t('web.booking.amount.unitsAwaited') }}</UiMessage>
      <PreviewStatus :preview="effect" :next-field="form.idOf('lines[0].amount')" />
      <ReferenceFailure :list="stores.list" :text="t('web.booking.record.storesFailed')" :next-field="form.idOf('storeId')" />
      <div class="purchase-form__shared">
        <UiSelectField v-bind="form.bind('storeId')" :label="t('web.booking.record.store')"
          :options="stores.options(form.values.storeId)" :placeholder="t('web.booking.record.unknown')" />
        <UiDateField v-bind="form.bind('purchasedOn')" :label="t('web.bookings.purchase.purchasedOn')" :max="format.today()"
          :hint="isDayProposed ? t('web.booking.proposal.hint') : undefined"
          :class="{ [PREFILLED_FIELD_CLASS]: isDayProposed }" />
      </div>
      <BookingHeadFields :booking="booking" />
    </template>
  </BookingFields>
</template>

<style scoped>
.purchase-form__further {
  display: flex;
  flex-wrap: wrap;
  gap: var(--app-space-2);
}

.purchase-form__shared {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 12rem), 1fr));
  gap: var(--app-space-3);
  align-items: start;
}
</style>
