<script setup lang="ts">
import { computed, useTemplateRef } from 'vue';
import { useSessionStore } from '@/app/stores/session';
import type { BookingResult, BookingStart } from '@/shared/booking';
import {
  BookingFields, BookingHeadFields, EffectList, EntryChoice, PreviewStatus, ProductChoice, useStockTexts,
} from '@/shared/booking/form';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { UiButton, UiMessage } from '@/shared/ui';
import { useSplit } from './split';
import SplitPartFields from './SplitPartFields.vue';

/** W20.2, FM-BK-13: the form of a split, in the dialog of the stock page and as a page of its own. */
const props = defineProps<{ start: BookingStart }>();
const emit = defineEmits<{ booked: [result: BookingResult]; changed: []; cancel: [] }>();
const { t } = useText();
const texts = useStockTexts();
const session = useSessionStore();
/** W05, D45: as on every other page that offers it. */
const mayCreate = computed(() => session.holdsAny(['MASTERDATA_WRITE']));
const choice = useTemplateRef('choice');
const split = useSplit(props.start, { booked: (result) => emit('booked', result), changed: () => emit('changed') });
const { booking, product, entries, hasMoved, given, choose, units, effect, options, locations, containerTypes, rows, rest,
  isComplete } = split;
const { form } = booking;
const staying = computed(() => (rest.value === undefined ? []
  : [t('web.bookings.split.stays', [texts.amount(rest.value.stockAmount), rest.value.location.name])]));

defineExpose({ confirmDiscard: () => booking.confirmDiscard(), startAnew: () => choose(undefined) });
</script>

<template>
  <BookingFields :booking="booking" :book-label="t('web.bookings.split.book')"
    :given="given" :incomplete="product.chosen.value === undefined || !isComplete" @scan="choice?.takeScan($event)" @cancel="emit('cancel')">
    <ProductChoice :id="form.idOf('productId')" ref="choice" :chosen="product.chosen.value"
      :may-create="mayCreate" :blocked="form.busy.value" @choose="choose" />
    <template v-if="product.chosen.value !== undefined">
      <ReferenceFailure :list="product.details" :text="t('web.booking.product.detailsFailed')" :next-field="booking.frameId" />
      <ReferenceFailure :list="entries" :text="t('web.booking.entry.failed')" :next-field="form.idOf('stockEntryId')" />
      <EntryChoice v-if="options.length > 0" v-bind="form.bind('stockEntryId')" :label="t('web.booking.entry.label')"
        :options="options" :due-type="product.details.value.value?.dueType" :outdated="effect.outdated.value" required />
      <p v-else-if="entries.value.value !== undefined">{{ t('web.booking.entry.none') }}</p>
      <UiMessage v-if="hasMoved" tone="info" politeness="polite">{{ t('web.booking.entry.moved') }}</UiMessage>
    </template>
    <template v-if="product.chosen.value !== undefined && isComplete">
      <ReferenceFailure :list="units.list" :text="t('web.booking.amount.unitsFailed')"
        :next-field="form.idOf('parts[0].amount')" />
      <ReferenceFailure :list="locations.list" :text="t('web.booking.record.locationsFailed')" :next-field="form.idOf('parts[0].locationId')" />
      <ReferenceFailure :list="containerTypes.list" :text="t('web.booking.record.containerTypesFailed')"
        :next-field="form.idOf('parts[0].containerTypeId')" />
      <SplitPartFields v-for="(_part, index) in rows.items" :key="rows.key(index)" :split="split" :index="index" />
      <div>
        <UiButton variant="secondary" icon="add" :label="t('web.bookings.split.add')" :blocked="form.busy.value" @click="split.addPart()" />
      </div>
      <PreviewStatus :preview="effect" :next-field="form.idOf('parts[0].amount')" />
      <EffectList :sentences="staying" :label="t('web.bookings.split.rest')" />
      <BookingHeadFields :booking="booking" />
    </template>
  </BookingFields>
</template>
