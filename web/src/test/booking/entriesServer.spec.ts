import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { Problem, StockEntriesPatchRequest, StockEntriesPatchResponse, StockEntryResponse } from '@/api';
import { newIdempotencyKey } from '@/shared/booking/idempotency';
import { FakeServer } from '@/test/fakeServer';
import { household, installLabelsServer } from '@/test/labels/labelsServer';
import { completeProducts } from '@/test/products/productsServer';
import { stockHousehold } from '@/test/stock/stockServer';
import { bookingHousehold, ENTRIES, entriesOf, installBookingServer, reversalOf, useUp, type BookingState } from './bookingServer';
import { installEntriesServer } from './entriesServer';
import { installEntryServer } from './entryServer';
import { installStockInServer } from './stockInServer';

/** The stand-in answers like the backend (`StockEntryTableIT`), or tests prove nothing. */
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
  installEntriesServer(server, state);
  state.details[2] = { ...state.details[2], freezable: true, neverExpires: false, dueDaysAfterFreezing: 90, chillMode: 'DAYS_BEFORE_DUE', chillDays: 2 };
  return () => vi.useRealTimers();
});

type Edit = StockEntriesPatchRequest['entries'][number];
async function send<T>(method: string, path: string, body?: object, headers: Record<string, string> = {}): Promise<{ status: number; body: T }> {
  const answer = await server.fetch(new Request(`http://localhost${path}`, { method, headers: { ...headers, 'Content-Type': 'application/json' },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }) }));
  return { status: answer.status, body: await answer.json() as T };
}
const patch = <T = StockEntriesPatchResponse>(body: object, key = newIdempotencyKey()) => send<T>('PATCH', ENTRIES, body, { 'Idempotency-Key': key });
const preview = <T = StockEntriesPatchResponse>(body: object) => send<T>('PATCH', `${ENTRIES}?preview=true`, body);
const codes = ({ status, body }: { status: number; body: Problem }) => [status, ...(body.errors ?? []).map(({ field, code }) => `${field} ${code}`)];
/** Both refuse alike. */
const refused = async (body: object) => {
  const answer = codes(await patch<Problem>(body));
  expect(codes(await preview<Problem>(body))).toEqual(answer);
  return answer;
};
const entry = (id: number) => entriesOf(state).find((one) => one.id === id) as StockEntryResponse;
const edit = (stockEntryId: number, changes: Partial<Edit> = {}): Edit => ({ stockEntryId, version: 3, ...changes });
const table = (...entries: Edit[]) => ({ entries, correctionKeyId: 85 });

/** Saves; the preview promised the very result and changed nothing. */
async function save(body: object): Promise<StockEntriesPatchResponse> {
  const before = structuredClone(entriesOf(state));
  const promised = (await preview(body)).body;
  expect(entriesOf(state)).toEqual(before);
  const { status, body: saved } = await patch(body);
  expect(status).toBe(200);
  expect([promised.entries, promised.transactions]).toEqual([[], []]);
  saved.entries.forEach((after, index) => {
    const { location, dueDate, chillFrom, frozenOn, containerType, tareWeight, note } = after;
    expect(promised.preview?.entries[index]).toMatchObject(JSON.parse(JSON.stringify({ stockEntryId: after.id, location, dueDate, chillFrom, frozenOn,
      containerType, tareWeight, note })) as object);
  });
  expect(saved.transactions.map(({ type }) => type)).toEqual([...(promised.preview?.transfer === undefined ? [] : ['TRANSFER']),
    ...(promised.preview?.correction === undefined ? [] : ['INVENTORY'])]);
  return saved;
}

