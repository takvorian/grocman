import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { CorrectionLineRequest, CorrectionResponse, DivisionResponse, Problem, SplitRequest, StockEntryResponse, TransferLineRequest } from '@/api';
import { newIdempotencyKey } from '@/shared/booking/idempotency';
import { FakeServer } from '@/test/fakeServer';
import { household, installLabelsServer } from '@/test/labels/labelsServer';
import { completeProducts } from '@/test/products/productsServer';
import { stockHousehold } from '@/test/stock/stockServer';
import { bookingHousehold, entriesOf, installBookingServer, reversalOf, type BookingState } from './bookingServer';
import { CORRECTIONS, entryPath, installEntryServer, SPLITS, TRANSFERS } from './entryServer';
import { installStockInServer } from './stockInServer';

/** The stand-in answers like the backend (TransferService, SplitService, CorrectionPlanner, StockEntryDetails), or tests prove nothing. */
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
  installEntryServer(server, state);
  return () => vi.useRealTimers();
});

async function send<T>(method: string, path: string, body?: object, headers: Record<string, string> = {}): Promise<{ status: number; body: T }> {
  const answer = await server.fetch(new Request(`http://localhost${path}`, { method, headers: { ...headers, 'Content-Type': 'application/json' },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }) }));
  return { status: answer.status, body: await answer.json() as T };
}
const book = <T>(path: string, body: object) => send<T>('POST', path, body, { 'Idempotency-Key': newIdempotencyKey() });
const preview = <T>(path: string, body: object) => send<T>('POST', `${path}?preview=true`, body);
const refused = async (path: string, body: object, isPreview = false) => {
  const answer = await (isPreview ? preview<Problem>(path, body) : book<Problem>(path, body));
  return [answer.status, ...(answer.body.errors ?? []).map(({ field, code }) => `${field} ${code}`)];
};
const entry = (id: number) => entriesOf(state).find((one) => one.id === id) as StockEntryResponse;
const transfer = (line: TransferLineRequest, more: object = {}) => ({ lines: [line], ...more });
const correction = (line: CorrectionLineRequest) => ({ keyId: 85, lines: [line] });
const moved = async (line: TransferLineRequest, more: object = {}) =>
  (await preview<DivisionResponse>(TRANSFERS, transfer(line, more))).body.preview?.lines[0];

