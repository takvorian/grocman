import { computed, watch } from 'vue';
import { api, call, type DivisionPreviewLineResponse, type DivisionPreviewPartResponse, type OpeningRequest } from '@/api';
import type { BookingResult, BookingStart } from '@/shared/booking';
import {
  AMOUNT_RULES, amountRequest, dateOf, EMPTY_HEAD, FREEZER_RULE, headRequest, idOf, isEmptied, isEntered, loadLocations, present, useBookingPreview,
  useFreezerConfirmations, useProductBooking, useProposals, useRecordField, useUnitsOfEntry, type AmountInput,
  type BookingPreview, type EnterableUnits, type EntryOption,
  type ProductBooking, type ProductBookingValues, type Proposals, type UsableEntries,
} from '@/shared/booking/form';
import { calendarDate, required, type Validator } from '@/shared/form';
import { valueAt } from '@/shared/form/paths';
import { isLocalDateTime } from '@/shared/format';
import { textKey } from '@/shared/i18n';

export interface OpeningValues extends ProductBookingValues, AmountInput {
  stockEntryId: string;
  /** The whole entry: amount and unit are absent in the request, so it is what the entry holds when it is booked. */
  whole: boolean;
  dueDate: string;
  /** What is opened goes to another location, by default the place of consumption of the product. */
  move: boolean;
  locationId: string;
  confirmNotFreezable: boolean;
}

const INITIAL: OpeningValues = { ...EMPTY_HEAD, productId: '', stockEntryId: '', whole: true, amount: '', unit: '', dueDate: '', move: false,
  locationId: '', confirmNotFreezable: false };

/** What the freezer confirmation belongs to: there is one part only. */
export const OPENED_PART = 'opened';

const isMoved = ({ location, locationFrom }: DivisionPreviewPartResponse): boolean => location.id !== locationFrom.id;

const UNOPENED: UsableEntries = { is: ({ opened }) => !opened, otherwise: textKey('web.bookings.opening.alreadyOpened') };