describe('the test server of many stock entries (W06.6)', () => {
  it('W06.6, FM-BK-4, FM-BK-11, FM-BK-16, FM-CT-2: one transaction per booking type, details in none', async () => {
    const saved = await save({ ...table(edit(101, { containerTypeId: 1, note: ' blue lid ' }), edit(103, { locationId: 1 }),
      edit(104, { dueDate: '2027-02-01' })), note: 'spring cleaning' });
    expect(saved.transactions).toMatchObject([
      { type: 'TRANSFER', note: 'spring cleaning', rows: [{ stockEntryId: 103, amount: 0, locationFrom: { id: 3 }, locationTo: { id: 1 } }] },
      { type: 'INVENTORY', key: { id: 85 }, rows: [{ stockEntryId: 104, amount: 0 }] }]);
    expect(saved.transactions[0]).not.toHaveProperty('key');
    expect(saved.entries).toMatchObject([{ note: 'blue lid', tareWeight: 345, version: 4 }, { location: { id: 1 }, version: 4 },
      { dueDate: '2027-02-01', chillFrom: '2027-01-30', version: 4 }]);
  });

  it('W06.6, FM-CT-2: details alone book nothing; without a type the tare stays; what does not change keeps its version', async () => {
    expect((await save(table(edit(101, { containerTypeId: 1, tareWeight: 301 })))).transactions).toEqual([]);
    expect(entry(101)).toMatchObject({ containerType: { id: 1 }, tareWeight: 301 });
    await save(table(edit(101, { version: 4, containerTypeId: null })));
    expect(entry(101)).toMatchObject({ tareWeight: 301, version: 5 });
    expect(entry(101)).not.toHaveProperty('containerType');
    await save(table(edit(101, { version: 5 })));
    expect(entry(101).version).toBe(5);
  });

  it('W06.6, FM-BK-12, FM-CH-1: the freezer proposes a date, the one typed wins; useDefaults=false keeps it', async () => {
    const freezing = async (changes: Partial<Edit>, more: object = {}) =>
      (await preview({ ...table(edit(104, { locationId: 2, ...changes })), ...more })).body.preview?.entries[0];
    expect(await freezing({})).toMatchObject({ transferred: true, corrected: false, freezing: true, dueDateOld: '2027-01-02', dueDate: '2027-03-26',
      chillFrom: '2027-03-24', frozenOn: '2026-12-26', notFreezable: false });
    expect(await freezing({ dueDate: '2027-05-05' })).toMatchObject({ corrected: false, dueDate: '2027-05-05', chillFrom: '2027-05-03' });
    expect(await freezing({}, { useDefaults: false })).toMatchObject({ corrected: false, dueDate: '2027-01-02' });
  });

  it('W06.6, FM-BK-11, FM-BK-16: what a transfer cannot say follows as a correction, with the result typed', async () => {
    const saved = await save(table(edit(104, { locationId: 2, dueDate: null }), edit(103, { locationId: 2, chillFrom: '2027-01-01' })));
    expect(saved.transactions.map(({ rows }) => rows.length)).toEqual([2, 2]);
    expect(saved.entries[0]).not.toHaveProperty('dueDate');
    expect(saved.entries[0]).not.toHaveProperty('chillFrom');
    expect(saved.entries[1]).toMatchObject({ dueDate: '2027-03-26', chillFrom: '2027-01-01', frozenOn: '2026-12-26' });
    const asProposed = (await preview(table(edit(105, { locationId: 1, chillFrom: '2026-12-26' })))).body.preview;
    expect(asProposed?.entries[0]).toMatchObject({ transferred: true, corrected: false });
  });

  it('W06.6, FM-BK-3, FM-CT-2: reversed backwards one after the other; what is no booking stays', async () => {
    const before = structuredClone(entry(104));
    await save(table(edit(104, { locationId: 2, dueDate: null, containerTypeId: 1, note: 'jar' })));
    const reverse = (id: number) => send<Problem>('POST', reversalOf(id), {}, { 'Idempotency-Key': newIdempotencyKey() });
    expect((await reverse(501)).body).toMatchObject({ code: 'REVERSAL_BLOCKED', blockedBy: [{ id: 502, type: 'INVENTORY' }] });
    expect((await reverse(502)).status).toBe(200);
    expect(entry(104)).toMatchObject({ location: { id: 2 }, dueDate: '2027-03-26' });
    expect((await reverse(501)).status).toBe(200);
    expect(entry(104)).toEqual({ ...before, containerType: { id: 1, name: 'Clip jar 1 l' }, tareWeight: 345, note: 'jar',
      version: entry(104).version });
  });

  it('W06.6, FM-BK-1: every violated rule at its field, together', async () => {
    state.details[1] = { ...state.details[1], neverExpires: true };
    expect(await refused({ ...table(edit(101, { note: 'x' }), edit(101, { note: 'y' }), edit(999), edit(103, { locationId: 4 }),
      edit(104, { locationId: 99, containerTypeId: 4 }), edit(105, { locationId: 3 }), edit(102, { dueDate: '2027-01-01' }),
      edit(106, { dueDate: '2027-02-03' })), correctionKeyId: 1, transferKeyId: 85, occurredAt: '2999-01-01T00:00:00Z' })).toEqual([400,
      'entries[1].stockEntryId DUPLICATE', 'entries[2].stockEntryId UNKNOWN_ID', 'entries[3].locationId REFERENCE_INACTIVE',
      'entries[4].containerTypeId REFERENCE_INACTIVE', 'entries[4].locationId UNKNOWN_ID', 'entries[5].locationId SAME_LOCATION',
      'entries[6].dueDate NEVER_EXPIRES', 'entries[7].dueDate NOTHING_CHANGED', 'occurredAt DATE_IN_FUTURE', 'transferKeyId UNKNOWN_ID',
      'correctionKeyId UNKNOWN_ID']);
    expect(await refused(table(edit(105, { chillFrom: '2026-12-26' })))).toEqual([400, 'entries[0].chillFrom NOTHING_CHANGED']);
  });

  it('W06.6, API-C-3: the form of the single values comes first, whatever the entries are like', async () => {
    expect(await refused({ entries: [{ stockEntryId: 1, version: 0, tareWeight: -1, locationId: null, note: 'n'.repeat(501) },
      { stockEntryId: 1, tareWeight: 0.00001 }] })).toEqual([400, 'entries[0].locationId NOT_NULL', 'entries[0].tareWeight POSITIVE_OR_ZERO',
      'entries[0].note SIZE', 'entries[1].version NOT_NULL', 'entries[1].tareWeight AMOUNT']);
    expect(await refused({ entries: [] })).toEqual([400, 'entries NOT_EMPTY']);
    expect(await refused({ entries: Array.from({ length: 501 }, () => edit(1)) })).toEqual([400, 'entries SIZE']);
  });

  it('W06.6, FM-S-2, API-C-6: used up before changed, changed before everything else', async () => {
    useUp(state, 102);
    entry(101).version = 4;
    expect(await refused(table(edit(103, { locationId: 99 }), edit(101, { note: 'x' }), edit(102, { note: 'x' }))))
      .toEqual([422, 'entries[2].stockEntryId STOCK_ENTRY_CLOSED']);
    expect(await refused(table(edit(103, { locationId: 99 }), edit(101, { note: 'x' }))))
      .toEqual([409, 'entries[1].version CONCURRENT_MODIFICATION']);
  });

  it('W06.6, FM-BK-12, FM-BK-4: the preview shows a missing key and confirmation, the request is refused without them', async () => {
    state.details[2] = { ...state.details[2], freezable: false };
    const body = { entries: [edit(104, { locationId: 2, chillFrom: '2026-04-01' })] };
    expect((await preview(body)).body.preview).toMatchObject({ transfer: { keyRequired: false }, correction: { keyRequired: true },
      entries: [{ notFreezable: true, transferred: true, corrected: true }] });
    expect(codes(await patch<Problem>(body))).toEqual([400, 'entries[0].confirmNotFreezable NOT_FREEZABLE', 'correctionKeyId REQUIRED']);
    expect((await save(table(edit(104, { locationId: 2, chillFrom: '2026-04-01', confirmNotFreezable: true })))).transactions).toHaveLength(2);
  });

  it('W06.6, FM-BK-4: a key for a booking that does not take place is not looked at', async () => {
    expect((await save({ entries: [edit(101, { note: 'x' })], correctionKeyId: 1, transferKeyId: 1 })).transactions).toEqual([]);
  });

  it('FM-BK-6: the same request changes once, another one with its key is refused, none without a key', async () => {
    const [key, body] = [newIdempotencyKey(), table(edit(104, { dueDate: '2027-02-01', note: 'first' }))];
    const first = (await patch(body, key)).body;
    expect((await patch(body, key)).body).toEqual(first);
    expect(state.transactions).toHaveLength(1);
    expect((await patch<Problem>(table(edit(104, { note: 'first' })), key)).body.code).toBe('IDEMPOTENCY_KEY_REUSED');
    expect(codes(await send<Problem>('PATCH', ENTRIES, body))).toEqual([400, 'Idempotency-Key REQUIRED']);
  });
});