describe('the test server of transfers (FM-BK-11, FM-BK-12, D57)', () => {
  it('FM-BK-12: the due date follows the freezer, on the way in and out; useDefaults=false keeps that of the entry', async () => {
    state.details[2] = { ...state.details[2], dueDaysAfterFreezing: 90, dueDaysAfterThawing: 2 };
    expect((await moved({ stockEntryId: 104, locationId: 2 }))?.parts[0]).toMatchObject({ newEntry: false, freezing: true, frozenOn: '2026-12-26',
      dueDateOld: '2027-01-02', dueDate: '2027-03-26', location: { id: 2 }, locationFrom: { id: 1 } });
    expect((await moved({ stockEntryId: 104, locationId: 2 }, { useDefaults: false }))?.parts[0]).toMatchObject({ dueDate: '2027-01-02' });
    entry(104).location = { id: 2, name: 'Freezer' };
    expect((await moved({ stockEntryId: 104, locationId: 1 }))?.parts[0]).toMatchObject({ thawing: true, dueDate: '2026-12-28' });
  });

  it('FM-BK-11: a part becomes an entry of its own without external reference; its reversal joins them', async () => {
    entry(101).externalRef = 'jar-1';
    const { body } = await book<DivisionResponse>(TRANSFERS, transfer({ stockEntryId: 101, amount: 400, unit: '3', locationId: 3 }));
    expect(body.transaction?.rows.map(({ stockEntryId, amount, amountNew, entryCreated }) => [stockEntryId, amount, amountNew, entryCreated]))
      .toEqual([[101, -400, 600, false], [201, 400, 400, true]]);
    expect(entry(101)).toMatchObject({ version: 4, externalRef: 'jar-1', stockAmount: { amount: 600 }, location: { id: 1 } });
    expect(entry(201)).toMatchObject({ version: 0, location: { id: 3 }, dueDate: '2026-12-20', value: 0.476 });
    expect(entry(201)).not.toHaveProperty('externalRef');
    await book(reversalOf(501), {});
    expect(entry(101)).toMatchObject({ stockAmount: { amount: 1000 }, version: 5 });
    expect(entriesOf(state)).toHaveLength(7);
  });

  // TransfersIT.changedEntry_isNamedByItsVersion
  it('D72: a stale version goes before every 400, in the preview too; without a version nothing is claimed', async () => {
    const lines = [{ stockEntryId: 103, version: 3, locationId: 99 }, { stockEntryId: 101, version: 2, locationId: 3 }];
    expect(await refused(TRANSFERS, { lines })).toEqual([409, 'lines[1].version CONCURRENT_MODIFICATION']);
    expect(await refused(TRANSFERS, { lines }, true)).toEqual([409, 'lines[1].version CONCURRENT_MODIFICATION']);
    expect((await book(TRANSFERS, transfer({ stockEntryId: 101, locationId: 3 }))).status).toBe(200);
    await book(CORRECTIONS, correction({ stockEntryId: 102, version: 3, amount: 0, unit: '3' }));
    expect(await refused(TRANSFERS, transfer({ stockEntryId: 102, version: 1, locationId: 3 }))).toEqual([422, 'lines[0].stockEntryId STOCK_ENTRY_CLOSED']);
  });

  // TransfersIT.chillFrom_canBeGivenOrLeftEmpty, fieldsThatCannotBeLeftEmpty_areNamed
  it('FM-CH-1, D57: "chill from" can be given or left empty, nothing else; the price per unit of the part is said', async () => {
    const chillOf = async (more: Partial<TransferLineRequest>) => (await moved({ stockEntryId: 105, locationId: 1, ...more }))?.parts[0]?.chillFrom;
    expect(await chillOf({})).toBe('2026-12-26');
    expect(await chillOf({ chillFrom: '2027-01-05' })).toBe('2027-01-05');
    expect(await chillOf({ leaveEmpty: ['CHILL_FROM'] })).toBeUndefined();
    expect(await refused(TRANSFERS, transfer({ stockEntryId: 105, locationId: 1, chillFrom: '2027-01-05', leaveEmpty: ['CHILL_FROM', 'DUE_DATE'] }), true))
      .toEqual([400, 'lines[0].leaveEmpty[0] NOT_APPLICABLE', 'lines[0].leaveEmpty[1] NOT_APPLICABLE']);
    expect(await moved({ stockEntryId: 101, locationId: 3, amount: 400, unit: '3' })).toMatchObject({ parts: [{ value: 0.476, pricePerUnit: 0.0012 }], rest: { pricePerUnit: 0.0012 } });
  });

  it('D57: closed entries first, then every 400 together, then what is not there; a preview does not ask for the confirmation', async () => {
    await book(CORRECTIONS, correction({ stockEntryId: 102, version: 3, amount: 0, unit: '3' }));
    expect(await refused(TRANSFERS, { lines: [{ stockEntryId: 102, locationId: 9 }], keyId: 1 })).toEqual([422, 'lines[0].stockEntryId STOCK_ENTRY_CLOSED']);
    expect(await refused(TRANSFERS, { keyId: 1, lines: [{ stockEntryId: 101, locationId: 1 }, { stockEntryId: 103, locationId: 4, amount: 1 },
      { stockEntryId: 999, locationId: 9 }, { stockEntryId: 105, locationId: 9, amount: 1, unit: 'xx' }] })).toEqual([400, 'keyId UNKNOWN_ID',
      'lines[2].stockEntryId UNKNOWN_ID', 'lines[0].locationId SAME_LOCATION', 'lines[1].locationId REFERENCE_INACTIVE',
      'lines[3].locationId UNKNOWN_ID', 'lines[1].unit REQUIRED', 'lines[3].unit UNIT_UNKNOWN']);
    state.details[2] = { ...state.details[2], freezable: false, neverExpires: true };
    const frozen = transfer({ stockEntryId: 104, locationId: 2, dueDate: '2027-05-01' });
    expect(await refused(TRANSFERS, frozen)).toEqual([400, 'lines[0].dueDate NEVER_EXPIRES', 'lines[0].confirmNotFreezable NOT_FREEZABLE']);
    expect(await refused(TRANSFERS, frozen, true)).toEqual([400, 'lines[0].dueDate NEVER_EXPIRES']);
    expect((await moved({ stockEntryId: 104, locationId: 2 }))?.parts[0]?.notFreezable).toBe(true);
    const { status, body } = await book<Problem>(TRANSFERS, transfer({ stockEntryId: 101, locationId: 2, amount: 3, unit: '4' }));
    expect([status, body.code, body.shortages]).toEqual([422, 'STOCK_AMOUNT_EXCEEDED', [{ field: 'lines[0].amount', available: { amount: 1000, unit: expect.anything() as unknown },
      requested: { amount: 3000, unit: expect.anything() as unknown }, missing: { amount: 2000, unit: expect.anything() as unknown },
      availableAsEntered: { amount: 1, unit: expect.objectContaining({ id: 4 }) as unknown } }]]);
  });
});

