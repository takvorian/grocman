import { computed, shallowRef, watch } from 'vue';
import { api, call, type StateChangeLineRequest, type StateChangePreviewLineResponse, type StateChangeRequest } from '@/api';
import type { BookingRequest, BookingResult } from '@/shared/booking';
import {
  AMOUNT_RULES, amountRequest, dateOf, EMPTY_HEAD, FREEZER_RULE, headRequest, idOf, isEmptied, isEntered, leftEmpty, loadLocations, present, useBookingPreview,
  useFreezerConfirmations, useProductBooking, useProposals, useRecordField, useSeenEntry, useUnitsOfEntry, whileOpen,
  withdrawInput, type AmountInput,
  type BookingPreview, type EnterableUnits, type EntryOption,
  type ProductBooking, type ProductBookingValues, type Proposals,
} from '@/shared/booking/form';
import { keepingFocus, rememberFocus } from '@/shared/composables/focusReturn';
import { calendarDate, required } from '@/shared/form';
import { fromApiNumber, isLocalDateTime } from '@/shared/format';
import { textKey } from '@/shared/i18n';
import { asOutcome, changedEntries } from './outcome';
import { useStateActions, type StateAction } from './stateActions';

interface StateChangeLine extends AmountInput {
  stockEntryId: string;
  /** D72: that of the entry as shown; no input. */
  version: string;
  actionId: string;
  resultAmount: AmountInput;
  locationId: string;
  dueDate: string;
  chillFrom: string;
  confirmNotFreezable: boolean;
}

export interface StateChangeValues extends ProductBookingValues {
  lines: StateChangeLine[];
  /** The whole entry: amount and unit are absent in the request, so it is what the entry holds when it is booked. */
  whole: boolean;
}

const NO_AMOUNT: AmountInput = { amount: '', unit: '' };
const NO_LINE: StateChangeLine = { ...NO_AMOUNT, stockEntryId: '', version: '', actionId: '', resultAmount: NO_AMOUNT, locationId: '', dueDate: '', chillFrom: '',
  confirmNotFreezable: false };
const INITIAL: StateChangeValues = { ...EMPTY_HEAD, productId: '', lines: [NO_LINE], whole: true };
const ENTRY = 'lines[0].stockEntryId';
const ACTION = 'lines[0].actionId';
const RESULT = 'lines[0].resultAmount.amount';
const LOCATION = 'lines[0].locationId';
const DUE_DATE = 'lines[0].dueDate';
const CHILL_FROM = 'lines[0].chillFrom';

/** What the freezer confirmation belongs to: there is one result only. */
export const CHANGED_PART = 'changed';

