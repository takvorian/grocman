import { computed, ref, shallowRef, watch } from 'vue';
import { api, call, isApiError, requestTimeout, type StockEntriesPatchRequest } from '@/api';
import { stockChanged } from '@/shared/booking';
import {
  EMPTY_HEAD, FREEZER_RULE, headRequest, useBookingForm, useBookingHead, useBookingPreview, useFreezerConfirmations, type BookingHead,
} from '@/shared/booking/form';
import { isAnswerLost } from '@/shared/composables/lostAnswer';
import { isLocalDateTime } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { SAVE_TIMEOUT_MS, type EntriesPreview, type SavedEntries } from './entryApi';
import { editOf, isAboutTable, saveRequest, type SaveValues } from './entryRequest';
import type { EntryReview, EntrySave } from './entrySave';

/**
 * W06.6, FM-BK-6: the booking of a save, in the view that shows what it will do. What stands in the table was fixed when the view opened;
 * the view asks for the rest: keys, note, time, whether the freezer sets due dates, and the confirmations for what is not freezable.
 *
 * Nothing is sent before the page has shown what the server makes of exactly this input; the only exception is the repetition of a save
 * whose answer was lost. While that is possible nothing in the view changes, and the preview is not asked: the entries may be as that
 * save has left them.
 */
export function useSaveForm(saving: EntrySave, review: EntryReview) {
  const { locale } = useText();
  const { states } = review;
  /** The latest answer; it stays while a save without an answer can be repeated, and with it the fields it asks for. */
  const seen = shallowRef<EntriesPreview>();
  /** What a save answered, until the form has gone through with it. */
  let answer: SavedEntries | undefined;
  /** Set before anybody hears of the lost answer; the form knows it only after that. */
  const isLost = ref(false);

  const booking = useBookingForm<SaveValues, StockEntriesPatchRequest>({
    kind: 'entries', type: 'INVENTORY',
    initial: { ...EMPTY_HEAD, transferKeyId: '', useDefaults: true, entries: states.map(() => ({ confirmNotFreezable: false })) },
    rules: {
      transferKeyId: [(value) => (seen.value?.transfer?.keyRequired === true && value === ''
        ? { code: 'REQUIRED', key: textKey('web.booking.form.keyRequired') } : undefined)],
      'entries[].confirmNotFreezable': [FREEZER_RULE],
    },
    labels: {
      keyId: textKey('web.stockEntries.save.correctionKey'), transferKeyId: textKey('web.stockEntries.save.transferKey'),
      'entries[].confirmNotFreezable': textKey('web.booking.freezer.confirm'),
    },
    fieldOf: (field) => (field === 'correctionKeyId' ? 'keyId' : field),
    request: (values) => saveRequest(states, values, seen.value ?? {}),
    async send(body, headers) {
      try {
        answer = await saving.sent(review, seen.value, () =>
          call(api.patchStockEntries({ body, headers: { ...headers, ...requestTimeout(SAVE_TIMEOUT_MS) } })));
        return {};
      } catch (error) {
        isLost.value = isAnswerLost(error);
        throw error;
      }
    },
    refused(error) {
      if (error.errorsOf('transferKeyId').length > 0) {
        void transferHead.types.refresh();
      }
      if (isAboutTable(error)) {
        saving.refused(review, error, locale.value);
      }
    },
    refresh: async () => {
      await preview.load();
      return undefined;
    },
    events: { booked: () => saving.booked(review, answer as SavedEntries), changed: stockChanged },
  });
  const { form } = booking;
  /** The save can be repeated as it was sent. */
  const mayRepeat = computed(() => isLost.value || booking.hasUnanswered.value);
  const transferHead = useBookingHead('TRANSFER', (keyId) => booking.propose('transferKeyId', keyId));

  const preview = useBookingPreview<EntriesPreview>({
    subject: () => (mayRepeat.value ? undefined : 'entries'),
    input: () => JSON.stringify([form.values.occurredAt, form.values.useDefaults]),
    async read(signal) {
      const { occurredAt, useDefaults } = form.values;
      const language = locale.value;
      try {
        const { preview: planned } = await call(api.patchStockEntries({ query: { preview: true }, signal, headers: requestTimeout(SAVE_TIMEOUT_MS), body: {
          ...headRequest({ ...EMPTY_HEAD, occurredAt: isLocalDateTime(occurredAt) ? occurredAt : '' }), useDefaults,
          entries: states.map(editOf) } }));
        return planned as EntriesPreview;
      } catch (error) {
        if (isApiError(error) && isAboutTable(error) && !signal.aborted) {
          saving.refused(review, error, language);
        }
        throw error;
      }
    },
  });
  watch(preview.value, (value) => {
    seen.value = value ?? seen.value;
  }, { immediate: true, flush: 'sync' });

  const planned = computed(() => new Map(seen.value?.entries.map((entry) => [entry.stockEntryId, entry])));
  const freezer = useFreezerConfirmations(form, () => states.map(({ row }, index) => ({
    key: row.id, path: `entries[${index}].confirmNotFreezable`, locationId: '', // it stays the same while the view is open
    notFreezable: planned.value.get(row.id)?.notFreezable === true })));
  booking.beforeSending(async () => {
    const wasShown = !preview.pending.value && preview.value.value !== undefined;
    const { state } = await preview.answer();
    return state !== 'answered' ? { reason: 'undetermined', fields: [] } : wasShown ? undefined : { reason: 'shownNow', fields: [] };
  });
  // the entries hold everything that was sent: the message about the lost answer is outdated
  watch(() => saving.arrived.value && form.message.value !== undefined, (isOutdated) => {
    if (isOutdated) {
      form.load(form.values, form.version.value); // the same input, which a repetition needs, without the message
    }
  });

  /** The head without the key of the correction, for a save that corrects nothing. */
  const headWithoutKey: BookingHead = { ...booking.head, hasKeys: computed(() => false) };
  return {
    booking, preview, freezer, transferHead, planned, seen, mayRepeat,
    /** The next press asks what would be booked, and books nothing. */
    isUndetermined: computed(() => !mayRepeat.value && (seen.value === undefined || preview.failed.value)),
    /** What is shown does not answer the present input: that is being asked, or could not be. */
    isOld: computed(() => seen.value !== undefined && !mayRepeat.value && (preview.pending.value || preview.value.value === undefined)),
    shownHead: computed(() => ({ form, head: seen.value?.correction === undefined ? headWithoutKey : booking.head })),
  };
}
