import { computed, watch } from 'vue';
import { api, call, type SpoilageLineRequest, type SpoilageRequest } from '@/api';
import type { BookingResult, BookingStart } from '@/shared/booking';
import {
  AMOUNT_RULES, amountRequest, EMPTY_HEAD, headRequest, useBookingPreview, useProductBooking, useUnitsOfEntry,
  type AmountInput, type EnterableUnits, type EntryOption, type ProductBooking, type ProductBookingValues,
} from '@/shared/booking/form';
import { required } from '@/shared/form';
import { textKey } from '@/shared/i18n';
import { previewLines, takenByEntry, withTaken } from './withdrawalPreview';

interface SpoilageLine extends AmountInput {
  stockEntryId: string;
}

export interface SpoilageValues extends ProductBookingValues {
  lines: SpoilageLine[];
  /** The whole entry: amount and unit are absent in the request, so it is what the entry holds when it is booked. */
  whole: boolean;
}

const NO_LINE: SpoilageLine = { amount: '', unit: '', stockEntryId: '' };
const INITIAL: SpoilageValues = { ...EMPTY_HEAD, productId: '', lines: [NO_LINE], whole: true };

/** W19.3, FM-BK-9, D50: the form of a spoilage: always of one entry; what it is worth is what the server's preview says. */
export function useSpoilage(start: BookingStart, events: { booked: (result: BookingResult) => void; changed: () => void }) {
  const subject: ProductBooking<SpoilageValues> = useProductBooking<SpoilageValues, SpoilageRequest>({
    kind: 'spoilage', type: 'SPOIL', start, initial: INITIAL, events,
    begin: ({ stockUnit }, entry) => ({
      lines: [{ amount: '', unit: String(stockUnit.id), stockEntryId: entry === undefined ? '' : String(entry.id) }],
    }),
    rules: {
      'lines[].amount': AMOUNT_RULES,
      'lines[].unit': [required(), (value, context) => units.available(value, context)],
      'lines[].stockEntryId': [required()],
    },
    entryField: 'lines[].stockEntryId',
    firstField: (known) => ((known ?? []).length > 0 ? 'lines[0].stockEntryId' : undefined),
    labels: {
      'lines[].amount': textKey('web.booking.amount.amount'), 'lines[].unit': textKey('web.booking.amount.unit'),
      'lines[].stockEntryId': textKey('web.booking.entry.label'),
    },
    request: (values) => ({ ...headRequest(values), lines: [lineOf(values)] }),
    refused: (error) => units.refused(error),
    send: (body, headers) => call(api.bookSpoilage({ body, headers })),
  });
  const { booking, entries, known, product } = subject;
  const form = booking.form;
  const line = computed(() => form.values.lines[0] ?? NO_LINE);

  const units: EnterableUnits = useUnitsOfEntry({
    product: () => product.chosen.value, booking,
    fields: () => (form.values.whole ? [] : ['lines[0].unit']),
    entry: () => known.value?.find(({ id }) => String(id) === line.value.stockEntryId),
  });

  function lineOf({ lines, whole }: SpoilageValues): SpoilageLineRequest {
    const { stockEntryId, ...entered } = lines[0] ?? NO_LINE;
    return { stockEntryId: Number(stockEntryId), ...(whole ? {} : amountRequest(entered)) };
  }

  const effect = useBookingPreview({
    subject: () => (line.value.stockEntryId === '' || (!form.values.whole && amountRequest(line.value) === undefined)
      ? undefined : line.value.stockEntryId),
    input: () => JSON.stringify([line.value, form.values.whole]),
    read: async (signal) => previewLines(await call(api.bookSpoilage({ query: { preview: true },
      body: { lines: [lineOf(form.values)] }, signal }))),
  });

  // a product with one entry leaves nothing to choose
  watch(entries.value, (read) => {
    const [only] = read ?? [];
    if (read?.length === 1 && only !== undefined && line.value.stockEntryId === '') {
      booking.propose('lines[0].stockEntryId', String(only.id));
    }
  });

  const options = computed<readonly EntryOption[]>(() => withTaken(
    (known.value ?? []).map((entry) => ({ entry })), takenByEntry(effect.value.value)));

  return {
    ...subject, units, effect, options,
    /** There is an entry to choose, or one was chosen that a repetition is about: else nothing can be booked. */
    isComplete: computed(() => options.value.length > 0 || line.value.stockEntryId !== ''),
    /** What the preview says about the entry chosen, as long as it is about this input. */
    shown: computed(() => (effect.outdated.value ? undefined : effect.value.value?.[0])),
  };
}
