import { describe, expect, it } from 'vitest';
import type { JournalTotalsResponse, PageResponseJournalRowResponse } from '@/api';
import { withPermissions, FakeServer, TEST_ORIGIN } from '@/test/fakeServer';
import { household, installProductsServer } from '@/test/products/productsServer';
import { REVERSER } from './journalPages';
import {
  EXPORT_PATH, installJournalServer, JOURNAL_PATH, journalHousehold, reversalPath, TOTALS_PATH, transactionPath,
} from './journalServer';

/** The stand-in answers like the backend: StockJournalImpl, JournalPart, JournalListFilter, ReversalService and their tests. */
function start(permissions = REVERSER) {
  const server = new FakeServer();
  server.user = withPermissions(...permissions);
  installProductsServer(server, household());
  const state = installJournalServer(server, journalHousehold());
  const get = async (path: string, query = ''): Promise<Response> =>
    server.handlerFor('GET', path)(new Request(`${TEST_ORIGIN}${path}?${query}`));
  const ids = async (query = ''): Promise<number[]> =>
    ((await (await get(JOURNAL_PATH, query)).json()) as PageResponseJournalRowResponse).content.map(({ id }) => id);
  const post = async (id: number, body: object, key?: string): Promise<Response> => server.handlerFor('POST', reversalPath(id))(
    new Request(`${TEST_ORIGIN}${reversalPath(id)}`, { method: 'POST', body: JSON.stringify(body),
      headers: key === undefined ? {} : { 'Idempotency-Key': key } }));
  return { server, state, get, ids, post };
}
const codeOf = async (response: Response): Promise<unknown> => {
  const { code, errors } = await response.json() as { code: string; errors?: { field: string; code: string }[] };
  return [response.status, errors?.map((error) => `${error.field}: ${error.code}`).join() ?? code];
};

const KEY = '11111111-2222-4333-8444-555555555555';
const OTHER_KEY = '11111111-2222-4333-8444-666666666666';

