import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { MergeRequest, MergeResponse, Problem, StateChangeLineRequest, StateChangeResponse, StockEntryResponse } from '@/api';
import { newIdempotencyKey } from '@/shared/booking/idempotency';
import { FakeServer } from '@/test/fakeServer';
import { household, installLabelsServer } from '@/test/labels/labelsServer';
import { completeProducts } from '@/test/products/productsServer';
import { transition } from '@/test/states/transitionsServer';
import { stockHousehold } from '@/test/stock/stockServer';
import { bookingHousehold, entriesOf, installBookingServer, reversalOf, useUp, type BookingState } from './bookingServer';
import { installMergeServer, MERGES } from './mergeServer';
import { installStateChangeServer, STATE_CHANGES, type StateChangesState } from './stateChangeServer';

/** The stand-ins answer like the backend (MergeService, EntryMerge, StateChangeService, StateChange), or the tests of the dialogs prove nothing. */
let server: FakeServer;
let state: BookingState;
let changes: StateChangesState;
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], now: new Date('2026-12-26T12:00:00Z') });
  server = new FakeServer();
  const labels = household();
  labels.products.products.push(completeProducts()[0]);
  installLabelsServer(server, labels);
  state = installBookingServer(server, bookingHousehold(stockHousehold()));
  installMergeServer(server, state);
  changes = installStateChangeServer(server, state);
  return () => vi.useRealTimers();
});

async function send<T>(path: string, body: object, headers: Record<string, string> = {}): Promise<{ status: number; body: T }> {
  const answer = await server.fetch(new Request(`http://localhost${path}`, { method: 'POST', headers: { ...headers, 'Content-Type': 'application/json' }, body: JSON.stringify(body) }));
  return { status: answer.status, body: await answer.json() as T };
}
const book = <T>(path: string, body: object) => send<T>(path, body, { 'Idempotency-Key': newIdempotencyKey() });
const refused = async (path: string, body: object, isPreview = false) => {
  const { status, body: { code, errors = [] } } = await (isPreview ? send<Problem>(`${path}?preview=true`, body) : book<Problem>(path, body));
  return [status, code, ...errors.map((error) => `${error.field} ${error.code}`)];
};
const entry = (id: number) => entriesOf(state).find((one) => one.id === id) as StockEntryResponse;
const merge = (ids: readonly number[], more: Partial<MergeRequest> = {}): MergeRequest => ({ entries: ids.map((stockEntryId) => ({ stockEntryId, version: 3 })), ...more });
const mixture = async (body: MergeRequest) => (await send<MergeResponse>(`${MERGES}?preview=true`, body)).body.preview;
const lines = (line: StateChangeLineRequest, more: object = {}) => ({ lines: [line], ...more });
const changed = async (line: StateChangeLineRequest, more: object = {}) =>
  (await send<StateChangeResponse>(`${STATE_CHANGES}?preview=true`, lines(line, more))).body.preview?.lines[0];

