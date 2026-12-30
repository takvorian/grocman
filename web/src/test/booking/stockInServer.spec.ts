import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { DivisionResponse, OpeningRequest, Problem, PurchaseLineRequest, PurchaseRequest, PurchaseResponse } from '@/api';
import { newIdempotencyKey } from '@/shared/booking/idempotency';
import { FakeServer } from '@/test/fakeServer';
import { household, installLabelsServer } from '@/test/labels/labelsServer';
import { completeProducts } from '@/test/products/productsServer';
import { MILLILITRE, PIECE, stockHousehold } from '@/test/stock/stockServer';
import { bookingHousehold, installBookingServer, PACK, reversalOf, type BookingState } from './bookingServer';
import { installStockInServer, OPENINGS, PURCHASES } from './stockInServer';

/** The stand-in answers like the backend (PurchasePlanner, PriceProposals, OpeningService, DueDates), or tests prove nothing. */
let server: FakeServer;
let state: BookingState;
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], now: new Date('2026-12-26T12:00:00Z') });
  server = new FakeServer();
  const labels = household();
  labels.products.products.push(completeProducts()[0]);
  installLabelsServer(server, labels);
  state = installBookingServer(server, bookingHousehold(stockHousehold()));
  installStockInServer(server, state);
  return () => vi.useRealTimers();
});

async function post<T>(path: string, body: object, isPreview = false, key = newIdempotencyKey()): Promise<{ status: number; body: T }> {
  const answer = await server.fetch(new Request(`http://localhost${path}${isPreview ? '?preview=true' : ''}`, { method: 'POST', body: JSON.stringify(body),
    headers: { ...(isPreview ? {} : { 'Idempotency-Key': key }), 'Content-Type': 'application/json' } }));
  return { status: answer.status, body: await answer.json() as T };
}
const line = async (request: PurchaseLineRequest, more: Partial<PurchaseRequest> = {}) =>
  (await post<PurchaseResponse>(PURCHASES, { lines: [request], ...more }, true)).body.preview?.lines[0];
const violations = async (path: string, body: object, isPreview = false) =>
  (await post<Problem>(path, body, isPreview)).body.errors?.map(({ field, code }) => `${field} ${code}`);
const opening = async (request: OpeningRequest) => (await post<DivisionResponse>(OPENINGS, request, true)).body.preview?.lines[0];

