<script setup lang="ts">
import { computed } from 'vue';
import type { BookedEntry, BookingResult } from '@/shared/booking';
import { AmountFields, BookingFields, BookingHeadFields, EntrySummary, PreviewStatus } from '@/shared/booking/form';
import { useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { UiButton, UiDateField } from '@/shared/ui';
import { useCorrection, type CorrectedField } from './correction';
import CorrectionEffect from './CorrectionEffect.vue';
import CorrectionStatuses from './CorrectionStatuses.vue';

/** W03.7, FM-BK-16: the form that sets right one thing about an entry handed over by the stock page. */
const props = defineProps<{ field: CorrectedField; entry: BookedEntry }>();
const emit = defineEmits<{ booked: [result: BookingResult]; changed: []; cancel: [] }>();
const UNIT = 'lines[0].unit';
const { t } = useText();
const { booking, entry, isBookable, product, units, effect, shown, isUntouched, line, hasNoDueDate } =
  useCorrection(props.field, props.entry,
  { booked: (result) => emit('booked', result), changed: () => emit('changed') });
const { form } = booking;
const fieldPath = computed(() => (props.field === 'dueDate' ? 'lines[0].dueDate' : 'lines[0].chillFrom'));

defineExpose({ confirmDiscard: () => booking.confirmDiscard() });
</script>

<template>
  <BookingFields :booking="booking" :book-label="t('web.bookings.correction.book')" given :incomplete="!isBookable" @cancel="emit('cancel')">
    <EntrySummary :entry="entry" :due-type="product.details.value.value?.dueType" :next-field="booking.frameId"
      :unanswered="booking.hasUnanswered.value" />
    <ReferenceFailure :list="product.details" :text="t('web.booking.product.detailsFailed')" :next-field="booking.frameId" />
    <template v-if="!isBookable">
      <p v-if="hasNoDueDate">{{ t('web.bookings.purchase.neverExpires') }}</p>
      <div><UiButton variant="secondary" :label="t('web.form.cancel')" @click="emit('cancel')" /></div>
    </template>
    <template v-else>
      <ReferenceFailure :list="units.list" :text="t('web.booking.amount.unitsFailed')"
        :next-field="form.idOf('lines[0].amount')" />
      <AmountFields v-if="field === 'amount'" :amount="form.bind('lines[0].amount')" :unit="form.bind('lines[0].unit')"
        :units="units.choices(UNIT)" :units-loading="units.isLoading(UNIT)"
        :label="t('web.bookings.correction.counted')" />
      <UiDateField v-else v-bind="form.bind(fieldPath)" :label="field === 'dueDate' ? t('web.booking.date.due') : t('web.booking.date.chillFrom')"
        :hint="field === 'dueDate' ? t('web.bookings.correction.noDueDate') : t('web.bookings.correction.noChillFrom')" />
      <PreviewStatus :preview="effect" :next-field="booking.frameId" />
      <CorrectionEffect :line="shown" />
      <CorrectionStatuses :line="shown" :untouched="isUntouched" :version="line.version" />
      <BookingHeadFields :booking="booking" :key-label="t('web.bookings.correction.reason')" />
    </template>
  </BookingFields>
</template>
