import { computed, nextTick, shallowReactive, watch } from 'vue';
import { api, call, isApiError, type PurchasePreviewLineResponse, type PurchaseRequest, type Ref as RecordRef, type UnitRef } from '@/api';
import type { BookingRequest, BookingResult } from '@/shared/booking';
import {
  AMOUNT_RULES, EMPTY_HEAD, fieldOfLine, FREEZER_RULE, isEntered, lineAt, loadContainerTypes, loadLocations, loadStores, NOTE_MAX_LENGTH, resolveCode,
  useBookingPreview, useFreezerConfirmations, useProductBooking, useProposals, useRecordField, type BookingPreview, type ChosenProduct,
  type ProductBooking, type Proposals, type ScannedPackage,
} from '@/shared/booking/form';
import { isSessionAnswer } from '@/shared/composables/lostAnswer';
import { calendarDate, decimal, maxLength, type StoredText, type Validator } from '@/shared/form';
import { valueAt } from '@/shared/form/paths';
import { textKey, useText } from '@/shared/i18n';
import { onePackage, onePackageMore, type PackageAmount } from './purchasePackages';
import {
  bookingRequest, fieldOf, lineProposals, NO_LINE, PRICE_RULE, previewRequest, TARE_RULE, type PurchaseLine, type PurchaseValues,
} from './purchaseRequest';

/** The answer of a preview with the lines it is about: these come and go while the server is asked. */
interface PurchasePreview {
  readonly keys: readonly number[];
  readonly lines: readonly PurchasePreviewLineResponse[];
}

const INITIAL: PurchaseValues = { ...EMPTY_HEAD, productId: '', lines: [NO_LINE], storeId: '', purchasedOn: '' };

/**
 * W19.5, FM-BK-7: the form of a purchase: one product, one or more entries. Everything the user leaves alone follows the
 * proposals of the server; what is booked is what the form shows, never a proposal the user has emptied.
 */
