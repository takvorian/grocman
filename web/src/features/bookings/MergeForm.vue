<script setup lang="ts">
import { computed, useTemplateRef } from 'vue';
import type { StockEntryResponse } from '@/api';
import type { BookingRequest, BookingResult } from '@/shared/booking';
import {
  BookingFields, BookingHeadFields, DueDateChoice, EntriesChoice, EntryFacts, FreezerConfirmation, PreviewStatus, ProductChoice,
} from '@/shared/booking/form';
import { useFormat } from '@/shared/format';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { PREFILLED_FIELD_CLASS, UiRadioGroup, UiSelectField } from '@/shared/ui';
import { MIXTURE, useMerge } from './merge';
import MergeEffect from './MergeEffect.vue';

/** W20.3, FM-BK-14: the form of a merge, in the dialog of the stock page and as a page of its own. */
const props = defineProps<{ start: Pick<BookingRequest<'merge'>, 'entries'> }>();
const emit = defineEmits<{ booked: [result: BookingResult]; changed: []; cancel: [] }>();
const { t } = useText();
const format = useFormat();
const choice = useTemplateRef('choice');
const { booking, product, entries, given, choose, selection, effect, proposals, locations, freezer, shown } = useMerge(props.start,
  { booked: (result) => emit('booked', result), changed: () => emit('changed') });
const { form } = booking;
const details = computed(() => product.details.value.value);
const { chosen, options, isPossible } = selection;
const targets = computed(() => chosen.value.map((entry) => ({ value: String(entry.id), entry, container: containerOf(entry) })));
const neverExpires = computed(() => details.value?.neverExpires === true);

const mark = (path: string) => (proposals.isProposed(path) ? { class: PREFILLED_FIELD_CLASS, hint: t('web.booking.proposal.hint') } : {});
const locationMark = computed(() => mark('locationId'));
/** An own date is no proposal, even one taken over from a rule; without any date the mixture never expires. */
const dueMark = computed(() => (form.values.dueDateRule === 'OWN' ? {}
  : form.values.dueDate === '' && shown.value !== undefined ? { hint: t('web.bookings.merge.noDueDate') } : mark('dueDate')));

/** FM-CT-4: the container is what the choice of the target is about. */
function containerOf({ containerType, tareWeight }: StockEntryResponse): string | undefined {
  const tare = tareWeight === undefined ? undefined : t('web.bookings.merge.tare', [format.number(tareWeight)]);
  return containerType === undefined ? tare : [containerType.name, tare].filter((part) => part !== undefined).join(', ');
}

defineExpose({ confirmDiscard: () => booking.confirmDiscard(), startAnew: () => choose(undefined) });
</script>

<template>
  <BookingFields :booking="booking" :book-label="t('web.bookings.merge.book')"
    :given="given" :incomplete="product.chosen.value === undefined || !isPossible" @scan="choice?.takeScan($event)" @cancel="emit('cancel')">
    <ProductChoice :id="form.idOf('productId')" ref="choice" :chosen="product.chosen.value" :may-create="false" :blocked="form.busy.value" @choose="choose" />
    <template v-if="product.chosen.value !== undefined">
      <ReferenceFailure :list="product.details" :text="t('web.booking.product.detailsFailed')" :next-field="booking.frameId" />
      <ReferenceFailure :list="entries" :text="t('web.booking.entry.failed')" :next-field="form.idOf('entryIds')" />
      <p v-if="entries.value.value !== undefined && !isPossible">
        {{ options.length === 0 ? t('web.booking.entry.none') : t('web.bookings.merge.impossible') }}</p>
      <EntriesChoice v-if="options.length > 0" v-bind="form.bind<string[]>('entryIds')" :label="t('web.booking.entries.label')" :options="options"
        :due-type="details?.dueType" />
    </template>
    <template v-if="product.chosen.value !== undefined && targets.length > 1">
      <UiRadioGroup v-bind="form.bind('targetEntryId')" :label="t('web.bookings.merge.target')" :options="targets" required>
        <template #option="{ option }">
          <EntryFacts :entry="option.entry" :due-type="details?.dueType">
            <span v-if="option.container !== undefined">{{ option.container }}</span>
          </EntryFacts>
        </template>
      </UiRadioGroup>
      <ReferenceFailure :list="locations.list" :text="t('web.booking.record.locationsFailed')" :next-field="form.idOf('locationId')" />
      <UiSelectField v-bind="{ ...form.bind('locationId'), ...locationMark }" :label="t('web.booking.record.location')"
        :options="locations.options(form.values.locationId)" :placeholder="t('web.booking.record.choose')" required />
      <FreezerConfirmation v-if="freezer.isAsked(MIXTURE)" :confirmation="form.bind<boolean>('confirmNotFreezable')" :product="product.chosen.value.name" />
      <DueDateChoice v-if="!neverExpires || shown?.dueDateEarliest !== undefined" :rule="form.bind('dueDateRule')"
        :date="{ ...form.bind('dueDate'), ...dueMark }" :earliest="shown?.dueDateEarliest" :latest="shown?.dueDateLatest" :without-own="neverExpires" />
      <PreviewStatus :preview="effect" :next-field="form.idOf('locationId')" />
      <MergeEffect :preview="shown" :entries="chosen" />
      <BookingHeadFields :booking="booking" />
    </template>
  </BookingFields>
</template>
