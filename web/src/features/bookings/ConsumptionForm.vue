<script setup lang="ts">
import { computed, useTemplateRef } from 'vue';
import { useSessionStore } from '@/app/stores/session';
import { BOOKING_KINDS, type BookingResult, type BookingStart } from '@/shared/booking';
import {
  AmountFields, BookingFields, BookingHeadFields, EntryChoice, PreviewStatus, ProductChoice, ShortageNote, useStockTexts,
} from '@/shared/booking/form';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { UiCheckbox, UiMessage } from '@/shared/ui';
import { useConsumption } from './consumption';

/** W19.2, FM-BK-8, D58: the form of a consumption, in the dialog of the stock page and as a page of its own. */
const props = defineProps<{ start: BookingStart }>();
const emit = defineEmits<{ booked: [result: BookingResult]; changed: []; cancel: [] }>();
const { t } = useText();
const texts = useStockTexts();
const session = useSessionStore();
/** W05, D45: as on every other page that offers it. */
const mayCreate = computed(() => session.holdsAny(['MASTERDATA_WRITE']));
const choice = useTemplateRef('choice');
const {
  booking, product, entries, choose, order, effect, quickAmounts, line, options, takenEntries, chooseAmount, takeAvailable,
} = useConsumption(props.start, { booked: (result) => emit('booked', result), changed: () => emit('changed') });
const { form } = booking;

const dueType = computed(() => product.details.value.value?.dueType);
const expired = computed(() => takenEntries.value.filter(texts.isExpired));
const shown = computed(() => effect.value.value ?? []);
/** What is there of the product; with an amount entered the lines of its preview say it themselves. */
const available = computed(() => order.value.value);

defineExpose({ confirmDiscard: () => booking.confirmDiscard(), startAnew: () => choose(undefined) });
</script>

<template>
  <BookingFields :booking="booking" :book-label="t(BOOKING_KINDS.consumption.label)"
    :incomplete="product.chosen.value === undefined" @scan="choice?.takeScan($event)" @cancel="emit('cancel')">
    <ProductChoice :id="form.idOf('productId')" ref="choice" :chosen="product.chosen.value"
      :may-create="mayCreate" :blocked="form.busy.value" @choose="choose">
      <template v-if="available !== undefined">
        {{ t('web.bookings.consumption.inStock', [texts.single(available.available)]) }}
      </template>
    </ProductChoice>
    <template v-if="product.chosen.value !== undefined">
      <ReferenceFailure :list="product.details" :text="t('web.booking.product.detailsFailed')"
        :next-field="form.idOf('lines[0].amount')" />
      <AmountFields :amount="form.bind('lines[0].amount')" :unit="form.bind('lines[0].unit')" :units="product.units.value"
        :quick-amounts="quickAmounts" @quick="chooseAmount" />
      <PreviewStatus :preview="effect" :next-field="form.idOf('lines[0].amount')" />
      <template v-if="shown.length > 0">
        <ShortageNote v-for="(shownLine, index) in shown" :key="index" :shortage="shownLine" :further="index > 0"
          :can-take="shown.length === 1" @take="takeAvailable" />
      </template>
      <template v-else>
        <ShortageNote v-for="shortage in booking.shortages.value" :key="shortage.field" :shortage="shortage" refused can-take
          @take="takeAvailable" />
        <ShortageNote v-if="available !== undefined" :shortage="available" />
      </template>
      <ReferenceFailure :list="order" :text="t('web.booking.entry.orderFailed')"
        :next-field="form.idOf('lines[0].stockEntryId')" />
      <ReferenceFailure :list="entries" :text="t('web.booking.entry.failed')"
        :next-field="form.idOf('lines[0].stockEntryId')" />
      <EntryChoice v-if="options.length > 0" v-bind="form.bind('lines[0].stockEntryId')" :label="t('web.booking.entry.label')"
        :options="options" :suggestion="t('web.bookings.consumption.useFirst')" :due-type="dueType" />
      <p v-else-if="available !== undefined">{{ t('web.booking.entry.none') }}</p>
      <UiCheckbox v-if="line.stockEntryId !== ''" v-bind="form.bind<boolean>('takeRest')"
        :label="t('web.bookings.consumption.takeRest')" />
      <UiMessage v-if="expired.length > 0" :tone="dueType === 'USE_BY' ? 'error' : 'info'" politeness="polite">
        {{ dueType === 'USE_BY' ? t('web.bookings.consumption.useByPassed') : t('web.bookings.consumption.datePassed') }}
      </UiMessage>
      <BookingHeadFields :booking="booking" />
    </template>
  </BookingFields>
</template>
