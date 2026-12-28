import { computed, watch } from 'vue';
import { api, call, type SpoilageLineRequest, type SpoilageRequest } from '@/api';
import type { BookingResult, BookingStart } from '@/shared/booking';
import {
  AMOUNT_RULES, amountInput, amountRequest, EMPTY_HEAD, headRequest, stillInStock, useBookingPreview, useProductBooking,
  type AmountInput, type EntryOption, type ProductBooking, type ProductBookingValues,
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
  const inStock = stillInStock(() => subject.entries.value.value);
  const subject: ProductBooking<SpoilageValues> = useProductBooking<SpoilageValues, SpoilageRequest>({
    kind: 'spoilage', type: 'SPOIL', start, initial: INITIAL, events,
    begin: ({ stockUnit }, entry) => ({
      lines: [{ amount: '', unit: String(stockUnit.id), stockEntryId: entry === undefined ? '' : String(entry.id) }],
    }),
    rules: {
      'lines[].amount': AMOUNT_RULES,
      'lines[].unit': [required()],
      'lines[].stockEntryId': [required(), (value) => (subject.booking.isRepeat() ? undefined : inStock(value))],
    },
    labels: {
      'lines[].amount': textKey('web.booking.amount.amount'), 'lines[].unit': textKey('web.booking.amount.unit'),
      'lines[].stockEntryId': textKey('web.booking.entry.label'),
    },
    request: (values) => ({ ...headRequest(values), lines: [lineOf(values)] }),
    send: (body, headers) => call(api.bookSpoilage({ body, headers })),
  });
  const { booking, product, entries, choose } = subject;
  const form = booking.form;
  const line = computed(() => form.values.lines[0] ?? NO_LINE);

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
      booking.propose({ lines: [{ ...line.value, stockEntryId: String(only.id) }] });
    }
  });

  const options = computed<readonly EntryOption[]>(() => withTaken(
    (entries.value.value ?? (start.entry === undefined ? [] : [start.entry.entry])).map((entry) => ({ entry })),
    takenByEntry(effect.value.value)));

  return {
    booking, product, entries, choose, effect, options,
    /** What the preview says about the entry chosen. */
    shown: computed(() => effect.value.value?.[0]),
    takeAvailable: (available: Parameters<typeof amountInput>[0]): void => {
      const { amount, unit } = amountInput(available);
      form.set('lines[0].amount', amount);
      form.set('lines[0].unit', unit);
    },
  };
}