/** W20.4, FM-BK-15, FM-ST-4: the form of a state change: of one entry, whole or a part of it, by an action that is maintained for it. */
export function useStateChange(start: Omit<BookingRequest<'stateChange'>, 'kind'>, events: { booked: (result: BookingResult) => void; changed: () => void }) {
  const subject: ProductBooking<StateChangeValues> = useProductBooking<StateChangeValues, StateChangeRequest>({
    kind: 'stateChange', type: 'STATE_CHANGE', start, initial: INITIAL,
    // the rows say what went in, what was entered or the difference; what the user has made is what came out
    events: { ...events, booked: (result) => events.booked(asOutcome(result, changedEntries)) },
    begin({ stockUnit }, entry) {
      const unit = String(stockUnit.id);
      return { lines: [{ ...NO_LINE, unit, resultAmount: { amount: '', unit }, ...(entry === undefined ? {} : { stockEntryId: String(entry.id),
        actionId: String(start.action?.id ?? '') }) }] };
    },
    rules: {
      'lines[].stockEntryId': [required()], 'lines[].actionId': [required()], 'lines[].amount': AMOUNT_RULES,
        'lines[].unit': [required(), (value, context) => units.available(value, context)],
      'lines[].resultAmount.amount': AMOUNT_RULES,
        'lines[].resultAmount.unit': [required(), (value, context) => units.available(value, context)],
        'lines[].dueDate': [calendarDate()], 'lines[].chillFrom': [calendarDate()],
      'lines[].locationId': [required(), (value, context) => (String(entry.value?.location.id) === value ? undefined : locations.available(value, context))],
      'lines[].confirmNotFreezable': [FREEZER_RULE],
    },
    entryField: 'lines[].stockEntryId',
    firstField: (known) => ((known ?? []).length > 0 ? ENTRY : undefined),
    labels: {
      'lines[].stockEntryId': textKey('web.booking.entry.label'), 'lines[].actionId': textKey('web.bookings.stateChange.action'),
      'lines[].amount': textKey('web.booking.amount.amount'), 'lines[].unit': textKey('web.booking.amount.unit'),
      'lines[].resultAmount.amount': textKey('web.bookings.stateChange.result'), 'lines[].resultAmount.unit': textKey('web.booking.amount.unit'),
      'lines[].locationId': textKey('web.booking.record.location'), 'lines[].dueDate': textKey('web.booking.date.due'),
      'lines[].chillFrom': textKey('web.booking.date.chillFrom'),
      'lines[].confirmNotFreezable': textKey('web.booking.freezer.confirm'),
    },
    fieldOf: (field) => (field.endsWith('.resultAmount') ? `${field}.amount` : field), // amount or price out of range
    refused(error) {
      locations.refused(error);
      units.refused(error);
      if (error.errorsOf(ACTION).length > 0) {
        void keepingFocus(() => actions.list.load()); // the field may go
      }
    },
    request(values) {
      rememberSent();
      const { version, locationId, confirmNotFreezable, dueDate, chillFrom, resultAmount } = lineIn(values);
      return { ...headRequest(values), useDefaults: false, lines: [present<StateChangeLineRequest>({ ...changedPart(values), version: idOf(version), locationId: idOf(locationId),
        dueDate: dateOf(dueDate), chillFrom: dateOf(chillFrom), ...leftEmpty(['chillFrom'], () => proposals.isLeftEmpty(CHILL_FROM)),
        resultAmount: amountRequest(resultAmount), confirmNotFreezable: confirmNotFreezable ? true : undefined })] };
    },
    send: (body, headers) => call(api.bookStateChange({ body, headers })),
  });
  const { booking, entries, known, product } = subject;
  const { form } = booking;
  const line = computed(() => lineIn(form.values));
  const entry = computed(() => known.value?.find(({ id }) => String(id) === line.value.stockEntryId));

  /** What comes out keeps the package of the entry, so the same units count for it. */
  const units: EnterableUnits = useUnitsOfEntry({
    product: () => product.chosen.value, booking,
    fields: () => ['lines[0].unit', 'lines[0].resultAmount.unit'], entry: () => entry.value });

  const actions = useStateActions(() => product.chosen.value?.id, start.entry);
  /**
   * What the form showed of the entries that were sent, by their id: the booking without an answer may have put one into the new state, for which
   * other actions are maintained, or none. While it can be repeated that stays, whatever else is entered, or the input could not be the one that
   * was sent again.
   */
  interface Sent { readonly offered: readonly StateAction[] | undefined; readonly actionId: string; readonly hasDueDate: boolean }
  const sentEntries = shallowRef<ReadonlyMap<string, Sent>>(new Map());
  const sentEntry = (): Sent | undefined => (booking.hasUnanswered.value ? sentEntries.value.get(line.value.stockEntryId) : undefined);
  /** FM-ST-3: those for the chosen entry; `undefined`: none is chosen, or they are not known. */
  const offered = whileOpen(booking, (): readonly StateAction[] | undefined => {
    const before = sentEntry();
    if (before !== undefined) {
      return before.offered;
    }
    return entry.value === undefined ? undefined : actions.of(entry.value);
  });

  /** At the press of a new booking, once nothing objects to it: what is sent first stays. */
  function rememberSent(): void {
    const now: Sent = { offered: offered.value, actionId: line.value.actionId, hasDueDate: hasDueDate.value };
    sentEntries.value = new Map([[line.value.stockEntryId, now], ...(booking.hasUnanswered.value ? sentEntries.value : [])]);
  }

  const isUsable = ({ inactive }: StateAction): boolean => inactive === undefined;

  function lineIn({ lines }: StateChangeValues): StateChangeLine {
    return lines[0] ?? NO_LINE;
  }

  function changedPart(values: StateChangeValues): StateChangeLineRequest {
    const { stockEntryId, actionId, amount, unit } = lineIn(values);
    return { stockEntryId: Number(stockEntryId), actionId: Number(actionId), ...(values.whole ? {} : amountRequest({ amount, unit })) };
  }

  /** What the preview is asked: only what the user entered or emptied. An emptied due date cannot be booked as such: it stays that of the entry (D57). */
  function asked(): StateChangeRequest {
    const { values } = form;
    const { locationId, dueDate, chillFrom, resultAmount } = line.value;
    return { ...headRequest({ keyId: '', note: '', occurredAt: isLocalDateTime(values.occurredAt) ? values.occurredAt : '' }), useDefaults: !isEmptied(form, DUE_DATE),
      lines: [present<StateChangeLineRequest>({ ...changedPart(values), version: entry.value?.version, locationId: isEntered(form, LOCATION) ? idOf(locationId) : undefined,
        dueDate: isEntered(form, DUE_DATE) ? dateOf(dueDate) : undefined, chillFrom: isEntered(form, CHILL_FROM) ? dateOf(chillFrom) : undefined,
        ...leftEmpty(['chillFrom'], () => isEmptied(form, CHILL_FROM)), resultAmount: isEntered(form, RESULT) ? amountRequest(resultAmount) : undefined })] };
  }

  const previewOf = async (body: StateChangeRequest, signal: AbortSignal): Promise<StateChangePreviewLineResponse | undefined> =>
    (await call(api.bookStateChange({ query: { preview: true }, body, signal }))).preview?.lines[0];

  /**
   * Without the proposals of the server an emptied due date is kept, but no location is proposed either: then it is asked for first, for this very
   * entry and action, and the effect is that of what will be booked.
   */
  async function read(signal: AbortSignal): Promise<StateChangePreviewLineResponse | undefined> {
    const question = asked();
    const [of] = question.lines;
    if (question.useDefaults === true || of === undefined || of.locationId !== undefined) {
      return previewOf(question, signal);
    }
    const proposed = await previewOf({ ...question, useDefaults: true }, signal);
    return previewOf({ ...question, lines: [present<StateChangeLineRequest>({ ...of, locationId: proposed?.result.location.id })] }, signal);
  }

  const seenEntry = useSeenEntry(booking, { entry: () => entry.value, entryField: ENTRY, versionField: 'lines[0].version',
    refresh: () => entries.load(), changed: events.changed });

  const effect: BookingPreview<StateChangePreviewLineResponse | undefined> = useBookingPreview<StateChangePreviewLineResponse | undefined>({
    subject: () => (line.value.stockEntryId === '' || line.value.actionId === '' || (!form.values.whole && amountRequest(line.value) === undefined) ? undefined
      : `${line.value.stockEntryId}/${line.value.actionId}`),
    // with the version shown: another state of the entry is another question, and what was said of the one before is outdated
    input: () => JSON.stringify(asked()),
    read: (signal) => seenEntry.watched(() => read(signal)),
  });

  const about = computed(() => `${line.value.stockEntryId}/${line.value.actionId}`);
  /** How the action treats the due date; `undefined`: not known (now). */
  const dueMode = computed(() => effect.value.value?.dueMode ?? offered.value?.find(({ id }) => String(id) === line.value.actionId)?.dueMode);
  /** As known last: an answer goes when the next one is a refusal or fails, and the actions the page has handed over do not say it. */
  const lastDueMode = shallowRef<{ about: string; mode: StateChangePreviewLineResponse['dueMode'] }>();
  watch([about, dueMode], ([of, mode]) => {
    if (mode !== undefined) {
      lastDueMode.value = { about: of, mode };
    }
  }, { immediate: true, flush: 'sync' });
  /** D35, D61 (m): what never expires can still get a date by a state change that has days of its own. */
  const hasDueDate = whileOpen(booking, () => {
    const before = sentEntry();
    if (before?.actionId === line.value.actionId) {
      return before.hasDueDate;
    }
    const mode = lastDueMode.value?.about === about.value ? lastDueMode.value.mode : 'KEEP';
    return product.details.value.value?.neverExpires !== true || mode !== 'KEEP';
  });
  // what is not on the page is not sent; proposed first, or the values could be those of a request without an answer for a moment
  watch(hasDueDate, (has) => {
    if (!has) {
      const returnFocus = rememberFocus();
      booking.propose(DUE_DATE, '');
      withdrawInput(form, DUE_DATE);
      void returnFocus();
    }
  });

  /** The server says what comes out in the stock unit only; in another unit the user has to say it. */
  function resultProposal({ result: { stockAmount: { amount, unit } } }: StateChangePreviewLineResponse): string {
    return String(unit.id) === line.value.resultAmount.unit ? fromApiNumber(amount) : '';
  }
  // D66: what the form kept of an entry that was sent says nothing about its state now ("cooked" may be "thawed"): only the server knows what
  // another input would do, so without its answer on the page nothing is booked, however often the button is pressed. Not asked for a repetition
  booking.beforeSending(async () => {
    if (sentEntry() === undefined || (!effect.pending.value && effect.value.value !== undefined)) {
      return undefined;
    }
    const { state } = await effect.answer();
    return { reason: state === 'answered' ? 'shownNow' : 'undetermined', fields: [] };
  });
  // no `mustBeSeen`, as for a transfer and a split: amount, location and due date of the result are fields with proposals, which are checked at the press
  const proposals: Proposals = useProposals<StateChangeValues, StateChangePreviewLineResponse | undefined>(booking, effect, {
    proposed: (answer) => (answer === undefined ? [] : [{ path: RESULT, value: resultProposal(answer) },
      { path: LOCATION, value: String(answer.result.location.id) }, ...(hasDueDate.value ? [{ path: DUE_DATE, value: answer.result.dueDate ?? '' }] : []),
      { path: CHILL_FROM, value: answer.result.chillFrom ?? '' }]),
    fields: () => [RESULT, LOCATION, ...(hasDueDate.value ? [DUE_DATE] : []), CHILL_FROM],
    demanded: () => freezer.unconfirmed(),
  });

  const locations = useRecordField({ load: loadLocations, field: 'locationId', isRepeat: () => booking.isRepeat(),
    named: () => (entry.value === undefined ? [] : [entry.value.location]), chosen: () => [line.value.locationId] });
  const freezer = useFreezerConfirmations(form, () => {
    const { locationId } = line.value;
    const result = effect.value.value?.result;
    return [{ key: CHANGED_PART, path: 'lines[0].confirmNotFreezable', locationId,
      notFreezable: result?.notFreezable === true && String(result.location.id) === locationId }];
  });

  // a product with one entry leaves nothing to choose
  watch(entries.value, (read) => {
    const [only] = read ?? [];
    if (read?.length === 1 && only !== undefined && line.value.stockEntryId === '') {
      booking.propose(ENTRY, String(only.id));
    }
  });
  // nor does an entry with one action; an action that is none for the entry (any more) is not kept
  watch(offered, (offer) => {
    const now = offer?.filter(isUsable);
    const [only] = now ?? [];
    if (now !== undefined && !now.some(({ id }) => String(id) === line.value.actionId)) {
      withdrawInput(form, ACTION);
      booking.propose(ACTION, now.length === 1 ? String(only?.id) : '');
    }
  }, { immediate: true });

  const options = computed<readonly EntryOption[]>(() => (known.value ?? []).map((one) => ({ entry: one })));

  return {
    ...subject, hasMoved: seenEntry.hasMoved, units, entry, actions, offered, effect, proposals, options, locations, freezer, line, hasDueDate,
    /** There is an action that can be booked, or one was chosen that a repetition is about: else nothing can be booked. */
    isComplete: computed(() => (offered.value ?? []).some(isUsable) || line.value.actionId !== ''),
    /** What the preview says, as long as it is about this input. */
    shown: computed(() => (effect.outdated.value ? undefined : effect.value.value)),
  };
}