describe('the test server of merges (FM-BK-14, FM-CT-4, D61)', () => {
  it('FM-BK-14: proposes the largest entry as target and the earliest dates; opened if one is; what they disagree on is left out', async () => {
    expect(await mixture(merge([102, 101]))).toMatchObject({ targetEntryId: 101, dueDateEarliest: '2026-12-20', dueDateLatest: '2026-12-29',
      result: { stockAmount: { amount: 1500 }, dueDate: '2026-12-20', purchasedOn: '2026-12-14', opened: true, openedOn: '2026-12-26', value: 1.79, priceMissing: false } });
    expect((await mixture(merge([102, 101])))?.result).not.toHaveProperty('store');
    expect((await mixture(merge([101, 102], { dueDateRule: 'LATEST', targetEntryId: 102 })))).toMatchObject({ targetEntryId: 102, result: { dueDate: '2026-12-29' } });
  });

  it('D61 (e): a share without a price leaves the mixture without; without any price nothing is missing', async () => {
    delete entry(102).value;
    const result = (await mixture(merge([101, 102])))?.result;
    expect(result).toMatchObject({ priceMissing: true });
    expect(result).not.toHaveProperty('value');
    delete entry(101).value;
    expect((await mixture(merge([101, 102])))?.result.priceMissing).toBe(false);
  });

  it('FM-CT-4: container, tare and note are those of the target; the others are used up, and the reversal restores all of it', async () => {
    Object.assign(entry(101), { note: 'left', tareWeight: 420 });
    Object.assign(entry(102), { note: 'right', externalRef: 'jar' });
    const { body } = await book<MergeResponse>(MERGES, merge([101, 102]));
    expect(body.transaction?.rows.map(({ stockEntryId, amount, amountNew }) => [stockEntryId, amount, amountNew])).toEqual([[101, 500, 1500], [102, -500, 0]]);
    expect(entry(101)).toMatchObject({ version: 4, note: 'left', tareWeight: 420, stockAmount: { amount: 1500 }, value: 1.79 });
    expect(entry(102)).toBeUndefined();
    await book(reversalOf(501), {});
    expect(entry(101)).toMatchObject({ stockAmount: { amount: 1000 }, store: { name: 'ALDI' }, dueDate: '2026-12-20' });
    expect(entry(102)).toMatchObject({ stockAmount: { amount: 500 }, externalRef: 'jar' });
  });

  it('D61: refuses closed entries, then stale versions, then entries that do not belong together, then every 400', async () => {
    const all = merge([101, 102, 104, 105], { targetEntryId: 9, locationId: 99 });
    entry(102).version = 5;
    useUp(state, 105);
    expect(await refused(MERGES, all)).toEqual([422, 'STOCK_ENTRY_CLOSED', 'entries[3].stockEntryId STOCK_ENTRY_CLOSED']);
    all.entries.pop();
    expect(await refused(MERGES, all, true)).toEqual([409, 'CONCURRENT_MODIFICATION', 'entries[1].version CONCURRENT_MODIFICATION']);
    entry(102).version = 3;
    expect(await refused(MERGES, all)).toEqual([422, 'MERGE_NOT_POSSIBLE', 'entries[2].stockEntryId MERGE_PRODUCT_DIFFERS']);
    all.entries.pop();
    expect(await refused(MERGES, { ...all, dueDate: '2027-01-01', dueDateRule: 'LATEST' })).toEqual([400, 'VALIDATION_FAILED', 'targetEntryId MERGE_TARGET_UNKNOWN',
      'locationId UNKNOWN_ID', 'dueDate INVALID']);
    expect(await refused(MERGES, merge([103, 104]))).toEqual([422, 'MERGE_NOT_POSSIBLE', 'entries[1].stockEntryId MERGE_STATE_DIFFERS']);
  });

  // MergesIT.chillFrom_canBeGivenOrLeftEmpty
  it('FM-CH-1, D61: "chill from" can be given or left empty, nothing else', async () => {
    expect((await mixture(merge([105, 106])))?.result.chillFrom).toBe('2026-12-26');
    expect((await mixture(merge([105, 106], { chillFrom: '2027-01-05' })))?.result.chillFrom).toBe('2027-01-05');
    expect((await mixture(merge([105, 106], { leaveEmpty: ['CHILL_FROM'] })))?.result).not.toHaveProperty('chillFrom');
    expect(await refused(MERGES, merge([105, 106], { chillFrom: '2027-01-05', leaveEmpty: ['DUE_DATE', 'CHILL_FROM'] })))
      .toEqual([400, 'VALIDATION_FAILED', 'leaveEmpty[0] NOT_APPLICABLE', 'leaveEmpty[1] NOT_APPLICABLE']);
  });

  // MergesIT.opened_canBeChosenWhereNothingIsOpened, openedShare_opensTheMixture
  it('FM-BK-14, D61: a mixture can be opened by the merge; an opened share opens it whatever is asked for', async () => {
    state.details[3] = { ...state.details[3], dueDaysAfterOpen: 3 };
    expect((await mixture(merge([105, 106], { opened: true })))?.result).toMatchObject({ opened: true, openedOn: '2026-12-26', dueDate: '2026-12-29' });
    expect((await mixture(merge([105, 106], { opened: false })))?.result).toMatchObject({ opened: false });
    expect(await refused(MERGES, merge([101, 102], { opened: false }), true)).toEqual([400, 'VALIDATION_FAILED', 'opened MERGE_HAS_OPENED']);
  });

  it('FM-BK-12: a freezer needs the confirmation, which a preview does not ask for', async () => {
    state.details[1] = { ...state.details[1], freezable: false };
    expect((await mixture(merge([101, 102], { locationId: 2 })))?.result).toMatchObject({ freezing: true, notFreezable: true, frozenOn: '2026-12-26' });
    expect(await refused(MERGES, merge([101, 102], { locationId: 2 }))).toEqual([400, 'VALIDATION_FAILED', 'confirmNotFreezable NOT_FREEZABLE']);
  });
});

