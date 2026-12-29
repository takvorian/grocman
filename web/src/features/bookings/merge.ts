import { computed, watch } from 'vue';
import { api, call, type MergePreviewResponse, type MergeRequest, type StockEntryResponse } from '@/api';
import type { BookingRequest, BookingResult } from '@/shared/booking';
import {
  conflictOfEntries, dateOf, EMPTY_HEAD, fieldOfEntries, FREEZER_RULE, headRequest, idOf, isEmptied, isEntered, leftEmpty, loadLocations, present, seenEntries, useBookingPreview,
  useDueDateChoice, useEntrySelection, useFreezerConfirmations, useProductBooking, useProposals, useRecordField, whileOpen, withdrawInput, type BookingPreview,
  type DueDateChoiceValues, type EntrySelection, type EntrySelectionValues, type ProductBooking, type ProductBookingValues, type Proposals,
} from '@/shared/booking/form';
import { rememberFocus } from '@/shared/composables/focusReturn';
import { isRefusal } from '@/shared/composables/lostAnswer';
import { calendarDate, required } from '@/shared/form';
import { isLocalDateTime } from '@/shared/format';
import { textKey } from '@/shared/i18n';
import { asOutcome } from './outcome';

export interface MergeValues extends ProductBookingValues, EntrySelectionValues, DueDateChoiceValues {
  targetEntryId: string;
  locationId: string;
  chillFrom: string;
  /** An answer of the preview has shown what the day to chill from is, also that there is none (`ProposalOptions.answered`); no input. */
  answered: boolean;
  opened: boolean;
  confirmNotFreezable: boolean;
}

const INITIAL: MergeValues = { ...EMPTY_HEAD, productId: '', entryIds: [], versions: {}, targetEntryId: '', locationId: '', dueDateRule: 'EARLIEST', dueDate: '',
  chillFrom: '', answered: false, opened: false, confirmNotFreezable: false };

/** What the freezer confirmation belongs to: there is one result only. */
export const MIXTURE = 'mixture';
const BAD_REQUEST = 400;

/** The due date shown, else the rule: both together are refused. */
const dueDatePart = ({ dueDate, dueDateRule }: DueDateChoiceValues): Pick<MergeRequest, 'dueDate' | 'dueDateRule'> => {
  const date = dateOf(dueDate);
  return date !== undefined ? { dueDate: date } : dueDateRule === 'OWN' ? {} : { dueDateRule };
};

