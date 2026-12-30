<script setup lang="ts">
import type { JournalRowResponse } from '@/api';
import { useReachable } from '@/app/navigation/reachable';
import type { Reading } from '@/shared/composables/useReading';
import { useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import { ReferenceFailure } from '@/shared/record';
import { UiBadge } from '@/shared/ui';
import HomePanel from './HomePanel.vue';

/** W02.4: the latest rows of the journal; the way to all of them once its page is there and the user may open it. */
defineProps<{ reading: Reading<{ content: JournalRowResponse[] }> }>();
const PANEL_ID = 'home-bookings';
const JOURNAL = { name: 'journal' } as const;
const { t } = useText();
const format = useFormat();
const leadsTo = useReachable();

/** With its sign; what moved, was opened or got another date as a whole changed by nothing: then all of it (FM-BK-18). */
const amountOf = ({ booking: { amount, amountNew, unit } }: JournalRowResponse): string =>
  format.amount(amount === 0 ? amountNew : amount, unit.abbreviation);
</script>

<template>
  <HomePanel :id="PANEL_ID" :title="t('web.home.bookings')">
    <ReferenceFailure :list="reading" :text="t('web.home.bookingsFailed')" :next-field="PANEL_ID" />
    <template v-if="reading.value.value !== undefined">
      <p v-if="reading.value.value.content.length === 0">{{ t('web.home.noBookings') }}</p>
      <ul v-else class="home-wide home-lines">
        <li v-for="row in reading.value.value.content" :key="row.id" :class="{ 'home-lines--off': row.reversedByTransactionId !== undefined }">
          <span class="home-lines__time">{{ format.dateTime(row.occurredAt) }}</span>
          <UiBadge>{{ t(enumKey('BookingType', row.type)) }}</UiBadge>
          <span>{{ row.booking.product.name }}</span>
          <span>{{ amountOf(row) }}</span>
          <UiBadge v-if="row.reversedByTransactionId !== undefined" tone="muted">{{ t('web.home.reversed') }}</UiBadge>
        </li>
      </ul>
      <RouterLink v-if="leadsTo(JOURNAL.name)" :to="JOURNAL">{{ t('web.home.toJournal') }}</RouterLink>
    </template>
  </HomePanel>
</template>

<style scoped>
.home-lines__time {
  color: var(--app-text-muted);
}

.home-lines--off {
  color: var(--app-text-muted);
}
</style>