describe('amounts and prices that cannot be stored (D61)', () => {
  it('D61: a mixture too large is refused at the entries', async () => {
    entry(101).stockAmount.amount = 99_999_999_999;
    expect(await refused(MERGES, merge([101, 102]), true)).toEqual([400, 'VALIDATION_FAILED', 'entries RESULT_AMOUNT_OUT_OF_RANGE']);
  });

  it('D61: a result of 0 or too large, and a price per unit too large, are refused at the result', async () => {
    const of = (amount: number) => refused(STATE_CHANGES, lines({ stockEntryId: 101, actionId: 1, resultAmount: { amount, unit: '3' } }), true);
    expect(await of(100_000_000_000)).toEqual([400, 'VALIDATION_FAILED', 'lines[0].resultAmount RESULT_AMOUNT_OUT_OF_RANGE']);
    expect(await refused(STATE_CHANGES, lines({ stockEntryId: 101, actionId: 1, amount: 0.0000001, unit: '3' }), true)).toEqual([400, 'VALIDATION_FAILED', 'lines[0].resultAmount RESULT_AMOUNT_OUT_OF_RANGE']);
    entry(101).value = 99_999_999_999;
    expect(await of(0.0001)).toEqual([400, 'VALIDATION_FAILED', 'lines[0].resultAmount PRICE_OUT_OF_RANGE']);
  });
});

