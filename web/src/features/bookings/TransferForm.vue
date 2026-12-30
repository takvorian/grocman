<script setup lang="ts">
import { computed, useTemplateRef } from 'vue';
import type { LocationResponse } from '@/api';
import { useSessionStore } from '@/app/stores/session';
import type { BookingResult, BookingStart } from '@/shared/booking';
import {
  AmountFields, BookingFields, BookingHeadFields, EntryChoice, FreezerConfirmation, lineOf, PreviewStatus, ProductChoice, ShortageNote,
} from '@/shared/booking/form';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { PREFILLED_FIELD_CLASS, UiCheckbox, UiDateField, UiMessage, UiSelectField } from '@/shared/ui';
import { MOVED_PART, useTransfer } from './transfer';
import TransferEffect from './TransferEffect.vue';

/** W20.1, FM-BK-11: the form of a transfer, in the dialog of the stock page and as a page of its own. */
const props = defineProps<{ start: BookingStart }>();
const emit = defineEmits<{ booked: [result: BookingResult]; changed: []; cancel: [] }>();
const UNIT = 'lines[0].unit';
const { t } = useText();
const session = useSessionStore();
/** W05, D45: as on every other page that offers it. */
const mayCreate = computed(() => session.holdsAny(['MASTERDATA_WRITE']));
const choice = useTemplateRef('choice');
const { booking, product, entries, hasMoved, given, choose, units, effect, proposals, options, locations, freezer, line, shown,
  isComplete } = useTransfer(props.start,
  { booked: (result) => emit('booked', result), changed: () => emit('changed') });
const { form } = booking;
const details = computed(() => product.details.value.value);

/** The marks of a proposal; an emptied due date is no proposal: the entry then keeps its own. */
const dueMark = computed(() => (proposals.isProposed('lines[0].dueDate') ? { class: PREFILLED_FIELD_CLASS, hint: t('web.booking.proposal.hint') }
  : line.value.dueDate === '' ? { hint: t('web.bookings.dueKept') } : {}));
const targetType = computed(() => (locations.list.records.value as readonly LocationResponse[] | undefined)
  ?.find(({ id }) => String(id) === line.value.locationId)?.type);
const isFreezingAsked = computed(() => freezer.isAsked(MOVED_PART));

defineExpose({ confirmDiscard: () => booking.confirmDiscard(), startAnew: () => choose(undefined) });
</script>

<template>
  <BookingFields :booking="booking" :book-label="t('web.bookings.transfer.book')"
    :given="given" :incomplete="product.chosen.value === undefined || !isComplete" @scan="choice?.takeScan($event)" @cancel="emit('cancel')">
    <ProductChoice :id="form.idOf('productId')" ref="choice" :chosen="product.chosen.value"
      :may-create="mayCreate" :blocked="form.busy.value" @choose="choose" />
    <template v-if="product.chosen.value !== undefined">
      <ReferenceFailure :list="product.details" :text="t('web.booking.product.detailsFailed')" :next-field="booking.frameId" />
      <ReferenceFailure :list="entries" :text="t('web.booking.entry.failed')" :next-field="form.idOf('lines[0].stockEntryId')" />
      <EntryChoice v-if="options.length > 0" v-bind="form.bind('lines[0].stockEntryId')" :label="t('web.booking.entry.label')"
        :options="options" :due-type="details?.dueType" :outdated="effect.outdated.value" required />
      <p v-else-if="entries.value.value !== undefined">{{ t('web.booking.entry.none') }}</p>
      <UiMessage v-if="hasMoved" tone="info" politeness="polite">{{ t('web.booking.entry.moved') }}</UiMessage>
    </template>
    <template v-if="product.chosen.value !== undefined && isComplete">
      <UiCheckbox v-bind="form.bind<boolean>('whole')" :label="t('web.bookings.transfer.whole')" />
      <ReferenceFailure :list="units.list" :text="t('web.booking.amount.unitsFailed')"
        :next-field="form.idOf('whole')" />
      <AmountFields v-if="!form.values.whole" :amount="form.bind('lines[0].amount')" :unit="form.bind('lines[0].unit')"
        :units="units.choices(UNIT)" :units-loading="units.isLoading(UNIT)" />
      <ShortageNote v-for="shortage in booking.shortages.value" :key="shortage.field" :line="lineOf(shortage.field)"
        :shortage="shortage" can-take @take="booking.takeAmount" />
      <ReferenceFailure :list="locations.list" :text="t('web.booking.record.locationsFailed')" :next-field="form.idOf('lines[0].locationId')" />
      <UiSelectField v-bind="form.bind('lines[0].locationId')" :label="t('web.bookings.transfer.target')"
        :options="locations.options(line.locationId)" :placeholder="t('web.booking.record.choose')" required />
      <FreezerConfirmation v-if="isFreezingAsked" :confirmation="form.bind<boolean>('lines[0].confirmNotFreezable')"
        :product="product.chosen.value.name" />
      <UiDateField v-if="details?.neverExpires !== true && line.locationId !== ''" v-bind="{ ...form.bind('lines[0].dueDate'), ...dueMark }"
        :label="t('web.booking.date.due')" />
      <PreviewStatus :preview="effect" :next-field="form.idOf('whole')" />
      <TransferEffect :line="shown" :target-type="targetType" />
      <BookingHeadFields :booking="booking" />
    </template>
  </BookingFields>
</template>
