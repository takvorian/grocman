import { computed, watch } from 'vue';
import { api, call, type ConsumptionLineRequest, type ConsumptionRequest, type StockEntryResponse } from '@/api';
import type { BookingResult, BookingStart } from '@/shared/booking';
import {
  AMOUNT_RULES, amountInput, amountRequest, EMPTY_HEAD, exactly, headRequest, stillInStock, useBookingPreview, useEntryOptions,
  useProductBooking, type AmountInput, type ProductBooking, type ProductBookingValues, type QuickAmount,
} from '@/shared/booking/form';
import { required } from '@/shared/form';
import { fromApiNumber, useFormat } from '@/shared/format';
import { textKey, useText } from '@/shared/i18n';
import { previewLines, takenByEntry, withTaken } from './withdrawalPreview';

interface ConsumptionLine extends AmountInput {
  /** `''`: the server chooses the entries (FM-S-4). */
  stockEntryId: string;
}

export interface ConsumptionValues extends ProductBookingValues {
  lines: ConsumptionLine[];
  /** D58 (e): what the entry named does not have comes from the next ones. */
  takeRest: boolean;
}

const NO_LINE: ConsumptionLine = { amount: '', unit: '', stockEntryId: '' };
const INITIAL: ConsumptionValues = { ...EMPTY_HEAD, productId: '', lines: [NO_LINE], takeRest: true };

const askPreview = async (lines: ConsumptionLineRequest[], signal?: AbortSignal) =>
  previewLines(await call(api.bookConsumption({ query: { preview: true }, body: { lines }, signal })));

/**
 * W19.2, FM-BK-8, D58: the form of a consumption. Which entries the server takes, what is missing and what is there is only
 * ever read from its preview; the client neither orders entries nor calculates amounts.
 */
