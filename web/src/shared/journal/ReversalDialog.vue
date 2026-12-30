<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, shallowRef, watch } from 'vue';
import { useRouter } from 'vue-router';
import { isApiError, type ApiError } from '@/api';
import BlockingBookings from '@/shared/booking/BlockingBookings.vue';
import { BookingFields, BookingHeadFields, EMPTY_HEAD, headRequest, useBookingForm } from '@/shared/booking/form';
import { JOURNAL_ROUTE, journalOf, reversalOf, type BlockingBooking } from '@/shared/booking/reversal';
import { isRefusal } from '@/shared/composables/lostAnswer';
import type { PageAccess } from '@/shared/composables/pageAccess';
import { stayCount, TRY_AGAIN, type StoredText } from '@/shared/form';
import { useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { UiDialog } from '@/shared/ui';
import type { JournalLine } from './journalLines';
import { useJournalTexts } from './journalTexts';
import { useLeftNotice } from './leftNotice';

/**
 * W21.3, FM-BK-3: reverses the whole booking a line belongs to, with a reason (FM-BK-4) and a note, exactly once (D54). What is
 * in the way is named by the server; the later bookings lead to their place in the journal. One instance per opening.
 */
const props = defineProps<{
  access: PageAccess;
  line: JournalLine;
  /**
   * It was reversed. A function and no event, which Vue would drop once the dialog has gone. `isLeaving`: the user asked for
   * another page or address meanwhile.
   */
  reversed: (line: JournalLine, isLeaving: boolean) => unknown;
}>();
const emit = defineEmits<{
  /** The stock may be other than the page shows (a lost answer, a refusal); the dialog stays open. */
  changed: [];
  close: [];
}>();
const { t, locale } = useText();
const format = useFormat();
const texts = useJournalTexts();
const router = useRouter();
const blockedBy = shallowRef<readonly BlockingBooking[]>([]);
const post = reversalOf(props.line.transactionId);
/** Why the last attempt failed. */
let failure: { error: ApiError; language: string } | undefined;

const booking = useBookingForm({
  kind: 'reversal', type: 'REVERSAL', initial: { ...EMPTY_HEAD },
  request: headRequest,
  async send(body, headers) {
    blockedBy.value = [];
    failure = undefined;
    const language = locale.value;
    try {
      return await post(body, headers);
    } catch (error) {
      if (isApiError(error)) {
        blockedBy.value = error.blockedBy;
        failure = { error, language };
      }
      throw error;
    }
  },
  refresh: () => Promise.resolve(undefined), // the page has read its rows again already; nothing here is made of them
  events: { booked: () => props.reversed(props.line, booking.form.leaveRequested()), changed: () => emit('changed') },
});
const name = computed(() => texts.name(props.line));

/** W00.7: whoever asked for another page while it was sent, and does not stay after all, will not read the message of the form. */
const sayElsewhere = useLeftNotice(props.access);
let isLeaving = false;
let staysBefore = 0;
watch(booking.form.busy, (isSending) => {
  isLeaving = !isSending && booking.form.leaveRequested();
  staysBefore = stayCount();
}, { flush: 'sync' });
onBeforeUnmount(() => {
  if (isLeaving && stayCount() === staysBefore && failure !== undefined) {
    const args = texts.nameArguments(props.line);
    sayElsewhere(isRefusal(failure.error)
      ? { key: textKey('web.journal.reversal.refusedElsewhere'), args: [...args, failure.error.detail],
        server: { language: failure.language, foreign: TRY_AGAIN } }
      : { key: textKey('web.journal.reversal.lostElsewhere'), args });
  }
});

/** Q-UX-1: the first field of the dialog as it will be; `undefined` until it is known whether there are reasons. */
const firstField = computed(() => {
  const { types, hasKeys } = booking.head;
  return hasKeys.value ? 'keyId' : types.records.value !== undefined || types.failed.value ? 'note' : undefined;
});
const frame = (): HTMLElement | null => document.getElementById(booking.frameId);
function leadToFirstField(): void {
  const field = firstField.value;
  ((field === undefined ? null : document.getElementById(booking.form.idOf(field))) ?? frame())?.focus();
}
onMounted(async () => {
  await nextTick(); // the dialog has given the focus to the first field there is
  leadToFirstField();
});
watch(firstField, () => {
  if (document.activeElement === frame()) { // else the user has begun already
    leadToFirstField();
  }
}, { flush: 'post' });

/** W04.4: a scan says nothing about a reversal. */
const scanNotUsed = (code: string): Promise<StoredText> =>
  Promise.resolve({ key: textKey('web.journal.reversal.scanNotUsed'), args: [code] });

async function close(): Promise<void> {
  if (await booking.confirmDiscard()) {
    failure = undefined; // it was read in the form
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
    <BookingFields :booking="booking" :book-label="t('web.journal.reversal.action')" :further-scan="scanNotUsed" @cancel="close">
      <p class="reversal__text"><strong>{{ name }}</strong></p>
      <p class="reversal__text">
        {{ t('web.journal.reversal.effect') }}
        <template v-if="line.transactionRows > 1">
          {{ t('web.journal.reversal.allRows', [format.number(line.transactionRows)]) }}
        </template>
      </p>
      <BookingHeadFields :booking="booking" :key-label="t('web.journal.reversal.reason')" without-time />
      <div v-if="blockedBy.length > 0">
        <p class="reversal__text" aria-hidden="true">{{ t('web.booking.undo.blockedBy') }}</p>
        <BlockingBookings :bookings="blockedBy" :leads="access.leadsTo(JOURNAL_ROUTE)" @follow="follow" />
      </div>
    </BookingFields>
  </UiDialog>
</template>

<style scoped>
.reversal__text {
  margin: 0;
}
</style>