export function usePurchase(start: Pick<BookingRequest<'purchase'>, 'product'>, events: { booked: (result: BookingResult) => void; changed: () => void }) {
  const { locale } = useText();
  /** The units of the packages scanned: they can be entered as well, although the product does not name them. */
  const packageUnits = shallowReactive(new Map<number, UnitRef>());

  /** Only an answer to this input says that a field gets no proposal; else the booking asks for it, and says why there is none. */
  const isAnswered = (): boolean => effect.value.value !== undefined && !effect.pending.value;
  const known = (rule: Validator): Validator => (value, context) => (isAnswered() ? rule(value, context) : undefined);
  const chosen: Validator = (value) => (value === '' ? { code: 'REQUIRED', key: textKey('web.form.required') } : undefined);

  const subject: ProductBooking<PurchaseValues> = useProductBooking<PurchaseValues, PurchaseRequest>({
    kind: 'purchase', type: 'PURCHASE', start, initial: INITIAL, events, withoutEntries: true,
    begin: () => {
      packageUnits.clear();
      return { lines: [NO_LINE], storeId: '', purchasedOn: '' };
    },
    firstField: () => 'lines[0].amount',
    rules: {
      'lines[].amount': AMOUNT_RULES,
      'lines[].unit': [known(chosen)],
      'lines[].locationId': [known(chosen), (value, context) => locations.available(value, context)],
      'lines[].dueDate': [calendarDate()],
      'lines[].chillFrom': [calendarDate()],
      'lines[].containerTypeId': [(value, context) => containerTypes.available(value, context)],
      'lines[].tareWeight': [decimal(TARE_RULE)],
      'lines[].price': [decimal(PRICE_RULE)],
      'lines[].note': [maxLength(NOTE_MAX_LENGTH)],
      'lines[].confirmNotFreezable': [FREEZER_RULE],
      storeId: [(value, context) => stores.available(value, context)],
      purchasedOn: [calendarDate()],
    },
    labels: {
      'lines[].productId': textKey('web.booking.product.label'), 'lines[].amount': textKey('web.booking.amount.amount'),
      'lines[].unit': textKey('web.booking.amount.unit'), 'lines[].locationId': textKey('web.booking.record.location'),
      'lines[].dueDate': textKey('web.booking.date.due'), 'lines[].chillFrom': textKey('web.booking.date.chillFrom'),
      'lines[].confirmNotFreezable': textKey('web.booking.freezer.confirm'),
    },
    fieldOf,
    refused: (error) => [locations, stores, containerTypes].forEach((field) => field.refused(error)),
    request: async (values) => {
      const settled = proposals.settle(await effect.answer());
      // D62: a price nobody has seen is never booked, not even one the server would propose by now
      return bookingRequest(values, (path) => (path.endsWith('.price') ? shown(path) : settled(path)));
    },
    send: (body, headers) => call(api.bookPurchase({ body, headers })),
  });
  const { booking, product } = subject;
  const { form } = booking;
  const rows = form.rows<PurchaseLine>('lines');
  const keysNow = (): number[] => rows.items.map((_line, index) => rows.key(index));

  const shown = (path: string) => valueAt(form.values, path) as string | boolean;
  const asked = () => previewRequest(form.values, (path) => isEntered(form, path), shown);
  const effect: BookingPreview<PurchasePreview> = useBookingPreview<PurchasePreview>({
    subject: () => (form.values.productId === '' ? undefined : form.values.productId),
    input: () => JSON.stringify([keysNow(), asked()]),
    read: async (signal) => {
      const keys = keysNow();
      const { preview } = await call(api.bookPurchase({ query: { preview: true }, body: asked(), signal }));
      return { keys, lines: preview?.lines ?? [] };
    },
  });
  const proposals: Proposals<PurchasePreview> = useProposals<PurchaseValues, PurchasePreview>(booking, effect, ({ keys, lines }) => [
    { path: 'purchasedOn', value: lines[0]?.purchasedOn ?? '' },
    ...lines.flatMap((line, asIt) => {
      const index = keysNow().indexOf(keys[asIt] ?? -1);
      return index < 0 ? [] : lineProposals(index, line);
    }),
  ]);

  /** What the server said of a line last, also of an input before. */
  function answered(key: number): PurchasePreviewLineResponse | undefined {
    const answer = effect.value.value;
    return answer?.lines[answer.keys.indexOf(key)];
  }
  const named = (of: (line: PurchasePreviewLineResponse) => RecordRef | undefined) => (): RecordRef[] =>
    (effect.value.value?.lines ?? []).map(of).filter((record) => record !== undefined);
  const isRepeat = (): boolean => booking.isRepeat();
  const locations = useRecordField({ load: loadLocations, field: 'locationId', named: named(({ location }) => location),
    chosen: () => form.values.lines.map(({ locationId }) => locationId), isRepeat });
  const stores = useRecordField({ load: loadStores, field: 'storeId', chosen: () => [form.values.storeId], isRepeat });
  const containerTypes = useRecordField({ load: loadContainerTypes, field: 'containerTypeId', named: named(({ containerType }) => containerType),
    chosen: () => form.values.lines.map(({ containerTypeId }) => containerTypeId), isRepeat });

  const freezer = useFreezerConfirmations(form, () => rows.items.map(({ locationId }, index) => {
    const answer = answered(rows.key(index));
    return { key: rows.key(index), path: `${lineAt(index)}.confirmNotFreezable`, locationId,
      notFreezable: answer?.notFreezable === true && String(answer.location?.id) === locationId };
  }));

  /** D62: a price is proposed for this amount of this package at this store: when they change, it is no longer right. */
  const priced = () => rows.items.map(({ amount, unit, productBarcodeId }, index) => ({ key: rows.key(index),
    basis: JSON.stringify([amount, isEntered(form, `${lineAt(index)}.unit`) ? unit : '', productBarcodeId, form.values.storeId]) }));
  watch(priced, (now, before) => now.forEach(({ key, basis }, index) => {
    const known = before.find((line) => line.key === key);
    if (known !== undefined && known.basis !== basis) {
      proposals.withdraw(`${lineAt(index)}.price`);
    }
  }));

  const units = computed<readonly UnitRef[]>(() => {
    const all = [...product.units.value, ...packageUnits.values(), ...(effect.value.value?.lines ?? []).flatMap(({ unit }) => unit ?? [])];
    return [...new Map(all.map((unit) => [unit.id, unit])).values()];
  });

  async function focusAmount(index: number): Promise<void> {
    await nextTick();
    document.getElementById(form.idOf(`${lineAt(index)}.amount`))?.focus();
  }

  /** W19.5, "another entry": the same package goes to another place, so what was scanned and its unit go along. */
  async function addLine(): Promise<void> {
    const last = rows.items.length - 1;
    const { productBarcodeId, unit } = rows.items[last] ?? NO_LINE;
    const isUnitEntered = isEntered(form, `${lineAt(last)}.unit`);
    rows.add({ ...NO_LINE, productBarcodeId });
    if (isUnitEntered) {
      form.set(`${lineAt(last + 1)}.unit`, unit);
    }
    await focusAmount(last + 1);
  }

  async function removeLine(index: number): Promise<void> {
    rows.remove(index);
    await focusAmount(Math.min(index, rows.items.length - 1));
  }

  /**
   * FM-P-4: takes a scanned package into the purchase: into an entry without an amount, else as one more of the entry the scans
   * before have filled, else as another entry. An amount, a unit or a price the user entered is never changed.
   */
  function takePackage({ barcodeId }: ScannedPackage, { amount: one, unit }: PackageAmount, code: string): StoredText {
    if (unit !== undefined) {
      packageUnits.set(unit.id, unit);
    }
    const barcode = String(barcodeId);
    const set = (index: number, field: keyof PurchaseLine, value: string): void => form.set(fieldOfLine(lineAt(index), field), value);
    function fill(index: number, amount: string): void {
      set(index, 'productBarcodeId', barcode);
      if (one !== undefined) {
        set(index, 'unit', one.unit);
        set(index, 'amount', amount);
        set(index, 'scannedAmount', amount);
      }
    }
    const blank = rows.items.findIndex((line) => line.amount === '' && ['', barcode].includes(line.productBarcodeId));
    if (blank >= 0) {
      fill(blank, one?.amount ?? '');
      return { key: textKey('web.bookings.purchase.scanTaken'), args: [code, { number: blank + 1 }] };
    }
    const same = one === undefined ? -1 : rows.items.findIndex((line, index) => line.productBarcodeId === barcode && line.unit === one.unit
      && line.amount === line.scannedAmount && !isEntered(form, `${lineAt(index)}.price`));
    if (one !== undefined && same >= 0) {
      fill(same, onePackageMore(rows.items[same]?.amount ?? '', one.amount));
      return { key: textKey('web.bookings.purchase.scanRaised'), args: [code, { number: same + 1 }] };
    }
    rows.add(NO_LINE);
    fill(rows.items.length - 1, one?.amount ?? '');
    return { key: textKey('web.bookings.purchase.scanAdded'), args: [code, { number: rows.items.length }] };
  }

  /** The form is still about this product and not being sent. */
  const isAbout = (of: ChosenProduct): boolean => product.chosen.value === of && !form.busy.value;

  /** The package the product was chosen with; a further scan waits until it is in its entry. */
  let filling: Promise<unknown> = Promise.resolve();

  async function choose(next: ChosenProduct | undefined): Promise<void> {
    await subject.choose(next);
    const scanned = product.chosen.value === next ? next?.scanned : undefined;
    if (next !== undefined && scanned !== undefined) {
      filling = onePackage(next.id, scanned).then((one) => {
        if (isAbout(next)) {
          takePackage(scanned, one, '');
        }
      });
      await filling;
    }
  }

  /** W19.5, FM-QR-2: a scan while the purchase of a product is being filled in; what is to be said about it. */
  async function furtherScan(code: string): Promise<StoredText | undefined> {
    await filling;
    const about = product.chosen.value;
    const language = locale.value;
    let resolved: Awaited<ReturnType<typeof resolveCode>>;
    try {
      resolved = await resolveCode(code, language);
    } catch (error) {
      if (!isApiError(error)) {
        throw error;
      }
      return isSessionAnswer(error) ? undefined : { key: textKey('web.booking.product.failed') };
    }
    if ('isUnknown' in resolved) {
      return { key: textKey('web.booking.product.unknownBarcode'), args: [code] };
    }
    if ('refused' in resolved) {
      return resolved.refused;
    }
    const found = resolved.product;
    if (about === undefined || !isAbout(about)) {
      return { key: textKey('web.booking.form.scanNotUsed'), args: [code] };
    }
    if (found.id !== about.id) {
      if (form.dirty.value || subject.given.value) {
        return { key: form.dirty.value ? textKey('web.booking.form.scanNotUsed') : textKey('web.booking.form.scanNotUsedGiven'), args: [code] };
      }
      await choose(found);
      return undefined;
    }
    if (found.scanned === undefined) {
      return { key: textKey('web.bookings.purchase.scanSame'), args: [about.name] };
    }
    const one = await onePackage(found.id, found.scanned);
    return isAbout(about) ? takePackage(found.scanned, one, code) : { key: textKey('web.booking.form.scanNotUsed'), args: [code] };
  }

  return { ...subject, choose, effect, proposals, rows, units, locations, stores, containerTypes, freezer, addLine, removeLine, furtherScan,
    /** What the preview says of a line as it is now. */
    shown: (key: number) => (effect.pending.value ? undefined : answered(key)),
  };
}

export type Purchase = ReturnType<typeof usePurchase>;
