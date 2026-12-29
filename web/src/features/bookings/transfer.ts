import { computed, watch } from 'vue';
import { api, call, type DivisionPreviewLineResponse, type TransferLineRequest, type TransferRequest } from '@/api';
import type { BookingResult, BookingStart } from '@/shared/booking';
import {
  AMOUNT_RULES, amountRequest, dateOf, EMPTY_HEAD, FREEZER_RULE, headRequest, idOf, isEmptied, isEntered, loadLocations, present, useBookingPreview,
  useFreezerConfirmations, useProductBooking, useProposals, useRecordField, useSeenEntry, useUnitsOfEntry,
  type AmountInput, type BookingPreview,
  type EnterableUnits, type EntryOption,
  type ProductBooking, type ProductBookingValues, type Proposals,
} from '@/shared/booking/form';
import { calendarDate, required } from '@/shared/form';
import { isLocalDateTime } from '@/shared/format';
import { textKey } from '@/shared/i18n';

interface TransferLine extends AmountInput {
  stockEntryId: string;
  /** D72: that of the entry as shown; no input. */
  version: string;
  locationId: string;
  dueDate: string;
  confirmNotFreezable: boolean;
}

export interface TransferValues extends ProductBookingValues {
  lines: TransferLine[];
  /** The whole entry: amount and unit are absent in the request, so it is what the entry holds when it is booked. */
  whole: boolean;
}

const NO_LINE: TransferLine = { stockEntryId: '', version: '', amount: '', unit: '', locationId: '', dueDate: '', confirmNotFreezable: false };
const INITIAL: TransferValues = { ...EMPTY_HEAD, productId: '', lines: [NO_LINE], whole: true };
const DUE_DATE = 'lines[0].dueDate';

/** What the freezer confirmation belongs to: there is one target only. */
export const MOVED_PART = 'moved';

