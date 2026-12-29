import { nextTick, shallowReactive, shallowRef, watch } from 'vue';
import { api, call, isApiError, type PurchasePreviewLineResponse, type PurchaseRequest, type Ref as RecordRef, type UnitRef } from '@/api';
import type { BookingRequest, BookingResult } from '@/shared/booking';
import {
  AMOUNT_RULES, EMPTY_HEAD, fieldOfLine, FREEZER_RULE, isEntered, lineAt, loadContainerTypes, loadLocations, loadStores, NOTE_MAX_LENGTH, resolveCode,
  useBookingPreview, useEnterableUnits, useFreezerConfirmations, useProductBooking, useProposals, useRecordField, type AmountInput,
  type BookingPreview,
  type ChosenProduct, type EnterableUnits, type ProductBooking, type Proposals, type ScannedPackage,
} from '@/shared/booking/form';
import { isSessionAnswer } from '@/shared/composables/lostAnswer';
import { calendarDate, decimal, maxLength, type StoredText, type Validator } from '@/shared/form';
import { valueAt } from '@/shared/form/paths';
import { textKey, useText } from '@/shared/i18n';
import { onePackage, onePackageMore } from './purchasePackages';
import {
  bookingRequest, fieldOf, lineProposals, NO_LINE, PRICE_RULE, previewRequest, PROPOSED_FIELDS, TARE_RULE, type PurchaseLine, type PurchaseValues,
} from './purchaseRequest';

/** The answer of a preview with the lines it is about: these come and go while the server is asked. */
interface PurchasePreview {
  readonly keys: readonly number[];
  readonly lines: readonly PurchasePreviewLineResponse[];
}

const INITIAL: PurchaseValues = { ...EMPTY_HEAD, productId: '', lines: [NO_LINE], storeId: '', purchasedOn: '', answered: false };

/**
 * W19.5, FM-BK-7: the form of a purchase: one product, one or more entries. Everything the user leaves alone follows the
 * proposals of the server; what is booked is what the form showed when the button was pressed (`useProposals`): never a price or a
 * date nobody has seen, never a proposal the user has emptied.
 */