describe('the test server of splits (FM-BK-13, D57)', () => {
  const split = (parts: SplitRequest['parts'], more: Partial<SplitRequest> = {}): SplitRequest => ({ stockEntryId: 101, parts, ...more });

  it('FM-BK-13: parts inherit everything; an opened one gets what opening gives; a container type brings its tare', async () => {
    Object.assign(entry(101), { containerType: { id: 1, name: 'Clip jar 1 l' }, tareWeight: 340, dueDate: '2027-01-20' });
    const { body } = await preview<DivisionResponse>(SPLITS, split([{ amount: 100, unit: '3' },
      { amount: 200, unit: '3', opened: true, locationId: 3, container: { containerTypeId: 2 } }, { amount: 50, unit: '3', container: {} }]));
    const [line] = body.preview?.lines ?? [];
    expect(line?.parts[0]).toMatchObject({ newEntry: true, opened: false, location: { id: 1 }, containerType: { id: 1 }, tareWeight: 340, dueDate: '2027-01-20' });
    expect(line?.parts[1]).toMatchObject({ opened: true, openedOn: '2026-12-26', location: { id: 3 }, containerType: { id: 2 }, tareWeight: 240.5, dueDate: '2026-12-29' });
    expect(line?.parts[2]).not.toHaveProperty('containerType');
    expect(line?.rest).toMatchObject({ newEntry: false, stockAmount: { amount: 650 }, opened: false });
  });

  it('FM-BK-13: books the parts beside the rest, and the reversal joins them', async () => {
    await book(SPLITS, split([{ amount: 100, unit: '3' }, { amount: 0.2, unit: '4', locationId: 2 }]));
    expect(entriesOf(state).filter(({ product }) => product.id === 1).map(({ id, stockAmount }) => [id, stockAmount.amount]))
      .toEqual([[101, 700], [102, 500], [201, 100], [202, 200]]);
    await book(reversalOf(501), {});
    expect(entry(101).stockAmount.amount).toBe(1000);
  });

  // SplitsIT.changedEntry_isNamedByItsVersion
  it('D72: a stale version goes before every 400', async () => {
    expect(await refused(SPLITS, split([{ amount: 1, unit: '3', locationId: 9 }], { version: 2 }))).toEqual([409, 'version CONCURRENT_MODIFICATION']);
    expect((await book(SPLITS, split([{ amount: 1, unit: '3' }], { version: 3 }))).status).toBe(200);
  });

  // SplitsIT.dates_canBeGivenOrLeftEmpty
  it('FM-CH-1, D57: parts and rest have dates of their own, or none', async () => {
    const unit = '3';
    const { body } = await preview<DivisionResponse>(SPLITS, split([{ amount: 1, unit, opened: true, leaveEmpty: ['DUE_DATE'] },
      { amount: 1, unit, leaveEmpty: ['DUE_DATE'], chillFrom: '2026-12-28' }, { amount: 1, unit, dueDate: '2027-02-01', leaveEmpty: ['CHILL_FROM'] }],
    { rest: { dueDate: '2027-01-10' } }));
    const [line] = body.preview?.lines ?? [];
    expect([...line?.parts ?? [], line?.rest].map((part) => [part?.dueDate, part?.chillFrom]))
      .toEqual([[undefined, undefined], [undefined, '2026-12-28'], ['2027-02-01', undefined], ['2027-01-10', '2027-01-08']]);
    expect(await refused(SPLITS, split([{ amount: 1, unit, leaveEmpty: ['CONTAINER_TYPE'] }], { rest: { dueDate: '2027-01-10', leaveEmpty: ['DUE_DATE'] } })))
      .toEqual([400, 'parts[0].leaveEmpty[0] NOT_APPLICABLE', 'rest.leaveEmpty[0] NOT_APPLICABLE']);
  });

  it('D57: what is not there is named at its part; parts that add up to everything leave nothing', async () => {
    const unit = '3';
    expect(await refused(SPLITS, split([{ amount: 700, unit }, { amount: 700, unit }]))).toEqual([422, 'parts[1].amount STOCK_AMOUNT_EXCEEDED']);
    expect(await refused(SPLITS, split([{ amount: 1, unit, locationId: 4, container: { containerTypeId: 4 } }], { rest: { locationId: 9 } })))
      .toEqual([400, 'parts[0].locationId REFERENCE_INACTIVE', 'parts[0].container.containerTypeId REFERENCE_INACTIVE', 'rest.locationId UNKNOWN_ID']);
    const { status, body } = await book<Problem>(SPLITS, split([{ amount: 400, unit }, { amount: 600, unit }]));
    expect([status, body.code, body.errors]).toEqual([422, 'SPLIT_NOTHING_LEFT', undefined]);
  });
});

