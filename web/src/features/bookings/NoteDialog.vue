<script setup lang="ts">
import { onMounted } from 'vue';
import type { BookingRequest, BookingResult } from '@/shared/booking';
import { EntrySummary, NOTE_MAX_LENGTH } from '@/shared/booking/form';
import { maxLength } from '@/shared/form';
import { textKey, useText } from '@/shared/i18n';
import { RecordDialog } from '@/shared/record';
import { ScanGuard } from '@/shared/scan';
import { UiTextArea } from '@/shared/ui';
import { useEntryDetails } from './entryDetails';

/** W03.7: the note of an entry; an empty one is none. */
const props = defineProps<{ request: BookingRequest<'note'> }>();
const emit = defineEmits<{ booked: [result: BookingResult]; changed: []; close: [] }>();
const { t } = useText();
const { dialog, entry } = useEntryDetails({
  id: 'entry-note', entry: props.request.entry, initial: { note: '' },
  rules: { note: [maxLength(NOTE_MAX_LENGTH)] },
  values: ({ note = '' }) => ({ note }),
  changed: ({ note }) => ({ note: note.trim() === '' ? null : note.trim() }),
  events: { booked: (result) => emit('booked', result), changed: () => emit('changed'), close: () => emit('close') },
});
const { form } = dialog;
onMounted(() => document.getElementById(form.idOf('note'))?.focus());
</script>

<template>
  <RecordDialog :dialog="dialog" :title="t('web.booking.note')">
    <ScanGuard :text="textKey('web.bookings.details.scanNotUsed')" />
    <EntrySummary :entry="entry" :next-field="form.idOf('note')" />
    <UiTextArea v-bind="form.bind('note')" :label="t('web.booking.note')" :rows="4" />
  </RecordDialog>
</template>