describe('the test server of purchases (FM-BK-7)', () => {
  it('FM-BK-7: proposes everything but the amount; with useDefaults=false nothing', async () => {
    expect(await line({ productId: 1 })).toEqual({ product: { id: 1, name: 'Milk' }, notFreezable: false, opened: false,
      unit: expect.objectContaining({ id: 4 }) as unknown, location: { id: 1, name: 'Fridge' }, purchasedOn: '2026-12-26', dueDate: '2027-01-02', chillFrom: '2026-12-31' });
    expect(await line({ productId: 1, amount: 1, unit: '4' }, { useDefaults: false })).toEqual({ product: { id: 1, name: 'Milk' }, notFreezable: false,
      opened: false, amount: 1, unit: expect.objectContaining({ id: 4 }) as unknown, stockAmount: { amount: 1000, unit: expect.objectContaining({ id: 3 }) as unknown } });
    expect(await line({ productId: 7 })).toMatchObject({ containerType: { id: 2 }, tareWeight: 240.5 });
  });

  it('FM-BK-12: the due date depends on location and opening', async () => {
    expect(await line({ productId: 1, opened: true })).toMatchObject({ openedOn: '2026-12-26', dueDate: '2026-12-29' });
    state.details[1] = { ...state.details[1], dueDaysAfterFreezing: 90 };
    expect(await line({ productId: 1, opened: true, locationId: 2 })).toMatchObject({ frozenOn: '2026-12-26', dueDate: '2027-03-26' });
  });

  it('D62: the price of the package at the store, of the product there, of the package, of the product anywhere; not for a dish', async () => {
    const proposal = async (request: PurchaseLineRequest) => (await line({ amount: 1000, unit: '3', ...request }))?.priceProposal;
    state.prices.unshift({ productId: 1, store: { id: 1, name: 'ALDI' }, date: '2026-12-20', perUnit: 0.001 }, { productId: 1, date: '2026-12-25', perUnit: 0.003 });
    expect(await proposal({ productId: 1, productBarcodeId: 11, storeId: 1 })).toMatchObject({ price: 1.19, date: '2026-12-14', store: { id: 1 } });
    expect(await proposal({ productId: 1, storeId: 1 })).toMatchObject({ price: 1, date: '2026-12-20' });
    expect(await proposal({ productId: 1, productBarcodeId: 11 })).toEqual({ price: 1.19 });
    expect(await proposal({ productId: 1 })).toEqual({ price: 3, date: '2026-12-25' });
    expect(await proposal({ productId: 1, price: 2 })).toBeUndefined();
    expect(await proposal({ productId: 7, amount: 1, unit: '5' })).toBeUndefined();
  });

  it('FM-BK-7: a booking refuses what is missing, a preview only what is wrong', async () => {
    expect(await violations(PURCHASES, { useDefaults: false, lines: [{ productId: 1 }] }))
      .toEqual(['lines[0].amount REQUIRED', 'lines[0].unit REQUIRED', 'lines[0].locationId REQUIRED']);
    const wrong = { productId: 2, unit: 'x', locationId: 4, storeId: 99, purchasedOn: '2027-01-01' };
    expect(await violations(PURCHASES, { lines: [wrong] }, true)).toEqual(['lines[0].unit UNIT_UNKNOWN', 'lines[0].locationId REFERENCE_INACTIVE',
      'lines[0].purchasedOn DATE_IN_FUTURE', 'lines[0].storeId UNKNOWN_ID']);
    state.details[2] = { ...state.details[2], active: false };
    expect(await violations(PURCHASES, { lines: [{ productId: 2 }, { productId: 99 }] }, true))
      .toEqual(['lines[0].productId REFERENCE_INACTIVE', 'lines[1].productId UNKNOWN_ID']);
    state.details[2] = { ...state.details[2], active: true, freezable: false, neverExpires: true };
    const frozen = { productId: 2, amount: 1, unit: '1', locationId: 2 };
    expect(await line(frozen)).toMatchObject({ notFreezable: true });
    expect(await violations(PURCHASES, { lines: [{ ...frozen, dueDate: '2027-01-01' }] }))
      .toEqual(['lines[0].confirmNotFreezable NOT_FREEZABLE', 'lines[0].dueDate NEVER_EXPIRES']);
    expect((await post(PURCHASES, { lines: [{ ...frozen, confirmNotFreezable: true }] })).status).toBe(200);
  });

  it('FM-P-4, D62: a barcode converts its own package; another product\'s or a deleted one is refused; its last price is for whole packages', async () => {
    state.barcodes.push({ id: 12, productId: 1, code: '4009876543210', content: 500 });
    const ofPackage = { productId: 1, productBarcodeId: 12, amount: 2, unit: '4' };
    expect(await line(ofPackage)).toMatchObject({ stockAmount: { amount: 1000 } });
    expect(await line({ ...ofPackage, productBarcodeId: 11 })).toMatchObject({ stockAmount: { amount: 2000 }, priceProposal: { price: 2.38 } });
    expect((await line({ productId: 1, productBarcodeId: 11, amount: 1500, unit: '3' }))?.priceProposal).toMatchObject({ price: 1.785, store: { id: 1 } });
    expect(await violations(PURCHASES, { lines: [{ ...ofPackage, productBarcodeId: 99 }, { ...ofPackage, productId: 2 }] }, true))
      .toEqual(['lines[0].productBarcodeId UNKNOWN_ID', 'lines[1].productBarcodeId BARCODE_NOT_OF_PRODUCT']);
  });

  // BarcodePrices.Content: the content, else one unit of the package (BarcodeConversions.packageUnit), which a measure is not
  it('FM-P-4, D40, D62: the last price of a barcode is for whole trays, of one without content for whole purchase units', async () => {
    state.barcodes.push({ id: 13, productId: 1, code: 'TRAY', inPurchaseUnit: { amount: 12, unit: PACK } }, { id: 14, productId: 1, code: 'BARE' });
    state.prices.push({ productId: 1, barcodeId: 13, date: '2026-12-01', perUnit: 0.001 }, { productId: 1, barcodeId: 14, date: '2026-12-01', perUnit: 0.002 });
    const offered = async (productBarcodeId: number, amount: number, unit = '4') =>
      (await line({ productId: 1, productBarcodeId, amount, unit }))?.priceProposal;
    expect((await line({ productId: 1, productBarcodeId: 13, amount: 12, unit: '4' }))?.stockAmount).toMatchObject({ amount: 12_000 });
    expect(await offered(13, 12)).toEqual({ price: 12 });
    expect(await offered(13, 24)).toEqual({ price: 24 });
    expect(await offered(13, 6)).toMatchObject({ price: 7.14, date: '2026-12-14' }); // half a tray: the product anywhere
    expect(await offered(14, 2)).toEqual({ price: 4 });
    expect(await offered(14, 500, '3')).toMatchObject({ date: '2026-12-14' });
    state.details[1] = { ...state.details[1], purchaseUnit: MILLILITRE };
    expect(await offered(14, 1000, '3')).toMatchObject({ date: '2026-12-14' });
  });

  it('FM-P-4, D40, D62: without a purchase unit a stock unit that is a package is the unit of the package, any other is not', async () => {
    state.barcodes.push({ id: 15, productId: 2, code: 'BARE' });
    state.prices.push({ productId: 2, barcodeId: 15, date: '2026-11-01', perUnit: 2 });
    const offered = async (amount: number, unit: string) => (await line({ productId: 2, productBarcodeId: 15, amount, unit }))?.priceProposal;
    state.details[2] = { ...state.details[2], stockUnit: PACK, purchaseUnit: undefined };
    expect(await offered(3, '4')).toEqual({ price: 6 });
    expect(await offered(1.5, '4')).toMatchObject({ date: '2026-12-01' });
    state.details[2] = { ...state.details[2], stockUnit: PIECE };
    expect(await offered(3, '5')).toMatchObject({ date: '2026-12-01' });
  });

  it('FM-U-5: an amount that does not convert is said after everything else, and not of a line whose unit is refused', async () => {
    expect(await violations(PURCHASES, { lines: [{ productId: 2, amount: 1, unit: '4', locationId: 99 }, { productId: 2, amount: 1, unit: 'x' },
      { productId: 2, amount: 1, unit: '1', storeId: 99 }] }, true))
      .toEqual(['lines[0].locationId UNKNOWN_ID', 'lines[1].unit UNIT_UNKNOWN', 'lines[2].storeId UNKNOWN_ID', 'lines[0].unit CONVERSION_NOT_FOUND']);
  });

  // PurchasesIT.purchaseUnit_isProposedOnlyWhereItConverts, amountTooLargeForTheProposedUnit_isRefused
  it('D62: the purchase unit is proposed only where it converts for the line; a booking names the unit it lacks', async () => {
    const pack = state.details[1]?.purchaseUnit ?? { id: 4, name: 'Pack', namePlural: 'Packs', abbreviation: 'pack', decimals: 0, kind: 'PACKAGE' as const };
    state.details[2] = { ...state.details[2], purchaseUnit: pack };
    state.barcodes.push({ id: 21, productId: 2, code: '4009876543227', content: 500 });
    const unitOf = async (request: PurchaseLineRequest) => (await line(request))?.unit?.id;
    expect(await unitOf({ productId: 2, amount: 2 })).toBe(1);
    expect(await unitOf({ productId: 2 })).toBe(1);
    expect(await unitOf({ productId: 2, productBarcodeId: 21 })).toBe(4);
    expect(await unitOf({ productId: 1 })).toBe(4);
    expect(await violations(PURCHASES, { lines: [{ productId: 2, amount: 2 }] })).toEqual(['lines[0].unit CONVERSION_NOT_FOUND']);
    const large = { lines: [{ productId: 1, amount: 99_999_999_999 }] };
    expect(await violations(PURCHASES, large, true)).toEqual(['lines[0].amount CONVERSION_OUT_OF_RANGE']);
    expect(await violations(PURCHASES, large)).toEqual(['lines[0].amount CONVERSION_OUT_OF_RANGE']);
  });

  // PurchasesIT.fieldsLeftEmpty_getNoProposal
  it('D62, D66: a field left empty on purpose gets no proposal, and nothing is counted from it; a value beside it is refused', async () => {
    state.details[7] = { ...state.details[7], defaultDueDays: 30, chillMode: 'DAYS_BEFORE_DUE', chillDays: 5, tareWeight: 42 };
    const left = async (...leaveEmpty: NonNullable<PurchaseLineRequest['leaveEmpty']>) => {
      const shown = await line({ productId: 7, leaveEmpty });
      return (['dueDate', 'chillFrom', 'purchasedOn', 'containerType', 'tareWeight'] as const).filter((field) => shown?.[field] === undefined);
    };
    expect(await left()).toEqual([]);
    expect(await left('DUE_DATE')).toEqual(['dueDate', 'chillFrom']);
    expect(await left('CHILL_FROM')).toEqual(['chillFrom']);
    expect(await left('PURCHASED_ON')).toEqual(['dueDate', 'chillFrom', 'purchasedOn']);
    expect(await left('CONTAINER_TYPE')).toEqual(['containerType', 'tareWeight']);
    expect(await left('TARE_WEIGHT')).toEqual(['tareWeight']);
    expect(await line({ productId: 7, leaveEmpty: ['CONTAINER_TYPE'], tareWeight: 7 })).toMatchObject({ tareWeight: 7 });
    expect(await violations(PURCHASES, { lines: [{ productId: 7, dueDate: '2030-01-01', tareWeight: 1, leaveEmpty: ['DUE_DATE', 'TARE_WEIGHT'] }] }, true))
      .toEqual(['lines[0].leaveEmpty[0] NOT_APPLICABLE', 'lines[0].leaveEmpty[1] NOT_APPLICABLE']);
  });

  // PurchasesIT.openedWithoutPurchaseDate_countsFromTheBooking, frozenWithoutPurchaseDate_countsFromTheBooking
  it('D62, D66: opening and freezing count from the day of the booking without a purchase date', async () => {
    const bought: PurchaseLineRequest = { productId: 1, leaveEmpty: ['PURCHASED_ON'] };
    expect(await line({ ...bought, opened: true })).toMatchObject({ openedOn: '2026-12-26', dueDate: '2026-12-29', chillFrom: '2026-12-27' });
    state.details[1] = { ...state.details[1], dueDaysAfterFreezing: 90 };
    expect(await line({ ...bought, locationId: 2 })).toMatchObject({ frozenOn: '2026-12-26', dueDate: '2027-03-26' });
  });

  // PurchasePricesIT.proposal_isNotBooked
  it('D62: a proposed price comes with what it is per stock unit, and neither is booked', async () => {
    expect(await line({ productId: 1, amount: 2, unit: '4' })).toMatchObject({ priceProposal: { price: 2.38 }, proposedPricePerUnit: 0.0012 });
    const { body } = await post<PurchaseResponse>(PURCHASES, { lines: [{ productId: 1, amount: 2, unit: '4' }] });
    expect(body.entries[0]).not.toHaveProperty('proposedPricePerUnit');
    expect(body.entries[0]).not.toHaveProperty('pricePerUnit');
  });

  it('FM-PR-2, D62: what was paid is the next proposal, of the product and of its package; not for a dish', async () => {
    const buy = (request: PurchaseLineRequest) => post(PURCHASES, { lines: [request] });
    const proposal = async (request: PurchaseLineRequest) => (await line({ amount: 1, unit: '4', ...request }))?.priceProposal;
    await buy({ productId: 1, productBarcodeId: 11, amount: 2, unit: '4', price: 3, purchasedOn: '2026-12-24' });
    expect(await proposal({ productId: 1, productBarcodeId: 11 })).toEqual({ price: 1.5 });
    expect(await proposal({ productId: 1 })).toEqual({ price: 1.5, date: '2026-12-24' });
    const before = state.prices.length;
    await buy({ productId: 7, amount: 1, unit: '5', price: 4 });
    await buy({ productId: 2, amount: 1, unit: '1' });
    expect(state.prices).toHaveLength(before);
  });

  it('FM-BK-6, FM-BK-3: a repeated key books nothing twice; a reversal takes the new entries out again', async () => {
    const key = newIdempotencyKey();
    const body = { lines: [{ productId: 2, amount: 5, unit: '1', price: 2 }, { productId: 2, amount: 6, unit: '1' }] };
    const first = await post<PurchaseResponse>(PURCHASES, body, false, key);
    expect(await post(PURCHASES, body, false, key)).toEqual(first);
    expect(first.body.transaction?.rows.map(({ entryCreated, amount }) => [entryCreated, amount])).toEqual([[true, 5], [true, 6]]);
    expect(state.stock.products[1]?.entries).toHaveLength(4);
    expect((await post(reversalOf(first.body.transaction?.id ?? 0), {})).status).toBe(200);
    expect(state.stock.products[1]?.entries).toHaveLength(2);
  });
});

