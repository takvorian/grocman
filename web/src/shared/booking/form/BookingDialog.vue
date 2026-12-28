<script setup lang="ts">
import { computed } from 'vue';
import { useText } from '@/shared/i18n';
import { UiDialog } from '@/shared/ui';
import { BOOKING_KINDS } from '../kinds';
import type { BookingKind } from '../requests';

/**
 * W03.3, W19: the dialog around the form of a booking, for the seam (`bookingDialogs.ts`). Escape, the close button and
 * `cancel` of the slot ask `confirmDiscard` first, which answers "no" while the booking is being sent.
 */
const props = defineProps<{ kind: BookingKind; confirmDiscard: () => Promise<boolean> | undefined }>();
const emit = defineEmits<{ close: [] }>();
defineSlots<{ default: (scope: { cancel: () => Promise<void> }) => unknown }>();
const { t } = useText();
const title = computed(() => t(BOOKING_KINDS[props.kind].label));

async function close(): Promise<void> {
  if (await props.confirmDiscard() !== false) {
    emit('close');
  }
}
</script>

<template>
  <UiDialog open :title="title" :close-label="t('web.dialog.close')" @close="close">
    <slot :cancel="close" />
  </UiDialog>
</template>
