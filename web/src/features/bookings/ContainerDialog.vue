<script setup lang="ts">
import { onMounted, watch } from 'vue';
import type { StockEntryPatchRequest } from '@/api';
import type { BookingRequest, BookingResult } from '@/shared/booking';
import { AMOUNT, EntrySummary, loadContainerTypes } from '@/shared/booking/form';
import { decimal } from '@/shared/form';
import { fromApiNumber, toApiNumber } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { RecordDialog, ReferenceFailure, useRecordChoice, useReferenceList } from '@/shared/record';
import { ScanGuard } from '@/shared/scan';
import { UiDecimalField, UiSelectField } from '@/shared/ui';
import { useEntryDetails } from './entryDetails';

/** W03.7, FM-CT-2: the container an entry is in and what that weighs, which the type proposes and the user may correct. */
const props = defineProps<{ request: BookingRequest<'container'> }>();
const emit = defineEmits<{ booked: [result: BookingResult]; changed: []; close: [] }>();
const { t } = useText();
const types = useReferenceList(loadContainerTypes);

const { dialog, entry, base } = useEntryDetails({
  id: 'entry-container', entry: props.request.entry, initial: { containerTypeId: '', tareWeight: '' },
  rules: {
    containerTypeId: [(...value) => typeChoice.available(...value)],
    tareWeight: [decimal({ ...AMOUNT, min: 0 })],
  },
  values: ({ containerType, tareWeight }) => ({ containerTypeId: String(containerType?.id ?? ''), tareWeight: fromApiNumber(tareWeight) }),
  // both always: the server would take the tare of a new type for one that is left out
  changed: ({ containerTypeId, tareWeight }): StockEntryPatchRequest =>
    ({ containerTypeId: containerTypeId === '' ? null : Number(containerTypeId), tareWeight: toApiNumber(tareWeight) }),
  refused: (error) => typeChoice.refused(error),
  events: { booked: (result) => emit('booked', result), changed: () => emit('changed'), close: () => emit('close') },
});
const { form } = dialog;
const typeChoice = useRecordChoice(form, 'containerTypeId', types, () => base.value.containerType);

/** The tare of the type that is chosen; back at the type of the entry, and without one, the entry keeps its own. */
watch(() => form.values.containerTypeId, (id) => {
  const { containerType, tareWeight } = base.value;
  const type = types.records.value?.find((record) => String(record.id) === id);
  form.propose('tareWeight', fromApiNumber(type === undefined || type.id === containerType?.id ? tareWeight : type.tareWeight));
});

onMounted(() => document.getElementById(form.idOf('containerTypeId'))?.focus());
</script>

<template>
  <RecordDialog :dialog="dialog" :title="t('web.booking.container')">
    <ScanGuard :text="textKey('web.bookings.details.scanNotUsed')" />
    <EntrySummary :entry="entry" :closed-text="t('web.bookings.details.closedContainer')" :next-field="form.idOf('containerTypeId')" />
    <ReferenceFailure :list="types" :text="t('web.booking.record.containerTypesFailed')" :next-field="form.idOf('containerTypeId')" />
    <UiSelectField v-bind="form.bind('containerTypeId')" :label="t('web.booking.record.containerType')" :options="typeChoice.options.value"
      :placeholder="t('web.booking.record.none')" />
    <UiDecimalField v-bind="form.bind('tareWeight')" :label="t('web.booking.record.tareWeight')" :fraction-digits="AMOUNT.fractionDigits" :min="0"
      :hint="t('web.bookings.details.tareHint')" />
  </RecordDialog>
</template>