/** W19.4, FM-BK-10: the form of an opening: of one unopened entry, whole or a part of it, which may be moved by the same booking. */
export function useOpening(start: BookingStart, events: { booked: (result: BookingResult) => void; changed: () => void }) {
  /** A field that waits for its proposal is not empty yet. What the server refuses, it says itself when the button is pressed. */
  const isKnown = (): boolean => !effect.pending.value && effect.refusal.value.length === 0;
  const locationChosen: Validator = (value, context) => (isKnown() ? required()(value, context) : undefined);

  const subject: ProductBooking<OpeningValues> = useProductBooking<OpeningValues, OpeningRequest>({
    kind: 'opening', type: 'OPEN', start, initial: INITIAL, events,
    begin: ({ stockUnit }, entry) => ({
      unit: String(stockUnit.id), stockEntryId: entry === undefined || !UNOPENED.is(entry) ? '' : String(entry.id),
    }),
    rules: {
      stockEntryId: [required()], amount: AMOUNT_RULES,
        unit: [required(), (value, context) => units.available(value, context)], dueDate: [calendarDate()],
      locationId: [locationChosen, (value, context) => locations.available(value, context)],
      confirmNotFreezable: [FREEZER_RULE],
    },
    entryField: 'stockEntryId', usable: UNOPENED,
    firstField: (known) => ((known ?? []).length > 0 ? 'stockEntryId' : undefined),
    labels: {
      stockEntryId: textKey('web.booking.entry.label'), amount: textKey('web.booking.amount.amount'), unit: textKey('web.booking.amount.unit'),
      dueDate: textKey('web.booking.date.due'), locationId: textKey('web.booking.record.location'),
      move: textKey('web.bookings.opening.move'), confirmNotFreezable: textKey('web.booking.freezer.confirm'),
    },
    refused: (error) => [locations, units].forEach((field) => field.refused(error)),
    request: (values) => present<OpeningRequest>({ ...headRequest(values), ...openedPart(values), useDefaults: false, dueDate: dateOf(values.dueDate),
      ...targetOf(values.move, values.locationId), confirmNotFreezable: values.confirmNotFreezable ? true : undefined }),
    send: (body, headers) => call(api.bookOpening({ body, headers })),
  });
  const { booking, product, entries, known } = subject;
  const { form } = booking;

  const units: EnterableUnits = useUnitsOfEntry({
    product: () => product.chosen.value, booking, fields: () => (form.values.whole ? [] : ['unit']),
    entry: () => known.value?.find(({ id }) => String(id) === form.values.stockEntryId),
  });

  const openedPart = (values: OpeningValues): Pick<OpeningRequest, 'stockEntryId' | 'amount' | 'unit'> =>
    ({ stockEntryId: Number(values.stockEntryId), ...(values.whole ? {} : amountRequest(values)) });

  /** Where it goes, said so that nothing is left to the defaults of the product. */
  function targetOf(move: boolean, locationId: string): Pick<OpeningRequest, 'move' | 'locationId'> {
    const id = idOf(locationId);
    return !move ? { move: false } : id === undefined ? { move: true } : { locationId: id };
  }

  /** Whether the server knows where to move it when no location is named. */
  const hasConsumeLocation = (): boolean => {
    const id = product.details.value.value?.consumeLocation?.id;
    return id !== undefined && locations.list.records.value?.find((location) => location.id === id)?.active !== false;
  };

  /** The user has emptied the due date: the entry keeps its own, which only `useDefaults: false` says (D57). */
  const isDueKept = (): boolean => isEmptied(form, 'dueDate');

  /** What the preview is asked: only what the user entered, so that due date and target are proposed. */
  function asked(): OpeningRequest {
    const { values } = form;
    const { move, locationId } = values;
    const chosen = isEntered(form, 'locationId') ? locationId : '';
    const isTold = move ? chosen !== '' || (isEntered(form, 'move') && hasConsumeLocation()) : isEntered(form, 'move');
    return present<OpeningRequest>({
      ...headRequest({ keyId: '', note: '', occurredAt: isLocalDateTime(values.occurredAt) ? values.occurredAt : '' }), ...openedPart(values),
      dueDate: isEntered(form, 'dueDate') ? dateOf(values.dueDate) : undefined, ...(isTold ? targetOf(move, chosen) : {}),
    });
  }

  const askFor = async (body: OpeningRequest, signal: AbortSignal): Promise<DivisionPreviewLineResponse | undefined> =>
    (await call(api.bookOpening({ query: { preview: true }, body, signal }))).preview?.lines[0];

  /**
   * The effect of the decisions that will be booked. With a due date that is kept nothing may be left to the defaults of the product, or the
   * effect would name a date that is not booked; where the entry goes then is asked for first, unless the user has said it.
   */
  async function readEffect(signal: AbortSignal): Promise<DivisionPreviewLineResponse | undefined> {
    const body = asked();
    if (!isDueKept()) {
      return askFor(body, signal);
    }
    const isTold = body.move !== undefined || body.locationId !== undefined;
    const [part] = isTold ? [] : (await askFor(body, signal))?.parts ?? [];
    return askFor({ ...body, ...(part === undefined ? {} : targetOf(isMoved(part), String(part.location.id))), useDefaults: false }, signal);
  }

  const effect: BookingPreview<DivisionPreviewLineResponse | undefined> = useBookingPreview<DivisionPreviewLineResponse | undefined>({
    subject: () => (form.values.stockEntryId === '' || (!form.values.whole && amountRequest(form.values) === undefined)
      ? undefined : form.values.stockEntryId),
    input: () => JSON.stringify([asked(), isDueKept()]),
    read: readEffect,
  });
  const proposals: Proposals = useProposals<OpeningValues, DivisionPreviewLineResponse | undefined>(booking, effect, {
    proposed(answer) {
      const [part] = answer?.parts ?? [];
      return part === undefined ? [] : [{ path: 'dueDate', value: part.dueDate ?? '' }, { path: 'move', value: isMoved(part) },
        { path: 'locationId', value: isMoved(part) ? String(part.location.id) : '' }];
    },
    fields: () => ['dueDate', 'move', ...(form.values.move ? ['locationId'] : [])],
    demanded: () => freezer.unconfirmed(),
  });

  const locations = useRecordField({
    load: loadLocations, field: 'locationId', isRepeat: () => booking.isRepeat(),
    named: () => (effect.value.value?.parts ?? []).map(({ location }) => location), chosen: () => [form.values.locationId],
  });

  const freezer = useFreezerConfirmations(form, () => {
    const locationId = form.values.move ? form.values.locationId : '';
    const [part] = effect.value.value?.parts ?? [];
    return [{ key: OPENED_PART, path: 'confirmNotFreezable', locationId,
      notFreezable: part?.notFreezable === true && String(part.location.id) === locationId }];
  });

  // a product with one unopened entry leaves nothing to choose
  watch(() => (entries.value.value === undefined ? [] : known.value ?? []), (unopened) => {
    const [only] = unopened;
    if (unopened.length === 1 && only !== undefined && valueAt(form.values, 'stockEntryId') === '') {
      booking.propose('stockEntryId', String(only.id));
    }
  });

  const options = computed<readonly EntryOption[]>(() => (known.value ?? []).map((entry) => ({ entry })));

  return {
    ...subject, units, effect, proposals, options, locations, freezer,
    /** There is an entry to choose, or one was chosen that a repetition is about: else nothing can be booked. */
    isComplete: computed(() => options.value.length > 0 || form.values.stockEntryId !== ''),
    /** What the preview says, as long as it is about this input. */
    shown: computed(() => (effect.outdated.value ? undefined : effect.value.value)),
  };
}