export function usePurchase(start: Pick<BookingRequest<'purchase'>, 'product'>, events: { booked: (result: BookingResult) => void; changed: () => void }) {
  const { locale } = useText();
  /** The packages scanned, by the id of their barcode: the contract of a purchase names a barcode only by it. */
  const packages = shallowReactive(new Map<string, ScannedPackage>());

  /** A field that waits for its proposal is not empty yet. What the server refuses, it says itself when the button is pressed. */
  const isKnown = (): boolean => !effect.pending.value && effect.refusal.value.length === 0;
  const known = (rule: Validator): Validator => (value, context) => (isKnown() ? rule(value, context) : undefined);
  const chosen: Validator = (value) => (value === '' ? { code: 'REQUIRED', key: textKey('web.form.required') } : undefined);

  const subject: ProductBooking<PurchaseValues> = useProductBooking<PurchaseValues, PurchaseRequest>({
    kind: 'purchase', type: 'PURCHASE', start, initial: INITIAL, events, withoutEntries: true,
    begin: () => {
      packages.clear();
      return { lines: [NO_LINE], storeId: '', purchasedOn: '', answered: false };
    },
    firstField: () => 'lines[0].amount',
    rules: {
      'lines[].amount': AMOUNT_RULES,
      'lines[].unit': [known(chosen), (value, context) => units.available(value, context)],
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
      'lines[].confirmNotFreezable': textKey('web.booking.freezer.confirm'), 'lines[].price': textKey('web.bookings.purchase.priceName'),
      'lines[].containerTypeId': textKey('web.booking.record.containerType'), 'lines[].tareWeight': textKey('web.booking.record.tareWeight'),
      storeId: textKey('web.booking.record.store'), purchasedOn: textKey('web.bookings.purchase.purchasedOn'),
    },
    fieldOf,
    refused: (error) => [locations, stores, containerTypes, units].forEach((field) => field.refused(error)),
    request: bookingRequest,
    send: (body, headers) => call(api.bookPurchase({ body, headers })),
  });
  const { booking, product } = subject;
  const { form } = booking;
  const rows = form.rows<PurchaseLine>('lines');
  const keysNow = (): number[] => rows.items.map((_line, index) => rows.key(index));

  /** The units the server has named with its proposals. */
  const previewed = shallowRef<(UnitRef | undefined)[]>([]);
  /** FM-U-5: those of each entry, with the package of its own. */
  const units: EnterableUnits = useEnterableUnits({
    product: () => product.chosen.value, booking, fields: () => rows.items.map((_line, index) => `${lineAt(index)}.unit`),
    packageOf: (field) => String(valueAt(form.values, field.replace(/unit$/, 'productBarcodeId'))),
    named: () => [...[...packages.values()].map(({ unit }) => unit), ...previewed.value] });
  const asked = (): PurchaseRequest => previewRequest(form);
  const effect: BookingPreview<PurchasePreview> = useBookingPreview<PurchasePreview>({
    subject: () => (form.values.productId === '' ? undefined : form.values.productId),
    input: () => JSON.stringify([keysNow(), asked()]),
    read: async (signal) => {
      const keys = keysNow();
      const { preview } = await call(api.bookPurchase({ query: { preview: true }, body: asked(), signal }));
      previewed.value = (preview?.lines ?? []).map(({ unit }) => unit);
      return { keys, lines: preview?.lines ?? [] };
    },
  });
  /** D62: the unit an amount was entered beside, of the entries in which another one has been proposed since: 3 packages are not 3 g. */
  const unitsBefore = new Map<number, string>();
  const unitPath = (index: number): string => `${lineAt(index)}.unit`;
  watch(() => rows.items.map(({ amount, unit }, index) => ({ key: rows.key(index), hasAmount: amount !== '', unit })), (now, before) =>
    now.forEach(({ key, hasAmount, unit }, index) => {
      const known = before.find((line) => line.key === key)?.unit ?? '';
      if (!hasAmount || isEntered(form, unitPath(index))) {
        unitsBefore.delete(key);
      } else if (known !== '' && known !== unit && !unitsBefore.has(key) && booking.notice.value?.fields.includes(unitPath(index)) !== true) {
        unitsBefore.set(key, known);
      }
    }), { flush: 'sync' });
  /** Their paths, once: the next press names them and books nothing, the one after it books what is shown. */
  function changedUnits(): string[] {
    const changed = rows.items.flatMap(({ unit }, index) => (![undefined, unit].includes(unitsBefore.get(rows.key(index))) ? [unitPath(index)] : []));
    unitsBefore.clear();
    return changed;
  }
  const proposals: Proposals = useProposals<PurchaseValues, PurchasePreview>(booking, effect, {
    // an answer counts only while the entries are those it was asked about: their keys are part of `input`
    proposed: ({ lines }) => [
      { path: 'purchasedOn', value: lines[0]?.purchasedOn ?? '' },
      ...lines.flatMap((line, index) => lineProposals(index, line)),
    ],
    fields: () => ['purchasedOn', ...rows.items.flatMap((_line, index) => PROPOSED_FIELDS
      .filter((field) => field !== 'dueDate' || product.details.value.value?.neverExpires !== true).map((field) => fieldOfLine(lineAt(index), field)))],
    demanded: () => [...freezer.unconfirmed(), ...changedUnits()],
    answered: ({ lines }) => ['answered', ...lines.map((_line, index) => fieldOfLine(lineAt(index), 'answered'))],
  });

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

  /** One package as an amount, in the units that can be entered for it. */
  const packageAmount = async (of: ChosenProduct, scanned: ScannedPackage): Promise<AmountInput | undefined> =>
    onePackage(of.id, scanned, await units.read(String(scanned.barcodeId)));

  async function focusAmount(index: number): Promise<void> {
    await nextTick();
    document.getElementById(form.idOf(`${lineAt(index)}.amount`))?.focus();
  }

  /** W19.5, "another entry": the same package goes to another place, so what was scanned and its unit go along. */
  async function addLine(): Promise<void> {
    const last = rows.items.length - 1;
    const { productBarcodeId, unit, scannedUnit } = rows.items[last] ?? NO_LINE;
    const isUnitEntered = isEntered(form, `${lineAt(last)}.unit`);
    rows.add({ ...NO_LINE, productBarcodeId, scannedUnit: isUnitEntered ? scannedUnit : '' });
    if (isUnitEntered) {
      form.set(`${lineAt(last + 1)}.unit`, unit);
    }
    await focusAmount(last + 1);
  }

  async function removeLine(index: number): Promise<void> {
    rows.remove(index);
    await focusAmount(Math.min(index, rows.items.length - 1));
  }

  const setInLine = (index: number, field: keyof PurchaseLine, value: string): void => form.set(fieldOfLine(lineAt(index), field), value);
  /** The user has chosen the unit; else it is a proposal or what a scan has put in. */
  const isUnitChosen = (index: number): boolean =>
    isEntered(form, `${lineAt(index)}.unit`) && rows.items[index]?.unit !== rows.items[index]?.scannedUnit;

  /**
   * FM-P-4: the entry is not of the package after all (its barcode was deleted, another one was scanned). What the user entered
   * stays; the unit of the scan goes with it, and the server proposes one again.
   */
  async function removePackage(index: number): Promise<void> {
    const line = rows.items[index];
    if (line !== undefined && line.scannedUnit !== '' && !isUnitChosen(index)) {
      form.propose(`${lineAt(index)}.unit`, ''); // without input as before the scan
      setInLine(index, 'unit', '');
    }
    (['productBarcodeId', 'scannedUnit', 'scannedAmount'] as const).forEach((field) => setInLine(index, field, ''));
    await focusAmount(index);
  }

  /**
   * FM-P-4: takes a scanned package into the purchase: into an entry without an amount, else as one more of the entry the scans
   * before have filled, else as another entry. An amount, a unit or a price the user entered is never changed.
   */
  function takePackage(scanned: ScannedPackage, one: AmountInput | undefined): StoredText {
    const { code } = scanned;
    const barcode = String(scanned.barcodeId);
    packages.set(barcode, scanned);
    function fill(index: number, amount: string): void {
      setInLine(index, 'productBarcodeId', barcode);
      if (one !== undefined) {
        if (!isUnitChosen(index)) {
          setInLine(index, 'scannedUnit', one.unit);
        }
        setInLine(index, 'unit', one.unit);
        setInLine(index, 'amount', amount);
        setInLine(index, 'scannedAmount', amount);
      }
    }
    const isUnitFree = (index: number): boolean => one === undefined || !isUnitChosen(index) || rows.items[index]?.unit === one.unit;
    const blank = rows.items.findIndex((line, index) => line.amount === '' && ['', barcode].includes(line.productBarcodeId) && isUnitFree(index));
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

  /** The form is still about this product, and nothing has been sent since the scan (`mark`): else the package is not taken. */
  const isAbout = (of: ChosenProduct, isUnsent: () => boolean): boolean => product.chosen.value === of && isUnsent();

  /** The package the product was chosen with; a further scan waits until it is in its entry. */
  let filling: Promise<unknown> = Promise.resolve();

  /**
   * Chooses a product. The package it was scanned with may be known only when the user has gone on: it never replaces what was entered
   * and is never dropped silently. What is to be said about it, if anything.
   */
  async function choose(next: ChosenProduct | undefined): Promise<StoredText | undefined> {
    await subject.choose(next);
    const scanned = product.chosen.value === next ? next?.scanned : undefined;
    if (next === undefined || scanned === undefined) {
      return undefined;
    }
    const isUnsent = booking.mark();
    const filled = packageAmount(next, scanned).then((one) => {
      if (!isUnsent()) {
        return { key: textKey('web.bookings.purchase.scanTooLate'), args: [scanned.code] };
      }
      return product.chosen.value === next ? takeFirstPackage(scanned, one) : undefined;
    });
    filling = filled;
    return filled;
  }

  /** The package the purchase began with: an amount entered meanwhile is one of this package, not a purchase beside it. */
  function takeFirstPackage(scanned: ScannedPackage, one: AmountInput | undefined): StoredText | undefined {
    const [first] = rows.items;
    if (first === undefined || first.amount === '' || first.productBarcodeId !== '') {
      const isUntouched = !form.dirty.value;
      const said = takePackage(scanned, one);
      return isUntouched ? undefined : said; // the filled fields say it
    }
    packages.set(String(scanned.barcodeId), scanned);
    setInLine(0, 'productBarcodeId', String(scanned.barcodeId));
    return { key: textKey('web.bookings.purchase.scanJoined'), args: [scanned.code, { number: 1 }] };
  }

  /** W19.5, FM-QR-2: a scan while the purchase of a product is being filled in; what is to be said about it. */
  async function furtherScan(code: string): Promise<StoredText | undefined> {
    const isUnsent = booking.mark();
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
    if (about === undefined || !isAbout(about, isUnsent)) {
      return { key: textKey('web.booking.form.scanNotUsed'), args: [code] };
    }
    if (found.id !== about.id) {
      if (form.dirty.value || subject.given.value) {
        return { key: form.dirty.value ? textKey('web.booking.form.scanNotUsed') : textKey('web.booking.form.scanNotUsedGiven'), args: [code] };
      }
      return choose(found);
    }
    if (found.scanned === undefined) {
      return { key: textKey('web.bookings.purchase.scanSame'), args: [about.name] };
    }
    const one = await packageAmount(about, found.scanned);
    return isAbout(about, isUnsent) ? takePackage(found.scanned, one) : { key: textKey('web.booking.form.scanNotUsed'), args: [code] };
  }

  return { ...subject, choose, effect, proposals, rows, units, locations, stores, containerTypes, freezer, addLine, removeLine, removePackage, furtherScan,
    /** The package an entry belongs to, by the id of its barcode. */
    packageOf: (barcodeId: string) => packages.get(barcodeId),
    /** What the preview says of a line as it is now. */
    shown: (key: number) => (effect.pending.value ? undefined : answered(key)),
  };
}

export type Purchase = ReturnType<typeof usePurchase>;