export function useConsumption(start: BookingStart, events: { booked: (result: BookingResult) => void; changed: () => void }) {
  const { t } = useText();
  const format = useFormat();
  const inStock = stillInStock(() => subject.entries.value.value);

  const subject: ProductBooking<ConsumptionValues> = useProductBooking<ConsumptionValues, ConsumptionRequest>({
    kind: 'consumption', type: 'CONSUME', start, initial: INITIAL, events,
    begin: ({ stockUnit }, entry) => ({
      lines: [{ amount: '', unit: String(stockUnit.id), stockEntryId: entry === undefined ? '' : String(entry.id) }],
    }),
    rules: {
      'lines[].amount': AMOUNT_RULES,
      'lines[].unit': [required()],
      // what was sent without an answer is repeated as it was, even if it used the entry up
      'lines[].stockEntryId': [(value) => (subject.booking.isRepeat() ? undefined : inStock(value))],
    },
    labels: {
      'lines[].amount': textKey('web.booking.amount.amount'), 'lines[].unit': textKey('web.booking.amount.unit'),
      'lines[].stockEntryId': textKey('web.booking.entry.label'), 'lines[].productId': textKey('web.booking.product.label'),
    },
    request: async (values) => ({ ...headRequest(values), lines: await linesOf(values) }),
    send: (body, headers) => call(api.bookConsumption({ body, headers })),
  });
  const { booking, product, entries, choose } = subject;
  const form = booking.form;
  const line = computed(() => form.values.lines[0] ?? NO_LINE);

  const byProduct = (productId: number, amount?: { amount: number; unit: string }, stateId?: number): ConsumptionLineRequest => {
    const barcode = product.chosen.value?.scanned?.barcodeId;
    return { productId, ...amount, ...(stateId === undefined ? {} : { stateId }),
      ...(barcode === undefined ? {} : { productBarcodeId: barcode }) };
  };

  const entryOf = (id: string): StockEntryResponse | undefined => [...entries.value.value ?? [], start.entry?.entry]
    .find((entry) => String(entry?.id) === id);

  /** D58 (e): an entry that has too little is taken as it is, the rest, as the server names it, from stock like it. */
  async function linesOf(values: ConsumptionValues, signal?: AbortSignal): Promise<ConsumptionLineRequest[]> {
    const { stockEntryId, ...entered } = values.lines[0] ?? NO_LINE;
    const amount = amountRequest(entered);
    if (stockEntryId === '') {
      return [byProduct(Number(values.productId), amount)];
    }
    const named = { stockEntryId: Number(stockEntryId), ...amount };
    if (!values.takeRest) {
      return [named];
    }
    const [shown] = await askPreview([named], signal);
    if (shown?.missing === undefined || shown.available.amount === 0) {
      return [named];
    }
    return [{ stockEntryId: named.stockEntryId, ...exactly(shown.available) },
      byProduct(Number(values.productId), exactly(shown.missing), entryOf(stockEntryId)?.state?.id)];
  }

  const productId = (): string | undefined => (form.values.productId === '' ? undefined : form.values.productId);
  /** FM-S-4: every entry the server may take from, in its order; what can be taken at all. */
  const order = useBookingPreview({
    subject: productId, input: () => '',
    read: async (signal) => (await askPreview([byProduct(Number(productId()))], signal))[0],
  });
  /** What this input would book. */
  const effect = useBookingPreview({
    subject: () => (amountRequest(line.value) === undefined ? undefined : productId()),
    input: () => JSON.stringify([line.value, form.values.takeRest]),
    read: async (signal) => askPreview(await linesOf(form.values, signal), signal),
  });

  /** Not before the order is known, or the entries would change places under the pointer. */
  const known = useEntryOptions(() => (order.value.value?.entries ?? []).map(({ entry }) => ({ entry })),
    () => (order.value.value === undefined && !order.failed.value ? undefined : entries.value.value));
  const taken = computed(() => takenByEntry(effect.value.value));

  // the unit the product is consumed in, once it is known; an amount typed before was meant in the unit it was typed beside
  watch(product.details.value, (details) => {
    if (details?.consumeUnit !== undefined && line.value.amount === '') {
      booking.propose('lines[0].unit', String(details.consumeUnit.id));
    }
  });

  /** W19.2: the quick amount of the product, one package, everything. */
  const quickAmounts = computed<QuickAmount[]>(() => {
    const { quickConsumeAmount, purchaseUnit, stockUnit } = product.details.value.value ?? {};
    const scanned = product.chosen.value?.scanned;
    const packageOf = scanned?.amount !== undefined && scanned.unit !== undefined
      ? { amount: scanned.amount, unit: scanned.unit }
      : purchaseUnit !== undefined && purchaseUnit.id !== stockUnit?.id ? { amount: 1, unit: purchaseUnit } : undefined;
    const everything = line.value.stockEntryId === '' ? order.value.value?.available
      : entryOf(line.value.stockEntryId)?.stockAmount;
    const choice = (id: string, label: string, of: { amount: number; unit: { id: number } }): QuickAmount =>
      ({ id, label, amount: fromApiNumber(of.amount), unitId: String(of.unit.id) });
    const worded = ({ amount, unit }: { amount: number; unit: { abbreviation: string } }): string =>
      format.amount(amount, unit.abbreviation);
    return [
      ...(quickConsumeAmount === undefined || stockUnit === undefined ? []
        : [choice('quick', worded({ amount: quickConsumeAmount, unit: stockUnit }), { amount: quickConsumeAmount, unit: stockUnit })]),
      ...(packageOf === undefined ? []
        : [choice('package', t('web.bookings.consumption.onePackage', [worded(packageOf)]), packageOf)]),
      ...(everything === undefined || everything.amount === 0 ? []
        : [choice('everything', t('web.bookings.consumption.everything', [worded(everything)]), everything)]),
    ];
  });

  function setAmount({ amount, unit }: AmountInput): void {
    form.set('lines[0].amount', amount);
    form.set('lines[0].unit', unit);
  }

  return {
    booking, product, entries, choose, order, effect, quickAmounts, line,
    /** Of the entries in the choice, what is taken. */
    options: computed(() => withTaken(known.value, taken.value)),
    /** The entries taken from, for the warnings about their dates. */
    takenEntries: computed(() => [...taken.value.values()].map(({ entry }) => entry)),
    chooseAmount: ({ amount, unitId }: QuickAmount): void => setAmount({ amount, unit: unitId }),
    takeAvailable: (available: Parameters<typeof amountInput>[0]): void => setAmount(amountInput(available)),
  };
}
