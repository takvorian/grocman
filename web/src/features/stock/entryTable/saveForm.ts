import { computed, shallowRef, watch } from 'vue';
import { api, call, isApiError, requestTimeout, type StockEntriesPatchRequest } from '@/api';
import { stockChanged } from '@/shared/booking';
import {
  EMPTY_HEAD, FREEZER_RULE, headRequest, useBookingForm, useBookingHead, useBookingPreview, useFreezerConfirmations, useProposals,
  type BookingHead,
} from '@/shared/booking/form';
import { isLocalDateTime } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { SAVE_TIMEOUT_MS, type EntriesPreview, type SavedEntries } from './entryApi';
import { isAboutTable, saveRequest, type SaveValues } from './entryRequest';
import type { EntryReview, EntrySave } from './entrySave';

/**
 * W06.6, FM-BK-6: the booking of a save, in the view that shows what it will do. What stands in the table was fixed when the view opened;
 * the view asks for the rest: keys, note, time, whether the freezer sets due dates, and the confirmations for what is not freezable.
 */
export function useSaveForm(saving: EntrySave, review: EntryReview) {
  const { locale } = useText();
  const { states } = review;
  /** The latest answer; it stays while a save without an answer can be repeated, and with it the fields it asks for. */
  const seen = shallowRef<EntriesPreview>();
  /** What a save answered, until the form has gone through with it. */
  let answer: SavedEntries | undefined;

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
    request: (values) => saveRequest(states, values),
    async send(body, headers) {
      const saved = await saving.sent(review, seen.value, () =>
        call(api.patchStockEntries({ body, headers: { ...headers, ...requestTimeout(SAVE_TIMEOUT_MS) } })));
      answer = saved;
      return {};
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
  const transferHead = useBookingHead('TRANSFER', (keyId) => booking.propose('transferKeyId', keyId));

  const preview = useBookingPreview<EntriesPreview>({
    // what would be repeated is shown as it was sent: by now the entries may be as that save has left them
    subject: () => (booking.hasUnanswered.value && booking.isRepeat() ? undefined : 'entries'),
    input: () => JSON.stringify([form.values.occurredAt, form.values.useDefaults]),
    async read(signal) {
      const { occurredAt, useDefaults } = form.values;
      const language = locale.value;
      try {
        const { preview: planned } = await call(api.patchStockEntries({ query: { preview: true }, signal, headers: requestTimeout(SAVE_TIMEOUT_MS), body: {
          ...headRequest({ ...EMPTY_HEAD, occurredAt: isLocalDateTime(occurredAt) ? occurredAt : '' }), useDefaults,
          entries: saveRequest(states, { ...form.values, entries: [] }).entries } }));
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
  // every save is shown before it is booked, also one that does nothing beyond the cells
  useProposals<SaveValues, EntriesPreview>(booking, preview, {
    proposed: () => [], fields: () => [], demanded: () => freezer.unconfirmed(), mustBeSeen: () => true });

  /** The head without the key of the correction, for a save that corrects nothing. */
  const headWithoutKey: BookingHead = { ...booking.head, hasKeys: computed(() => false) };
  return {
    booking, preview, freezer, transferHead, planned,
    seen,
    /** What is shown does not answer the present input: that is being asked, or could not be. */
    isOld: computed(() => seen.value !== undefined && !(booking.hasUnanswered.value && booking.isRepeat())
      && (preview.pending.value || preview.value.value === undefined)),
    shownHead: computed(() => ({ form, head: seen.value?.correction === undefined ? headWithoutKey : booking.head })),
  };
}
