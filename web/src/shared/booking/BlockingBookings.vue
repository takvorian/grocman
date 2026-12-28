<script setup lang="ts">
import type { BookingTypeResponse } from '@/api';
import { useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import { journalOf, type BlockingBooking } from './reversal';

/**
 * FM-BK-3: the later bookings that are in the way of a reversal, oldest first as the server lists them. With `leads` each is a
 * link to its place in the journal; a plain press of it is left to the page (`follow`), which may have input to ask about.
 */
defineProps<{ bookings: readonly BlockingBooking[]; leads?: boolean }>();
const emit = defineEmits<{ follow: [transactionId: number] }>();
const { t } = useText();
const format = useFormat();
/** The contract names the type of a blocking record as a text; for a reversal it is that of a booking. */
type BookingType = BookingTypeResponse['bookingType'];

const textOf = ({ type, occurredAt }: BlockingBooking): string =>
  t('web.booking.undo.blocking', [t(enumKey('BookingType', type as BookingType)), format.dateTime(occurredAt)]);

function pressed(event: MouseEvent, id: number): void {
  if (event.button === 0 && !event.ctrlKey && !event.metaKey && !event.shiftKey && !event.altKey) {
    event.preventDefault();
    emit('follow', id);
  }
}
</script>

<template>
  <ul v-if="bookings.length > 0" class="blocking-bookings" :aria-label="t('web.booking.undo.blockedBy')">
    <li v-for="booking in bookings" :key="booking.id">
      <RouterLink v-if="leads" v-slot="{ href }" custom :to="journalOf(booking.id)">
        <a :href="href" @click="pressed($event, booking.id)">{{ textOf(booking) }}</a>
      </RouterLink>
      <template v-else>{{ textOf(booking) }}</template>
    </li>
  </ul>
</template>

<style scoped>
.blocking-bookings {
  margin: 0;
  padding-left: var(--app-space-4);
}
</style>