describe('the test server of the list of stock entries (W06.6)', () => {
  const ids = async (query: string): Promise<number[]> =>
    (await send<{ content: { id: number }[] }>('GET', `${ENTRIES}?${query}`)).body.content.map(({ id }) => id);

  it('W06.6: by due date, those without one last, also backwards; paged', async () => {
    expect(await ids('')).toEqual([101, 102, 104, 105, 106, 107, 103]);
    expect(await ids('sort=dueDate,desc')).toEqual([107, 106, 105, 104, 102, 101, 103]);
    expect(await ids('sort=product,asc&size=2&page=1')).toEqual([103, 104]);
    expect((await send('GET', `${ENTRIES}?sort=note,asc`)).status).toBe(400);
  });

  it('W06.6: by product, location, state, container, opened and due date; closed ones only when asked for', async () => {
    entry(103).containerType = { id: 1, name: 'Clip jar 1 l' };
    useUp(state, 107);
    expect(await ids('locationId=3')).toEqual([105, 103]);
    expect(await ids('productId=2')).toEqual([104, 103]);
    expect(await ids('stateId=1')).toEqual([104]);
    expect(await ids('containerTypeId=1')).toEqual([103]);
    expect(await ids('opened=true')).toEqual([102]);
    expect(await ids('dueFrom=2027-01-02&dueTo=2027-02-01')).toEqual([104, 105]);
    expect(await ids('open=false')).toEqual([107]);
    expect(codes(await send<Problem>('GET', `${ENTRIES}?dueFrom=2027-01-02&dueTo=2027-01-01`))).toEqual([400, 'dueTo PERIOD_REVERSED']);
  });
});