/** W20.3, FM-BK-14: the form of a merge: entries of one product in one state become one, the target, which takes up the others. */
export function useMerge(start: Pick<BookingRequest<'merge'>, 'entries'>, events: { booked: (result: BookingResult) => void; changed: () => void }) {
  const handedOver = start.entries ?? [];
  const [entry] = handedOver;
  const subject: ProductBooking<MergeValues> = useProductBooking<MergeValues, MergeRequest>({
    kind: 'merge', type: 'MERGE', start: entry === undefined ? {} : { entry }, initial: INITIAL,
    // the rows are what was poured from one entry into another; what the user has made is the mixture, the first of them
    events: { ...events, booked: (result) => events.booked(asOutcome(result, (rows) => rows.slice(0, 1))) },
    begin: (_product, first) => ({ entryIds: first === undefined ? [] : handedOver.map((one) => String(one.entry.id)) }),
    rules: {
      entryIds: [(ids) => selection.check(ids)], targetEntryId: [required()],
      locationId: [required(), (value, context) => (String(target.value?.location.id) === value ? undefined : locations.available(value, context))],
      dueDate: [(value, context) => (form.values.dueDateRule === 'OWN' ? required()(value, context) : undefined), calendarDate()],
      chillFrom: [calendarDate()], confirmNotFreezable: [FREEZER_RULE],
    },
    firstField: (known) => ((known ?? []).length > 0 ? 'entryIds' : undefined),
    labels: {
      entryIds: textKey('web.booking.entries.label'), targetEntryId: textKey('web.bookings.merge.target'), locationId: textKey('web.booking.record.location'),
      dueDate: textKey('web.booking.date.due'), chillFrom: textKey('web.booking.date.chillFrom'), opened: textKey('web.bookings.split.opened'),
      confirmNotFreezable: textKey('web.booking.freezer.confirm'),
    },
    fieldOf: (field) => (field === 'dueDateRule' ? 'dueDate' : fieldOfEntries(field)),
    conflictText: conflictOfEntries,
    refused(error) {
      locations.refused(error);
      selection.refused(error);
    },
    request: (values) => ({ ...headRequest(values), useDefaults: false, ...dueDatePart(values), ...present<MergeRequest>({ entries: seenEntries(values) ?? [],
      targetEntryId: idOf(values.targetEntryId), locationId: idOf(values.locationId), chillFrom: dateOf(values.chillFrom),
      ...leftEmpty(['chillFrom'], () => values.answered && values.chillFrom === ''), opened: values.opened, confirmNotFreezable: values.confirmNotFreezable ? true : undefined }) }),
    send: (body, headers) => call(api.bookMerge({ body, headers })),
  });
  const { booking, entries, product } = subject;
  const { form } = booking;
  /** Until the entries have been read, those the page handed over. */
  const known = computed<readonly StockEntryResponse[] | undefined>(() => entries.value.value
    ?? (entry !== undefined && entry.entry.product.id === product.chosen.value?.id ? handedOver.map((one) => one.entry) : undefined));
  const selection: EntrySelection = useEntrySelection(booking, () => known.value);
  const target = computed(() => selection.chosen.value.find(({ id }) => String(id) === form.values.targetEntryId));

  const neverExpires = whileOpen(booking, () => product.details.value.value?.neverExpires === true);
  /** D35: what never expires has a due date to choose only if one of its entries has one. The entries say so, not the preview, which is unknown after a refusal or a failure. */
  const hasDueDate = whileOpen(booking, () => !neverExpires.value || selection.chosen.value.some(({ dueDate }) => dueDate !== undefined));

  /** FM-BK-14: what an opened entry is poured into is opened; only without one is that for the user to say. */
  const hasOpened = whileOpen(booking, () => selection.chosen.value.some(({ opened }) => opened));
  watch(hasOpened, (has) => {
    booking.propose('opened', has); // at once: the preview may not be there to say it, and the server refuses anything else
  }, { immediate: true }); // entries handed over are chosen from the start
  // what was said of other entries says nothing about these; what the user emptied stays so
  watch(() => form.values.entryIds.join(), () => {
    if (!form.holdsInput('chillFrom')) {
      booking.propose('answered', false);
    }
  });

  /** What the preview is asked: only what the user has entered or emptied; under a rule the date is the server's to say. */
  function asked(): MergeRequest | undefined {
    const { values } = form;
    const seen = selection.check(values.entryIds) === undefined ? seenEntries(values) : undefined;
    const isOwnDate = values.dueDateRule === 'OWN';
    if (seen === undefined || (isOwnDate && dateOf(values.dueDate) === undefined)) {
      return undefined;
    }
    return { ...headRequest({ keyId: '', note: '', occurredAt: isLocalDateTime(values.occurredAt) ? values.occurredAt : '' }),
      ...dueDatePart(isOwnDate ? values : { ...values, dueDate: '' }), ...present<MergeRequest>({ entries: seen,
        targetEntryId: isEntered(form, 'targetEntryId') ? idOf(values.targetEntryId) : undefined,
        locationId: isEntered(form, 'locationId') ? idOf(values.locationId) : undefined,
        chillFrom: isEntered(form, 'chillFrom') ? dateOf(values.chillFrom) : undefined, ...leftEmpty(['chillFrom'], (field) => isEmptied(form, field)),
        opened: form.holdsInput('opened') ? values.opened : undefined }) };
  }

  const effect: BookingPreview<MergePreviewResponse | undefined> = useBookingPreview<MergePreviewResponse | undefined>({
    subject: () => (asked() === undefined ? undefined : form.values.productId),
    input: () => JSON.stringify(asked()),
    async read(signal) {
      const body = asked() as MergeRequest;
      try {
        return (await call(api.bookMerge({ query: { preview: true }, body, signal }))).preview;
      } catch (error) {
        if (isRefusal(error) && error.status !== BAD_REQUEST) { // the entries are not as they are shown: as after a refused booking
          selection.refused(error, body.entries.map(({ stockEntryId }) => String(stockEntryId))); // others may be chosen by now
          void entries.load();
        }
        throw error;
      }
    },
  });
  const isDateProposed = (): boolean => hasDueDate.value && form.values.dueDateRule !== 'OWN';
  const proposals: Proposals = useProposals<MergeValues, MergePreviewResponse | undefined>(booking, effect, {
    proposed: (answer) => (answer === undefined ? [] : [
      { path: 'targetEntryId', value: String(answer.targetEntryId) }, { path: 'locationId', value: String(answer.result.location.id) },
      ...(isDateProposed() ? [{ path: 'dueDate', value: answer.result.dueDate ?? '' }] : []),
      { path: 'chillFrom', value: answer.result.chillFrom ?? '' }, { path: 'opened', value: answer.result.opened },
    ]),
    // the date decides nothing here, for target and location are always unchecked with it; it is named because `fields` are all a proposal can go into
    fields: () => ['targetEntryId', 'locationId', ...(isDateProposed() ? ['dueDate'] : []), 'chillFrom', 'opened'],
    demanded: () => freezer.unconfirmed(),
    // what becomes of the entries is said by the effect alone: the price that is lost (D61 e), opened, store and barcode emptied
    mustBeSeen: (answer) => answer !== undefined,
    answered: (answer) => (answer === undefined ? [] : ['answered']),
  });
  useDueDateChoice(booking);
  // what is not on the page is not sent; the date first, or the values could be those of a request without an answer for a moment
  watch(hasDueDate, (has) => {
    if (!has) {
      const returnFocus = rememberFocus();
      booking.propose('dueDate', '');
      withdrawInput(form, 'dueDate');
      withdrawInput(form, 'dueDateRule');
      void returnFocus();
    }
  });
  // an entry taken out again can no longer be the one that takes up the others
  watch(() => form.values.entryIds.includes(form.values.targetEntryId), (isChosen) => {
    if (!isChosen && isEntered(form, 'targetEntryId')) {
      withdrawInput(form, 'targetEntryId');
    }
  });

  const locations = useRecordField({ load: loadLocations, field: 'locationId', isRepeat: () => booking.isRepeat(),
    named: () => (target.value === undefined ? [] : [target.value.location]), chosen: () => [form.values.locationId] });
  const freezer = useFreezerConfirmations(form, () => {
    const { locationId } = form.values;
    const result = effect.value.value?.result;
    return [{ key: MIXTURE, path: 'confirmNotFreezable', locationId,
      notFreezable: result?.notFreezable === true && String(result.location.id) === locationId }];
  });

  return {
    ...subject, selection, target, neverExpires, hasDueDate, hasOpened, effect, proposals, locations, freezer,
    /** What the preview says, as long as it is about this input. */
    shown: computed(() => (effect.outdated.value ? undefined : effect.value.value)),
  };
}
