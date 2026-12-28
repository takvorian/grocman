<script setup lang="ts">
import { UiPageHeader } from '@/shared/ui';
import { bookingDone } from '../confirmation';
import type { BookingKind, BookingResult } from '../requests';
import { stockChanged } from '../stockRevision';

/**
 * W00.2, W19: the page around the form of a booking: does for it what the host of the dialogs does (confirmation with
 * "undo", the revision of the stock). The page stays, ready for the next booking.
 */
const props = defineProps<{ kind: BookingKind; title: string }>();
defineSlots<{ default: (scope: { booked: (result: BookingResult) => void; changed: () => void }) => unknown }>();
const booked = (result: BookingResult): void => bookingDone(props.kind, result);
</script>

<template>
  <UiPageHeader :title="title" />
  <div class="booking-page"><slot :booked="booked" :changed="stockChanged" /></div>
</template>

<style scoped>
.booking-page {
  max-width: 44rem;
}
</style>