describe('the test server of corrections (FM-BK-16, D59)', () => {
  it('D59: previews the entry before and after, and the difference in the unit entered; 0 closes the entry', async () => {
    const lineOf = async (line: CorrectionLineRequest) => (await preview<CorrectionResponse>(CORRECTIONS, correction(line))).body.preview?.lines[0];
    expect(await lineOf({ stockEntryId: 101, version: 3, amount: 0.8, unit: '4' })).toMatchObject({ difference: -200, enteredDifference: -0.2,
      enteredUnit: { id: 4 }, before: { stockAmount: { amount: 1000 } }, after: { stockAmount: { amount: 800 } }, warnings: [] });
    expect(await lineOf({ stockEntryId: 101, version: 3, amount: 0, unit: '3' })).toMatchObject({ difference: -1000, warnings: ['CLOSES_ENTRY'] });
  });

  it('D59: "chill from" follows the due date only with days before it, unless it is given or cleared', async () => {
    const chillAfter = async (line: Partial<CorrectionLineRequest>, id = 101) => (await preview<CorrectionResponse>(CORRECTIONS,
      correction({ stockEntryId: id, version: 3, ...line }))).body.preview?.lines[0]?.after.chillFrom;
    expect(await chillAfter({ dueDate: '2027-01-10' })).toBe('2027-01-08');
    expect(await chillAfter({ dueDate: '2027-01-10', chillFrom: '2027-01-01' })).toBe('2027-01-01');
    expect(await chillAfter({ dueDate: '2027-01-10', clearChillFrom: true })).toBeUndefined();
    expect(await chillAfter({ clearDueDate: true }, 104)).toBe('2026-12-20');
  });

  it('D59: the shape first, then every 400, then the version; the preview refuses the same but the key', async () => {
    expect(await refused(CORRECTIONS, { lines: [{ stockEntryId: 101, amount: 1, dueDate: '2027-01-01', clearDueDate: true }] })).toEqual([400,
      'lines[0].version REQUIRED', 'lines[0].unit REQUIRED', 'lines[0].clearDueDate NOT_APPLICABLE']);
    expect(await refused(CORRECTIONS, { lines: [{ stockEntryId: 101, version: 3, amount: 1, unit: '4' }] })).toEqual([400, 'keyId REQUIRED', 'lines[0].amount NOTHING_CHANGED']);
    expect(await refused(CORRECTIONS, { lines: [{ stockEntryId: 101, version: 3, amount: 1, unit: '4' }] }, true)).toEqual([400, 'lines[0].amount NOTHING_CHANGED']);
    expect(await refused(CORRECTIONS, correction({ stockEntryId: 101, version: 2, amount: 1, unit: '3' }))).toEqual([409, 'lines[0].version CONCURRENT_MODIFICATION']);
  });

  it('D59: closes and changes entries; GET knows a closed one; the reversal restores amount and dates', async () => {
    await book(CORRECTIONS, correction({ stockEntryId: 104, version: 3, amount: 0, unit: '1', clearChillFrom: true }));
    expect((await send<StockEntryResponse>('GET', entryPath(104))).body).toMatchObject({ version: 4, stockAmount: { amount: 0 }, closedAt: expect.any(String) as unknown });
    expect(await refused(CORRECTIONS, correction({ stockEntryId: 104, version: 4 }))).toEqual([422, 'lines[0].stockEntryId STOCK_ENTRY_CLOSED']);
    await book(reversalOf(501), {});
    expect(entry(104)).toMatchObject({ stockAmount: { amount: 250 }, chillFrom: '2026-12-20' });
    expect((await send('GET', entryPath(999))).status).toBe(404);
  });
});

