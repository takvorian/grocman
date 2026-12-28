<script setup lang="ts">
import { computed, shallowRef } from 'vue';
import { useRouter } from 'vue-router';
import { isApiError } from '@/api';
import BlockingBookings from '@/shared/booking/BlockingBookings.vue';
import { BookingHeadFields, EMPTY_HEAD, headRequest, useBookingForm } from '@/shared/booking/form';
import { journalOf, reversalOf, type BlockingBooking } from '@/shared/booking/reversal';
import { FormActions, FormStatus } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { ScanGuard } from '@/shared/scan';
import { UiDialog } from '@/shared/ui';
import type { JournalLine } from './journalLines';
import { useJournalTexts } from './journalTexts';

/**
 * W21.3, FM-BK-3: reverses the whole booking a line belongs to, with a reason (FM-BK-4) and a note, exactly once (D54). What is
 * in the way is named by the server; the later bookings lead to their place in the journal. One instance per opening.
 */
const props = defineProps<{ line: JournalLine }>();
const emit = defineEmits<{
  reversed: [];
  /** The stock may be other than the page shows (a lost answer, a refusal); the dialog stays open. */
  changed: [];
  close: [];
}>();
const { t } = useText();
const format = useFormat();
const texts = useJournalTexts();
const router = useRouter();
const blockedBy = shallowRef<readonly BlockingBooking[]>([]);
const post = reversalOf(props.line.transactionId);

const booking = useBookingForm({
  kind: 'reversal', type: 'REVERSAL', initial: { ...EMPTY_HEAD },
  request: headRequest,
  async send(body, headers) {
    blockedBy.value = [];
    try {
      return await post(body, headers);
    } catch (error) {
      blockedBy.value = isApiError(error) ? error.blockedBy : [];
      throw error;
    }
  },
  refresh: () => Promise.resolve(undefined), // the page has read its rows again already; nothing here is made of them
  events: { booked: () => emit('reversed'), changed: () => emit('changed') },
});
const name = computed(() => texts.name(props.line));

async function close(): Promise<void> {
  if (await booking.confirmDiscard()) {
    emit('close');
  }
}

async function follow(transactionId: number): Promise<void> {
  if (await booking.confirmDiscard()) {
    emit('close');
    await router.push(journalOf(transactionId));
  }
}
</script>

<template>
  <UiDialog open :title="t('web.journal.reversal.title')" :close-label="t('web.dialog.close')" @close="close">
    <form :id="booking.frameId" class="reversal" tabindex="-1" data-focus-home novalidate @submit.prevent="booking.submit()">
      <ScanGuard :text="textKey('web.journal.reversal.scanNotUsed')" />
      <p><strong>{{ name }}</strong></p>
      <p>
        {{ t('web.journal.reversal.effect') }}
        <template v-if="line.transactionRows > 1">
          {{ t('web.journal.reversal.allRows', [format.number(line.transactionRows)]) }}
        </template>
      </p>
      <BookingHeadFields :booking="booking" :key-label="t('web.journal.reversal.reason')" without-time />
      <FormStatus :form="booking.form" />
      <BlockingBookings :bookings="blockedBy" leads @follow="follow" />
      <FormActions :form="booking.form" :save-label="t('web.journal.reversal.action')" @cancel="close" />
    </form>
  </UiDialog>
</template>

<style scoped>
.reversal {
  display: flex;
  flex-direction: column;
  gap: var(--app-space-4);
  outline: none;
}

.reversal p {
  margin: 0;
}
</style>