describe('the test server of openings (FM-BK-10)', () => {
  it('FM-BK-10: the earlier due date, the part as an entry of its own, moved where the product or the request says', async () => {
    state.details[2] = { ...state.details[2], dueDaysAfterOpen: 10, moveOnOpen: true, consumeLocation: { id: 1, name: 'Fridge' } };
    const part = await opening({ stockEntryId: 103, amount: 250, unit: '1' });
    expect(part?.parts).toMatchObject([{ newEntry: true, stockAmount: { amount: 250 }, locationFrom: { id: 3 }, location: { id: 1 }, dueDate: '2027-01-05', openedOn: '2026-12-26' }]);
    expect(part?.rest).toMatchObject({ stockAmount: { amount: 1000 }, opened: false });
    expect(await opening({ stockEntryId: 103, move: false })).toMatchObject({ parts: [{ newEntry: false, location: { id: 3 } }] });
    expect(await opening({ stockEntryId: 103, useDefaults: false })).toMatchObject({ parts: [{ location: { id: 3 } }] });
    expect((await opening({ stockEntryId: 103, useDefaults: false }))?.parts[0]).not.toHaveProperty('dueDate');
    expect((await opening({ stockEntryId: 101 }))?.parts[0]).toMatchObject({ dueDateOld: '2026-12-20', dueDate: '2026-12-20' });
  });

  it('FM-BK-12: thawing and freezing', async () => {
    state.details[7] = { ...state.details[7], dueDaysAfterThawing: 5, dueDaysAfterOpen: 2 };
    expect((await opening({ stockEntryId: 107, locationId: 1 }))?.parts[0]).toMatchObject({ thawing: true, dueDate: '2026-12-28' });
    expect((await opening({ stockEntryId: 107 }))?.parts[0]).toMatchObject({ thawing: false, freezing: false, dueDate: '2027-06-01' });
    state.details[2] = { ...state.details[2], freezable: false };
    expect((await opening({ stockEntryId: 103, locationId: 2 }))?.parts[0]).toMatchObject({ freezing: true, notFreezable: true });
    expect(await violations(OPENINGS, { stockEntryId: 103, locationId: 2 })).toEqual(['confirmNotFreezable NOT_FREEZABLE']);
  });

  it('FM-BK-10: what is refused: closed and opened entries first, then the values, then what is not there', async () => {
    expect((await post<Problem>(OPENINGS, { stockEntryId: 102 })).body.code).toBe('STOCK_ENTRY_OPENED');
    expect(await violations(OPENINGS, { stockEntryId: 999 }, true)).toEqual(['stockEntryId UNKNOWN_ID']); // there never was one
    const [milk] = state.stock.products;
    const usedUp = milk?.entries.find(({ entry }) => entry.id === 101);
    if (milk !== undefined && usedUp !== undefined) {
      milk.entries.splice(milk.entries.indexOf(usedUp), 1);
      state.closed.set(101, { of: milk, entry: usedUp });
    }
    expect((await post<Problem>(OPENINGS, { stockEntryId: 101, locationId: 99 }, true)).body.code).toBe('STOCK_ENTRY_CLOSED');
    expect(await violations(OPENINGS, { stockEntryId: 103, amount: 1, unit: '4', locationId: 99 }, true)).toEqual(['locationId UNKNOWN_ID', 'unit CONVERSION_NOT_FOUND']);
    state.lacking = { 2: ['consumeLocation'] };
    expect(await violations(OPENINGS, { stockEntryId: 103, move: true }, true)).toEqual(['locationId REQUIRED']);
    expect(await violations(OPENINGS, { stockEntryId: 103, move: false, locationId: 1, amount: 5 }, true)).toEqual(['locationId INVALID', 'unit REQUIRED']);
    expect((await post<Problem>(OPENINGS, { stockEntryId: 103, amount: 2000, unit: '1' }, true)).body)
      .toMatchObject({ code: 'STOCK_AMOUNT_EXCEEDED',
        shortages: [{ field: 'amount', available: { amount: 1250 }, missing: { amount: 750 } }],
        errors: [{ field: 'amount' }] });
  });

  it('FM-BK-10: the entry may stay at a location that is inactive by now; whether a key is needed is said', async () => {
    const entry = state.stock.products[1]?.entries.find((stocked) => stocked.entry.id === 103)?.entry;
    Object.assign(entry ?? {}, { location: { id: 4, name: 'Cellar' } });
    expect(await opening({ stockEntryId: 103, locationId: 4 })).toMatchObject({ parts: [{ location: { id: 4 } }] });
    expect(await violations(OPENINGS, { stockEntryId: 101, locationId: 4 }, true)).toEqual(['locationId REFERENCE_INACTIVE']);
    const needsKey = async () => (await post<DivisionResponse>(OPENINGS, { stockEntryId: 103 }, true)).body.preview?.keyRequired;
    expect(await needsKey()).toBe(false);
    state.types = state.types.map((type) => (type.bookingType === 'OPEN' ? { ...type, required: true } : type));
    expect(await needsKey()).toBe(true);
  });

  it('FM-BK-3: a reversal joins the parts again, and closes a whole entry again', async () => {
    const before = (state.stock.products[1]?.entries ?? []).map(({ entry }) => ({ ...structuredClone(entry), version: expect.any(Number) as unknown }));
    for (const request of [{ stockEntryId: 103, amount: 250, unit: '1' }, { stockEntryId: 103, locationId: 1 }]) {
      const { transaction } = (await post<DivisionResponse>(OPENINGS, request)).body;
      expect(state.stock.products[1]?.entries.some(({ entry }) => entry.opened)).toBe(true);
      expect((await post(reversalOf(transaction?.id ?? 0), {})).status).toBe(200);
      expect(state.stock.products[1]?.entries).toMatchObject(before.map((entry) => ({ entry })));
    }
  });
});
