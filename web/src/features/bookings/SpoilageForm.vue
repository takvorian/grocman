<script setup lang="ts">
import { computed, useTemplateRef } from 'vue';
import { useSessionStore } from '@/app/stores/session';
import type { BookingResult, BookingStart } from '@/shared/booking';
import {
  AmountFields, BookingFields, BookingHeadFields, EntryChoice, lineAt, lineOf, PreviewStatus, ProductChoice, ShortageNote,
} from '@/shared/booking/form';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { UiCheckbox } from '@/shared/ui';
import { useSpoilage } from './spoilage';

/** W19.3, FM-BK-9: the form of a spoilage, in the dialog of the stock page and as a page of its own. */
const props = defineProps<{ start: BookingStart }>();
const emit = defineEmits<{ booked: [result: BookingResult]; changed: []; cancel: [] }>();
const UNIT = 'lines[0].unit';
const { t } = useText();
const format = useFormat();
const session = useSessionStore();
/** W05, D45: as on every other page that offers it. */
const mayCreate = computed(() => session.holdsAny(['MASTERDATA_WRITE']));
const choice = useTemplateRef('choice');
const { booking, product, entries, given, choose, units, effect, options, shown, isComplete } = useSpoilage(props.start,
  { booked: (result) => emit('booked', result), changed: () => emit('changed') });
const { form } = booking;

/** What is taken, with its value as the server says it; without a price nobody knows it. */
const taken = computed(() => shown.value?.entries.find((entry) => entry.taken !== undefined));

defineExpose({ confirmDiscard: () => booking.confirmDiscard(), startAnew: () => choose(undefined) });
</script>

<template>
  <BookingFields :booking="booking" :book-label="t('web.bookings.spoilage.book')"
    :given="given" :incomplete="product.chosen.value === undefined || !isComplete" @scan="choice?.takeScan($event)" @cancel="emit('cancel')">
    <ProductChoice :id="form.idOf('productId')" ref="choice" :chosen="product.chosen.value"
      :may-create="mayCreate" :blocked="form.busy.value" @choose="choose" />
    <template v-if="product.chosen.value !== undefined">
      <ReferenceFailure :list="product.details" :text="t('web.booking.product.detailsFailed')"
        :next-field="booking.frameId" />
      <ReferenceFailure :list="entries" :text="t('web.booking.entry.failed')"
        :next-field="form.idOf('lines[0].stockEntryId')" />
      <EntryChoice v-if="options.length > 0" v-bind="form.bind('lines[0].stockEntryId')" :label="t('web.booking.entry.label')"
        :options="options" :due-type="product.details.value.value?.dueType" :outdated="effect.outdated.value" required />
      <p v-else-if="entries.value.value !== undefined">{{ t('web.booking.entry.none') }}</p>
    </template>
    <template v-if="product.chosen.value !== undefined && isComplete">
      <UiCheckbox v-bind="form.bind<boolean>('whole')" :label="t('web.bookings.spoilage.whole')" />
      <ReferenceFailure :list="units.list" :text="t('web.booking.amount.unitsFailed')"
        :next-field="form.idOf('whole')" />
      <AmountFields v-if="!form.values.whole" :amount="form.bind('lines[0].amount')" :unit="form.bind('lines[0].unit')"
        :units="units.choices(UNIT)" :units-loading="units.isLoading(UNIT)" />
      <PreviewStatus :preview="effect" :next-field="form.idOf('whole')" />
      <ShortageNote v-if="shown !== undefined" :line="lineAt(0)" :shortage="shown" can-take @take="booking.takeAmount" />
      <template v-else>
        <ShortageNote v-for="shortage in booking.shortages.value" :key="shortage.field" :line="lineOf(shortage.field)"
          :shortage="shortage" can-take @take="booking.takeAmount" />
      </template>
      <p v-if="taken !== undefined" role="status">
        {{ taken.value === undefined ? t('web.bookings.spoilage.noValue')
          : t('web.bookings.spoilage.value', [format.price(taken.value)]) }}
      </p>
      <BookingHeadFields :booking="booking" :key-label="t('web.bookings.spoilage.reason')" />
    </template>
  </BookingFields>
</template>
