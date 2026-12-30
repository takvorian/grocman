<script setup lang="ts">
import { computed } from 'vue';
import type { BookingRequest, BookingResult } from '@/shared/booking';
import { useText } from '@/shared/i18n';
import { UiButton, UiDialog } from '@/shared/ui';
import { bookingTest } from './testBookings';

/** Test support only: stands for the dialog of any booking, as a later package registers it. */
const props = defineProps<{ request: BookingRequest }>();
const emit = defineEmits<{ booked: [result: BookingResult]; close: []; changed: [] }>();
const { t } = useText();
const handedOver = computed(() => JSON.stringify(props.request));

async function book(): Promise<void> {
  await bookingTest.book(props.request);
  emit('booked', {});
}
</script>

<template>
  <UiDialog open :title="request.kind" :close-label="t('web.list.dismiss')" @close="emit('close')">
    <output>{{ handedOver }}</output>
    <template #footer>
      <UiButton :label="t('web.stock.book')" @click="book" />
      <UiButton :label="t('web.list.retry')" @click="emit('changed')" />
    </template>
  </UiDialog>
</template>
