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
import { BOOKING_KINDS, openedBooking, type BookingResult, type OpenBooking } from '@/shared/booking';

/**
 * W03.3: draws the dialog of the booking a page asked for (`openBooking`) above that page. The caller gets its answer in any
 * case: when the page below changes, the session ends, the dialog cannot be loaded or the user may not book, that nothing was
 * booked.
 */
const route = useRoute();
const session = useSessionStore();
const booking = openedBooking();
/** The dialog on the page, with the booking it was loaded for; `opening` makes each one new. */
const shown = shallowRef<{ booking: OpenBooking; dialog: Component; opening: number }>();
let openings = 0;

async function show(asked: OpenBooking): Promise<void> {
  try {
    const { default: dialog } = await asked.load();
    if (booking.value === asked) { // else given up while it loaded
      openings += 1;
      shown.value = { booking: asked, dialog, opening: openings };
    }
  } catch (error) {
    asked.answer(undefined);
    throw error; // the global handler says it
  }
}

const giveUp = (): void => booking.value?.answer(undefined);

watch(booking, (asked) => {
  shown.value = undefined;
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

function booked(result: BookingResult): void {
  shown.value?.booking.answer(result);
}
</script>

<template>
  <component :is="shown.dialog" v-if="shown !== undefined" :key="shown.opening" :request="shown.booking.request"
    @booked="booked" @changed="shown.booking.changed()" @close="giveUp" />
</template>
