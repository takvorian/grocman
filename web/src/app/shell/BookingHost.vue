<script lang="ts">
import { registerBookingDialogs, type BookingDialogs } from '@/shared/booking';

/** Every `src/features/<name>/bookingDialogs.ts`, found at build time like the features; the dialogs load when opened. */
const modules = import.meta.glob<{ default: BookingDialogs }>('../../features/*/bookingDialogs.ts', { eager: true });
Object.values(modules).forEach((module) => registerBookingDialogs(module.default));
</script>

<script setup lang="ts">
import { onBeforeUnmount, shallowRef, watch, type Component } from 'vue';
import { useRoute } from 'vue-router';
import { useSessionStore } from '@/app/stores/session';
import {
  BOOKING_KINDS, bookingDone, openedBooking, stockChanged, type BookedEntry, type BookingRequest, type BookingResult, type OpenBooking,
} from '@/shared/booking';

/**
 * W03.3: draws the dialog of the booking a page asked for (`openBooking`) above that page. The caller gets its answer in any
 * case: when the page below changes, the session ends, the dialog cannot be loaded or the user may not book, that nothing was
 * booked. What was booked is confirmed with "undo" (W00.8, `bookingDone`). Whatever a dialog reports about the stock reaches
 * every page through the revision of the stock (`stockChanged`).
 */
const route = useRoute();
const session = useSessionStore();
const booking = openedBooking();
/** The dialog on the page, with the booking it was loaded for. */
const shown = shallowRef<{ booking: OpenBooking; dialog: Component }>();

async function show(asked: OpenBooking): Promise<void> {
  try {
    const { default: dialog } = await asked.load();
    if (booking.value === asked) { // else given up while it loaded
      shown.value = { booking: asked, dialog };
    }
  } catch (error) {
    asked.answer(undefined);
    throw error; // the global handler says it
  }
}

const giveUp = (): void => booking.value?.answer(undefined);

watch(booking, (asked) => {
  shown.value = undefined; // the dialog before leaves the page at once, so that each opening is a new one
  if (asked === undefined) {
    return undefined;
  }
  if (!session.holdsAny([BOOKING_KINDS[asked.request.kind].permission])) {
    giveUp();
    return undefined;
  }
  return show(asked);
});
watch(() => route.path, giveUp);
onBeforeUnmount(giveUp);

/** What the confirmation names when there is no transaction: the product of the request. */
function subjectOf(request: BookingRequest): string | undefined {
  const { product, entry, entries } = request as { product?: { name: string }; entry?: BookedEntry; entries?: BookedEntry[] };
  return product?.name ?? (entry ?? entries?.[0])?.entry.product.name;
}

function booked(asked: OpenBooking, result: BookingResult): void {
  bookingDone(asked.request.kind, result, subjectOf(asked.request)); // before the answer: who waits for it waits for the reading this starts, too
  asked.answer(result);
}
</script>

<template>
  <component :is="shown.dialog" v-if="shown !== undefined" :request="shown.booking.request"
    @booked="booked(shown.booking, $event)" @changed="stockChanged" @close="shown.booking.answer(undefined)" />
</template>