describe('the journal of the test server (FM-BK-18)', () => {
  it.each([
    ['', [12, 11, 10, 9, 8, 7, 6, 5, 4, 3, 2, 1]],
    ['sort=occurredAt,desc', [12, 10, 11, 9, 8, 7, 5, 6, 3, 4, 2, 1]], // Paging: the id last, ascending
    ['sort=type,asc&sort=id,desc&source=WEB', [2, 6, 5, 1, 9, 7, 11, 10, 4, 3]], ['sort=id&productId=1', [1, 2, 12]],
    ['sort=amount,asc', [6, 3, 2, 10, 12, 7, 8, 9, 11, 4, 5, 1]],
    ['from=2026-12-22T23:30:00Z&before=2026-12-24T11:00:00Z', [4, 3, 2]], // from is in, before is out
    ['from=2026-12-27T07:15:30.123456Z&before=2026-12-27T07:15:30.124Z', [12]],
    ['from=2026-12-27T07:15:30.123457Z', []],
    ['type=SPOIL&type=PURCHASE', [7, 1]], ['type=SPOIL,PURCHASE', [7, 1]],
    ['locationId=3&type=TRANSFER', [4, 3]], // before or after
    ['productId=1&userId=2', [2]], ['keyId=32', [7]], ['source=ANDROID', [12]],
    ['transactionId=503', [4, 3]], ['transactionId=4711', []], ['transactionId=503&type=PURCHASE', []], // JournalIT
    ['reversed=true', [7]], ['reversal=true', [9]], ['reversed=false&reversal=false&productId=3', [6, 5]],
  ])('FM-BK-18: "%s" leaves the rows %j', async (query, expected) => {
    expect(await start().ids(query)).toEqual(expected);
  });

  it.each([
    ['userId=', 'userId: INVALID'], ['userId=1&userId=2', 'userId: INVALID'], ['source=PHONE', 'source: INVALID'],
    ['type=SPOIL,', 'type: INVALID'], ['transactionId=x', 'transactionId: INVALID'],
    ['stockEntryId=5', 'stockEntryId: INVALID'], // not a parameter of the journal
    ['sort=user,asc', 'sort: NOT_SORTABLE'], ['sort=type,asc&sort=note,desc', 'sort: NOT_SORTABLE'],
    ['from=2026-12-24T00:00:00Z&before=2026-12-23T00:00:00Z', 'before: PERIOD_REVERSED'],
  ])('FM-BK-18: "%s" is refused', async (query, refusal) => {
    expect(await codeOf(await start().get(JOURNAL_PATH, query))).toEqual([400, refusal]);
  });

  it('FM-BK-18: the sums count receipts, consumption, spoilage and corrections, never what is reversed or only moved', async () => {
    const { get } = start();
    const sums = await (await get(TOTALS_PATH)).json() as JournalTotalsResponse;
    const read = ({ amounts, value, rowsWithoutPrice }: JournalTotalsResponse['receipts']) =>
      [amounts.map(({ amount, unit }) => `${amount} ${unit.abbreviation}`), value, rowsWithoutPrice];
    expect([sums.receipts, sums.consumption, sums.spoilage, sums.corrections.increase, sums.corrections.decrease].map(read)).toEqual([
      [['1000 ml'], 1.19, 0], [['300 ml'], 0.24, 1], [[], 0, 0], [['20 g'], 0, 1], [[], 0, 0]]);
    expect((await get(TOTALS_PATH, 'sort=type,asc')).status).toBe(400);
  });

  it('W21.1: the export has every row in the order asked for, at most so many', async () => {
    const { get, state } = start();
    expect(await (await get(EXPORT_PATH, 'type=MERGE&sort=amount,asc')).text()).toBe('6;MERGE\r\n5;MERGE\r\n');
    state.maxExportRows = 3;
    expect(await codeOf(await get(EXPORT_PATH))).toEqual([422, 'JOURNAL_EXPORT_TOO_LARGE']);
  });

  it('FM-IMP-3: what an import booked is not reversible, whatever else is the matter with it', async () => {
    const { get, state, post } = start();
    for (const source of ['IMPORT', 'IMPORT_STOCK'] as const) {
      state.transactions.filter(({ id }) => id === 507 || id === 509).forEach((transaction) => {
        transaction.source = source;
      });
      const rows = (await (await get(JOURNAL_PATH)).json() as PageResponseJournalRowResponse).content;
      expect(rows.filter(({ reversible }) => reversible).map(({ transactionId }) => transactionId)).not.toContain(509);
      expect(await codeOf(await post(509, {}, KEY))).toEqual([422, 'REVERSAL_IMPORTED']);
      expect(await codeOf(await post(507, {}, KEY))).toEqual([422, 'REVERSAL_IMPORTED']);
    }
  });

  it('FM-BK-3: what can be reversed, and why not: key, reversal, already reversed, blocked by later bookings, in this order', async () => {
    const { get, state, post } = start();
    const rows = (await (await get(JOURNAL_PATH)).json() as PageResponseJournalRowResponse).content;
    expect(rows.filter(({ reversible }) => reversible).map(({ transactionId }) => transactionId)).toEqual([509, 508, 508, 506, 504, 504]);
    expect(rows.find(({ id }) => id === 7)?.reversedAt).toBe('2026-12-25T10:00:00Z');
    expect(await codeOf(await post(507, {}))).toEqual([400, 'Idempotency-Key: REQUIRED']);
    expect(await codeOf(await post(1, { keyId: 5 }, KEY))).toEqual([404, 'NOT_FOUND']);
    expect(await codeOf(await post(507, { keyId: 5 }, KEY))).toEqual([400, 'keyId: UNKNOWN_ID']);
    expect(await codeOf(await post(507, {}, KEY))).toEqual([422, 'REVERSAL_NOT_REVERSIBLE']);
    expect(await codeOf(await post(505, {}, KEY))).toEqual([409, 'ALREADY_REVERSED']);
    const blocked = await post(501, {}, KEY);
    expect((await blocked.clone().json() as { blockedBy: { id: number }[] }).blockedBy.map(({ id }) => id)).toEqual([502, 509]);
    expect(await codeOf(blocked)).toEqual([422, 'REVERSAL_BLOCKED']);
    state.reversal.required = true;
    expect(await codeOf(await post(509, {}, KEY))).toEqual([400, 'keyId: REQUIRED']);
  });

  it('FM-BK-3, FM-BK-6: a reversal frees what it blocked, and the same request is answered again with the same', async () => {
    const { get, state, post } = start();
    const first = await (await post(509, { note: 'x' }, KEY)).json() as { transaction: { id: number } };
    expect(await (await post(509, { note: 'x' }, KEY)).json()).toEqual(first);
    expect(state.transactions).toHaveLength(10);
    expect(await codeOf(await post(509, { note: 'y' }, KEY))).toEqual([409, 'IDEMPOTENCY_KEY_REUSED']);
    expect((await get(transactionPath(first.transaction.id))).status).toBe(200);
    expect((await post(502, {}, OTHER_KEY)).status).toBe(200);
  });

  it('FM-BK-6: the form of note and Idempotency-Key is checked first, and an inactive key is told from an unknown one', async () => {
    const { post } = start();
    expect(await codeOf(await post(509, {}, 'a'))).toEqual([400, 'Idempotency-Key: INVALID']);
    expect(await codeOf(await post(509, {}, ' '))).toEqual([400, 'Idempotency-Key: REQUIRED']);
    expect(await codeOf(await post(1, { note: 'x'.repeat(501) }))).toEqual([400, 'note: SIZE']);
    expect(await codeOf(await post(509, { keyId: 96 }, KEY))).toEqual([400, 'keyId: REFERENCE_INACTIVE']);
    const first = await (await post(509, { note: 'x'.repeat(500) }, KEY)).json() as unknown;
    expect(await (await post(509, { note: 'x'.repeat(500) }, KEY.toUpperCase())).json()).toEqual(first);
  });

  it('W21.2: a part taken out names what it was taken from, a purchase nothing; what left the stock has a negative value', async () => {
    const rows = (await (await start().get(JOURNAL_PATH)).json() as PageResponseJournalRowResponse).content;
    const rowOf = (id: number) => rows.find((row) => row.id === id)?.booking;
    expect(rowOf(4)).toMatchObject({ entryCreated: true, dueDateOld: '2027-01-17', chillFromOld: '2027-01-10', openedOld: false });
    expect(rowOf(11)).toMatchObject({ entryCreated: true, stateFrom: { name: 'thawed' }, stateTo: { name: 'cooked' } });
    expect(rowOf(4)?.amountOld).toBeUndefined();
    expect([rowOf(1)?.openedOld, rowOf(1)?.locationFrom]).toEqual([undefined, undefined]);
    expect(rowOf(2)?.value).toBe(-0.24);
  });

  it('FM-BK-18: the units of the sums are in the order of their names as they are written (JournalService)', async () => {
    const { get, state } = start();
    Object.assign(state.transactions[3]?.rows[0] ?? {}, { unit: { id: 77, name: 'Zest', abbreviation: 'zt', decimals: 0 } });
    Object.assign(state.transactions[3] ?? {}, { type: 'CONSUME' });
    const sums = await (await get(TOTALS_PATH)).json() as JournalTotalsResponse;
    expect(sums.consumption.amounts.map(({ unit }) => unit.name)).toEqual(['Zest', 'g', 'ml']); // capitals first
  });

  it('Q-SEC-7: the stock or the journal opens it; reversing, products and locations have permissions of their own', async () => {
    for (const permission of ['STOCK_READ', 'JOURNAL_READ'] as const) {
      const { get, post } = start([permission]);
      expect((await get(JOURNAL_PATH)).status).toBe(200);
      for (const path of ['/api/v1/locations', '/api/v1/products', '/api/v1/products/1']) {
        expect((await get(path)).status).toBe(permission === 'STOCK_READ' ? 200 : 403); // D63
      }
      expect((await post(509, {}, KEY)).status).toBe(403);
    }
    expect((await start(['SHOPPING_READ']).get(TOTALS_PATH)).status).toBe(403);
  });
});
