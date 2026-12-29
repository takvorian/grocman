import { computed } from 'vue';
import { api, call, type CorrectionLineRequest, type CorrectionPreviewLineResponse, type CorrectionRequest, type StockEntryResponse } from '@/api';
import type { BookedEntry, BookingResult } from '@/shared/booking';
import {
  AMOUNT, dateOf, EMPTY_HEAD, headRequest, numberOf, present, requestedProduct, useBookedProduct, useBookingPreview, useEntryBooking, useProposals,
  useUnitsOfEntry, type AmountInput, type BookingHeadValues, type BookingPreview, type EnterableUnits,
  type EntryBooking,
} from '@/shared/booking/form';
import { isRefusal } from '@/shared/composables/lostAnswer';
import { calendarDate, decimal, required, type FormRules } from '@/shared/form';
import { isLocalDateTime } from '@/shared/format';
import { textKey } from '@/shared/i18n';

/** W03.7: what one of these dialogs sets right about an entry; nothing else goes into the request. */
export type CorrectedField = 'amount' | 'dueDate' | 'chillFrom';

interface CorrectionLine extends AmountInput {
  stockEntryId: string;
  /** The version of the entry the user has seen (D59). */
  version: string;
  dueDate: string;
  chillFrom: string;
}

export interface CorrectionValues extends BookingHeadValues {
  lines: CorrectionLine[];
}

const NO_LINE: CorrectionLine = { stockEntryId: '', version: '', amount: '', unit: '', dueDate: '', chillFrom: '' };
const INITIAL: CorrectionValues = { ...EMPTY_HEAD, lines: [NO_LINE] };

const BAD_REQUEST = 400;

/** What was counted may be nothing, unlike the amount of any other booking. */
const COUNTED = { ...AMOUNT, min: 0 };

const RULES: Readonly<Record<CorrectedField, FormRules>> = {
  amount: { 'lines[].amount': [required(), decimal(COUNTED)] },
  dueDate: { 'lines[].dueDate': [calendarDate()] },
  chillFrom: { 'lines[].chillFrom': [calendarDate()] },
};

/** W03.7, FM-BK-16, D59: the form of a correction of one entry: its amount as counted, its due date or its day to chill from. */
export function useCorrection(field: CorrectedField, handedOver: BookedEntry, events: { booked: (result: BookingResult) => void; changed: () => void }) {
  const product = useBookedProduct(requestedProduct({ entry: handedOver }));
  /** D35: the product has no due date and neither has the entry: there is nothing to change. */
  const hasNoDueDate = ({ dueDate }: StockEntryResponse): boolean => field === 'dueDate' && dueDate === undefined
    && product.details.value.value?.neverExpires === true;
  const subject: EntryBooking<CorrectionValues> = useEntryBooking<CorrectionValues, CorrectionRequest>({
    kind: field, type: 'INVENTORY', initial: INITIAL, events, entry: handedOver.entry, firstField: `lines[0].${field}`,
    isApplicable: (entry) => !hasNoDueDate(entry),
    taken: ({ id, version, stockAmount: { unit }, dueDate = '', chillFrom = '' }) => [
      { path: 'lines[0].stockEntryId', value: String(id) }, { path: 'lines[0].version', value: String(version) },
      // only what is corrected: a date that a booking without answer has changed along would make its repetition another input
      ...{ amount: [{ path: 'lines[0].unit', value: String(unit.id) }], dueDate: [{ path: 'lines[0].dueDate', value: dueDate }],
        chillFrom: [{ path: 'lines[0].chillFrom', value: chillFrom }] }[field],
    ],
    rules: { ...RULES[field],
      ...(field === 'amount' ? { 'lines[].unit': [required(), (value, context) => units.available(value, context)] }
      : {}) },
    labels: {
      'lines[].stockEntryId': textKey('web.booking.entry.label'), 'lines[].amount': textKey('web.booking.amount.amount'),
      'lines[].unit': textKey('web.booking.amount.unit'), 'lines[].dueDate': textKey('web.booking.date.due'),
      'lines[].chillFrom': textKey('web.booking.date.chillFrom'),
    },
    request: (values) => ({ ...headRequest(values), lines: [lineRequest(values)] }),
    refused: (error) => units.refused(error),
    send: (body, headers) => call(api.bookCorrection({ body, headers })),
  });
  const { booking } = subject;
  const { form } = booking;
  const line = computed(() => form.values.lines[0] ?? NO_LINE);

  const units: EnterableUnits = useUnitsOfEntry({
    product: () => product.chosen.value, booking,
    fields: () => (field === 'amount' ? ['lines[0].unit'] : []), entry: () => subject.entry.current.value });

  /** An empty date is "none", which only `clear…` says; an absent one would leave it as it is. */
  function corrected({ amount, unit, dueDate, chillFrom }: CorrectionLine): CorrectionLineRequest {
    switch (field) {
      case 'amount': return present<CorrectionLineRequest>({ amount: numberOf(amount, COUNTED), unit });
      case 'dueDate': return dueDate === '' ? { clearDueDate: true } : present<CorrectionLineRequest>({ dueDate: dateOf(dueDate) });
      case 'chillFrom': return chillFrom === '' ? { clearChillFrom: true } : present<CorrectionLineRequest>({ chillFrom: dateOf(chillFrom) });
    }
  }
  const lineRequest = ({ lines: [entered = NO_LINE] }: CorrectionValues): CorrectionLineRequest =>
    ({ stockEntryId: Number(entered.stockEntryId), version: Number(entered.version), ...corrected(entered) });

  const effect: BookingPreview<CorrectionPreviewLineResponse | undefined> = useBookingPreview<CorrectionPreviewLineResponse | undefined>({
    // nothing is asked while nothing is corrected yet
    subject: () => (form.holdsInput(`lines[0].${field}`) && (field !== 'amount' || numberOf(line.value.amount, COUNTED) !== undefined)
      ? line.value.stockEntryId : undefined),
    input: () => JSON.stringify([lineRequest(form.values), form.values.occurredAt]),
    async read(signal) {
      try {
        return (await call(api.bookCorrection({ query: { preview: true }, signal, body: {
          ...headRequest({ ...EMPTY_HEAD, occurredAt: isLocalDateTime(form.values.occurredAt) ? form.values.occurredAt : '' }),
          lines: [lineRequest(form.values)] } }))).preview?.lines[0];
      } catch (error) {
        if (isRefusal(error) && error.status !== BAD_REQUEST) {
          void subject.entry.reading.load(); // it is not as it was: used up, or changed by someone else
        }
        throw error;
      }
    },
  });

  useProposals<CorrectionValues, CorrectionPreviewLineResponse | undefined>(booking, effect, {
    proposed: () => [], fields: () => [],
    // the amount or the date itself is what the user entered
    mustBeSeen: (answer) => answer !== undefined && (answer.warnings.length > 0
      || (field !== 'chillFrom' && answer.before?.chillFrom !== answer.after.chillFrom)),
  });

  return {
    ...subject, product, units, effect, line,
    /** Nothing is corrected (any more), so there is nothing to ask. */
    isUntouched: computed(() => !form.holdsInput(`lines[0].${field}`)),
    /** What the preview says, as long as it is about this input and the entry as it is now. */
    shown: computed(() => (effect.outdated.value || line.value.version !== String(subject.entry.current.value.version) ? undefined : effect.value.value)),
    hasNoDueDate: computed(() => hasNoDueDate(subject.entry.current.value)),
  };
}