describe('the test server of state changes (FM-BK-15, FM-ST-3, FM-ST-4, D61)', () => {
  it('FM-ST-4: amount by the yield factor, date and location by the transition, the value stays, nothing is opened', async () => {
    entry(101).opened = true;
    expect(await changed({ stockEntryId: 101, actionId: 1 })).toMatchObject({ dueMode: 'REPLACE', stateTo: { name: 'cooked' }, takenAmount: { amount: 1000 },
      result: { stockAmount: { amount: 950 }, dueDate: '2026-12-29', location: { id: 2 }, value: 1.19, opened: false, newEntry: false } });
    expect(await changed({ stockEntryId: 101, actionId: 1, amount: 400, unit: '3', resultAmount: { amount: 300, unit: '3' } }, { useDefaults: false }))
      .toMatchObject({ result: { stockAmount: { amount: 300 }, dueDate: '2026-12-20', location: { id: 1 }, value: 0.476, newEntry: true }, rest: { stockAmount: { amount: 600 } } });
  });

  it('FM-BK-15: a part becomes an entry in the new state, and the reversal joins them again', async () => {
    const { body } = await book<StateChangeResponse>(STATE_CHANGES, lines({ stockEntryId: 101, actionId: 1, amount: 400, unit: '3' }));
    expect(body.transaction?.rows.map(({ stockEntryId, amount, amountNew }) => [stockEntryId, amount, amountNew])).toEqual([[101, -400, 600], [201, 380, 380]]);
    expect(entry(101)).toMatchObject({ stockAmount: { amount: 600 }, value: 0.714 });
    expect(entry(201)).toMatchObject({ state: { name: 'cooked' }, value: 0.476 });
    await book(reversalOf(501), {});
    expect(entry(101)).toMatchObject({ stockAmount: { amount: 1000 }, value: 1.19 });
    expect(entry(201)).toBeUndefined();
  });

  it('FM-ST-3, D61: refuses closed entries, then actions without a transition, then every 400, then missing stock', async () => {
    useUp(state, 102);
    expect(await refused(STATE_CHANGES, lines({ stockEntryId: 102, actionId: 2 }))).toEqual([422, 'STOCK_ENTRY_CLOSED', 'lines[0].stockEntryId STOCK_ENTRY_CLOSED']);
    expect(await refused(STATE_CHANGES, lines({ stockEntryId: 101, actionId: 2, locationId: 99 }), true))
      .toEqual([422, 'STATE_CHANGE_NOT_POSSIBLE', 'lines[0].actionId STATE_CHANGE_NOT_POSSIBLE']);
    changes.transitions.push(transition(40, 1, 3, 4), transition(41, 1, 4, 1));
    expect(await refused(STATE_CHANGES, lines({ stockEntryId: 101, actionId: 3, locationId: 99 })))
      .toEqual([400, 'VALIDATION_FAILED', 'lines[0].actionId TARGET_STATE_INACTIVE', 'lines[0].locationId UNKNOWN_ID']);
    expect(await refused(STATE_CHANGES, lines({ stockEntryId: 101, actionId: 4 }))).toEqual([400, 'VALIDATION_FAILED', 'lines[0].actionId REFERENCE_INACTIVE']);
    expect(await refused(STATE_CHANGES, lines({ stockEntryId: 101, actionId: 1, amount: 0.0001, unit: '3', resultAmount: { amount: 1, unit: '1' } })))
      .toEqual([400, 'VALIDATION_FAILED', 'lines[0].resultAmount.unit CONVERSION_NOT_FOUND']);
    expect(await refused(STATE_CHANGES, lines({ stockEntryId: 101, actionId: 1, amount: 2000, unit: '3' }), true))
      .toEqual([422, 'STOCK_AMOUNT_EXCEEDED', 'lines[0].amount STOCK_AMOUNT_EXCEEDED']);
  });

  // StateChangesIT.changedEntry_isNamedByItsVersion
  it('D72: a stale version goes before an action that is not possible', async () => {
    expect(await refused(STATE_CHANGES, lines({ stockEntryId: 101, version: 2, actionId: 2 }), true))
      .toEqual([409, 'CONCURRENT_MODIFICATION', 'lines[0].version CONCURRENT_MODIFICATION']);
  });

  // StateChangesIT.chillFrom_canBeGivenOrLeftEmpty, preview_showsPriceAndValueOfResultAndRest
  it('FM-CH-1, FM-ST-4: "chill from" follows the due date, can be given or left empty; the price per unit of the result is said', async () => {
    const chillOf = async (more: Partial<StateChangeLineRequest>) => (await changed({ stockEntryId: 101, actionId: 1, ...more }))?.result.chillFrom;
    expect(await chillOf({})).toBe('2026-12-27');
    expect(await chillOf({ chillFrom: '2026-12-28' })).toBe('2026-12-28');
    expect(await chillOf({ leaveEmpty: ['CHILL_FROM'] })).toBeUndefined();
    expect(await refused(STATE_CHANGES, lines({ stockEntryId: 101, actionId: 1, leaveEmpty: ['DUE_DATE'] })))
      .toEqual([400, 'VALIDATION_FAILED', 'lines[0].leaveEmpty[0] NOT_APPLICABLE']);
    expect(await changed({ stockEntryId: 101, actionId: 1 })).toMatchObject({ priceMissing: false, result: { value: 1.19, pricePerUnit: 0.0013 } });
    delete entry(101).value;
    expect(await changed({ stockEntryId: 101, actionId: 1 })).toMatchObject({ priceMissing: true });
  });

  it('D61 (m): a product that never expires takes a date only where the transition has days of its own', async () => {
    state.details[3] = { neverExpires: true };
    expect(await refused(STATE_CHANGES, lines({ stockEntryId: 105, actionId: 1, dueDate: '2027-03-01' }))).toEqual([400, 'VALIDATION_FAILED', 'lines[0].dueDate NEVER_EXPIRES']);
    Object.assign(changes.transitions[2] ?? {}, { dueMode: 'REPLACE', dueDays: 2 });
    expect((await changed({ stockEntryId: 105, actionId: 1 }))?.result.dueDate).toBe('2026-12-28');
  });
});
