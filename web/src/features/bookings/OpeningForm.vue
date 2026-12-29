<script setup lang="ts">
import { computed, useTemplateRef } from 'vue';
import { useSessionStore } from '@/app/stores/session';
import type { BookingResult, BookingStart } from '@/shared/booking';
import {
  AmountFields, BookingFields, BookingHeadFields, EntryChoice, FreezerConfirmation, lineOf, PreviewStatus, ProductChoice, ShortageNote,
} from '@/shared/booking/form';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { PREFILLED_FIELD_CLASS, UiCheckbox, UiDateField, UiSelectField } from '@/shared/ui';
import { OPENED_PART, useOpening } from './opening';
import OpeningEffect from './OpeningEffect.vue';

/** W19.4, FM-BK-10: the form of an opening, in the dialog of the stock page and as a page of its own. */
const props = defineProps<{ start: BookingStart }>();
const emit = defineEmits<{ booked: [result: BookingResult]; changed: []; cancel: [] }>();
const UNIT = 'unit';
const { t } = useText();
const session = useSessionStore();
/** W05, D45: as on every other page that offers it. */
const mayCreate = computed(() => session.holdsAny(['MASTERDATA_WRITE']));
const choice = useTemplateRef('choice');
const { booking, product, entries, given, choose, units, effect, proposals, options, locations, freezer, shown,
  isComplete } = useOpening(props.start,
  { booked: (result) => emit('booked', result), changed: () => emit('changed') });
const { form } = booking;
const details = computed(() => product.details.value.value);

/** The marks of a proposal; an emptied due date is no proposal: the entry then keeps its own, once there is one. */
const dueMark = computed(() => (proposals.isProposed('dueDate') ? { class: PREFILLED_FIELD_CLASS, hint: t('web.booking.proposal.hint') }
  : form.values.dueDate === '' && form.values.stockEntryId !== '' ? { hint: t('web.bookings.dueKept') } : {}));
const locationMark = computed(() => (proposals.isProposed('locationId')
  ? { class: PREFILLED_FIELD_CLASS, hint: t('web.booking.proposal.hint') } : {}));
const isFreezingAsked = computed(() => freezer.isAsked(OPENED_PART));
/** Only what is the place of consumption is called so. */
const moveLabel = computed(() => {
  const place = details.value?.consumeLocation;
  const { move, locationId } = form.values;
  const isElsewhere = move && locationId !== '' && locationId !== String(place?.id);
  return place === undefined || isElsewhere ? t('web.bookings.opening.move') : t('web.bookings.opening.moveToConsume', [place.name]);
});

defineExpose({ confirmDiscard: () => booking.confirmDiscard(), startAnew: () => choose(undefined) });
</script>

<template>
  <BookingFields :booking="booking" :book-label="t('web.bookings.opening.book')"
    :given="given" :incomplete="product.chosen.value === undefined || !isComplete" @scan="choice?.takeScan($event)" @cancel="emit('cancel')">
    <ProductChoice :id="form.idOf('productId')" ref="choice" :chosen="product.chosen.value"
      :may-create="mayCreate" :blocked="form.busy.value" @choose="choose" />
    <template v-if="product.chosen.value !== undefined">
      <ReferenceFailure :list="product.details" :text="t('web.booking.product.detailsFailed')" :next-field="booking.frameId" />
      <ReferenceFailure :list="entries" :text="t('web.booking.entry.failed')" :next-field="form.idOf('stockEntryId')" />
      <EntryChoice v-if="options.length > 0" v-bind="form.bind('stockEntryId')" :label="t('web.booking.entry.label')"
        :options="options" :due-type="details?.dueType" :outdated="effect.outdated.value" required />
      <p v-else-if="entries.value.value !== undefined">{{ t('web.bookings.opening.none') }}</p>
    </template>
    <template v-if="product.chosen.value !== undefined && isComplete">
      <UiCheckbox v-bind="form.bind<boolean>('whole')" :label="t('web.bookings.opening.whole')" />
      <ReferenceFailure :list="units.list" :text="t('web.booking.amount.unitsFailed')"
        :next-field="form.idOf('whole')" />
      <AmountFields v-if="!form.values.whole" :amount="form.bind('amount')" :unit="form.bind('unit')"
        :units="units.choices(UNIT)"
        :units-loading="units.isLoading(UNIT)" />
      <ShortageNote v-for="shortage in booking.shortages.value" :key="shortage.field" :line="lineOf(shortage.field)"
        :shortage="shortage" can-take @take="booking.takeAmount" />
      <ReferenceFailure :list="locations.list" :text="t('web.booking.record.locationsFailed')" :next-field="form.idOf('move')" />
      <UiCheckbox v-bind="form.bind<boolean>('move')" :label="moveLabel" />
      <UiSelectField v-if="form.values.move" v-bind="{ ...form.bind('locationId'), ...locationMark }" :label="t('web.booking.record.location')"
        :options="locations.options(form.values.locationId)" :placeholder="t('web.booking.record.choose')" required />
      <FreezerConfirmation v-if="isFreezingAsked" :confirmation="form.bind<boolean>('confirmNotFreezable')"
        :product="product.chosen.value.name" />
      <UiDateField v-if="details?.neverExpires !== true" v-bind="{ ...form.bind('dueDate'), ...dueMark }" :label="t('web.booking.date.due')" />
      <PreviewStatus :preview="effect" :next-field="form.idOf('whole')" />
      <OpeningEffect :line="shown" />
      <BookingHeadFields :booking="booking" />
    </template>
  </BookingFields>
</template>