describe('the test server of the details of an entry (FM-CT-2)', () => {
  const patch = async (body: object, version = 3) => {
    const answer = await send<StockEntryResponse & Problem>('PATCH', entryPath(101), body, { 'If-Match': `"${version}"` });
    return answer.status === 200 ? answer.body : [answer.status, answer.body.code, ...(answer.body.errors ?? []).map(({ field, code }) => `${field} ${code}`)];
  };

  it('FM-CT-2: a container type sets its tare unless one is sent; without a type the tare stays', async () => {
    expect(await patch({ containerTypeId: 1 })).toMatchObject({ containerType: { id: 1 }, tareWeight: 345, version: 4 });
    expect(await patch({ containerTypeId: 2, tareWeight: 250 }, 4)).toMatchObject({ containerType: { id: 2 }, tareWeight: 250, version: 5 });
    const withoutType = await patch({ containerTypeId: null }, 5);
    expect(withoutType).toMatchObject({ tareWeight: 250, version: 6 });
    expect(withoutType).not.toHaveProperty('containerType');
    expect(await patch({ tareWeight: null, note: 'left shelf' }, 6)).toMatchObject({ note: 'left shelf', version: 7 });
    expect(await patch({ note: 'left shelf' }, 7)).toMatchObject({ version: 7 }); // nothing changed
  });

  it('API-C-6, FM-CT-1: the version, then the container type, which must be active', async () => {
    expect(await patch({ containerTypeId: 4 }, 2)).toEqual([409, 'CONCURRENT_MODIFICATION']);
    expect(await patch({ containerTypeId: 4 })).toEqual([400, 'VALIDATION_FAILED', 'containerTypeId REFERENCE_INACTIVE']);
    expect(await patch({ containerTypeId: 9 })).toEqual([400, 'VALIDATION_FAILED', 'containerTypeId UNKNOWN_ID']);
    expect(await patch({ note: 'x'.repeat(501) })).toEqual([400, 'VALIDATION_FAILED', 'note SIZE']);
  });
});