/** W20.1, FM-BK-11, FM-BK-12: the form of a transfer: of one entry, whole or a part of it, to another location. */
export function useTransfer(start: BookingStart, events: { booked: (result: BookingResult) => void; changed: () => void }) {
  const subject: ProductBooking<TransferValues> = useProductBooking<TransferValues, TransferRequest>({
    kind: 'transfer', type: 'TRANSFER', start, initial: INITIAL, events,
    begin: ({ stockUnit }, entry) => ({
      lines: [{ ...NO_LINE, unit: String(stockUnit.id), stockEntryId: entry === undefined ? '' : String(entry.id) }],
    }),
    rules: {
      'lines[].stockEntryId': [required()], 'lines[].amount': AMOUNT_RULES,
        'lines[].unit': [required(), (value, context) => units.available(value, context)],
        'lines[].dueDate': [calendarDate()],
      'lines[].locationId': [required(), (value, context) => locations.available(value, context)],
      'lines[].confirmNotFreezable': [FREEZER_RULE],
    },
    entryField: 'lines[].stockEntryId',
    firstField: (known) => ((known ?? []).length > 0 ? 'lines[0].stockEntryId' : undefined),
    labels: {
      'lines[].stockEntryId': textKey('web.booking.entry.label'), 'lines[].amount': textKey('web.booking.amount.amount'),
      'lines[].unit': textKey('web.booking.amount.unit'), 'lines[].dueDate': textKey('web.booking.date.due'),
      'lines[].locationId': textKey('web.bookings.transfer.target'), 'lines[].confirmNotFreezable': textKey('web.booking.freezer.confirm'),
    },
    refused: (error) => [locations, units].forEach((field) => field.refused(error)),
    request: (values) => {
      const { version, dueDate, confirmNotFreezable } = lineIn(values);
      return { ...headRequest(values), useDefaults: false, lines: [present<TransferLineRequest>({ ...movedPart(values), version: idOf(version), dueDate: dateOf(dueDate),
        confirmNotFreezable: confirmNotFreezable ? true : undefined })] };
    },
    send: (body, headers) => call(api.bookTransfer({ body, headers })),
  });
  const { booking, entries, known, product } = subject;
  const { form } = booking;
  const line = computed(() => lineIn(form.values));
  const entry = computed(() => known.value?.find(({ id }) => String(id) === line.value.stockEntryId));

  const units: EnterableUnits = useUnitsOfEntry({
    product: () => product.chosen.value, booking,
    fields: () => (form.values.whole ? [] : ['lines[0].unit']), entry: () => entry.value });

  function lineIn({ lines }: TransferValues): TransferLine {
    return lines[0] ?? NO_LINE;
  }

  function movedPart(values: TransferValues): TransferLineRequest {
    const { stockEntryId, locationId, ...entered } = lineIn(values);
    return { stockEntryId: Number(stockEntryId), locationId: Number(locationId), ...(values.whole ? {} : amountRequest(entered)) };
  }

  /** What the preview is asked: a due date only if the user entered one. An emptied one stays that of the entry (D57). */
  function asked(): TransferRequest {
    const { values } = form;
    return { ...headRequest({ keyId: '', note: '', occurredAt: isLocalDateTime(values.occurredAt) ? values.occurredAt : '' }),
      useDefaults: !isEmptied(form, DUE_DATE),
      lines: [present<TransferLineRequest>({ ...movedPart(values), version: entry.value?.version,
        dueDate: isEntered(form, DUE_DATE) ? dateOf(line.value.dueDate) : undefined })] };
  }

  const seenEntry = useSeenEntry(booking, { entry: () => entry.value, entryField: 'lines[0].stockEntryId', versionField: 'lines[0].version',
    refresh: () => entries.load(), changed: events.changed });

  const effect: BookingPreview<DivisionPreviewLineResponse | undefined> = useBookingPreview<DivisionPreviewLineResponse | undefined>({
    subject: () => (line.value.stockEntryId === '' || line.value.locationId === ''
      || (!form.values.whole && amountRequest(line.value) === undefined) ? undefined : line.value.stockEntryId),
    // with the version shown: another state of the entry is another question, and what was said of the one before is outdated
    input: () => JSON.stringify(asked()),
    read: (signal) => seenEntry.watched(async () => (await call(api.bookTransfer({ query: { preview: true }, body: asked(), signal }))).preview?.lines[0]),
  });
  const proposals: Proposals = useProposals<TransferValues, DivisionPreviewLineResponse | undefined>(booking, effect, {
    proposed: (answer) => (answer?.parts ?? []).slice(0, 1).map((part) => ({ path: DUE_DATE, value: part.dueDate ?? '' })),
    fields: () => [DUE_DATE],
    demanded: () => freezer.unconfirmed(),
  });

  const locations = useRecordField({ load: loadLocations, field: 'locationId', isRepeat: () => booking.isRepeat(),
    chosen: () => [line.value.locationId] });

  const freezer = useFreezerConfirmations(form, () => {
    const { locationId } = line.value;
    const [part] = effect.value.value?.parts ?? [];
    return [{ key: MOVED_PART, path: 'lines[0].confirmNotFreezable', locationId,
      notFreezable: part?.notFreezable === true && String(part.location.id) === locationId }];
  });

  // a product with one entry leaves nothing to choose
  watch(entries.value, (read) => {
    const [only] = read ?? [];
    if (read?.length === 1 && only !== undefined && line.value.stockEntryId === '') {
      booking.propose('lines[0].stockEntryId', String(only.id));
    }
  });

  const options = computed<readonly EntryOption[]>(() => (known.value ?? []).map((entry) => ({ entry })));

  return {
    ...subject, hasMoved: seenEntry.hasMoved, units, effect, proposals, options, locations, freezer, line,
    /** There is an entry to choose, or one was chosen that a repetition is about: else nothing can be booked. */
    isComplete: computed(() => options.value.length > 0 || line.value.stockEntryId !== ''),
    /** What the preview says, as long as it is about this input. */
    shown: computed(() => (effect.outdated.value ? undefined : effect.value.value)),
  };
}
