import { beforeEach, describe, expect, it } from 'vitest';
import { FakeServer } from '@/test/fakeServer';
import { GROUP_ORDER_PATH, household, installStoresServer, STORES_PATH, type StoresState } from './storesServer';

/** The test server refuses what the backend refuses, in the same order: else a page test proves too little. */
describe('the test server of stores and product groups (FM-L-2, FM-L-3, FM-L-4)', () => {
  const store = { name: 'Baker', color: '#112233', active: true };
  let server: FakeServer;
  let state: StoresState;

  async function send(method: string, path: string, body?: unknown): Promise<[number, ...string[]]> {
    const request = new Request(`http://localhost:3000${path}`, { method,
      ...(body === undefined ? {} : { body: JSON.stringify(body) }) });
    const response = await server.handlerFor(method, path.split('?')[0]!)(request);
    const { code, errors = [] } = (response.status === 204 ? {} : await response.json()) as {
      code?: string; errors?: { field: string; code: string }[];
    };
    return [response.status, ...(errors.length > 0 ? errors.map((error) => `${error.field} ${error.code}`)
      : [code ?? ''])];
  }
  const order = (...entries: [number, number?][]) =>
    ({ productGroups: entries.map(([id, version]) => ({ id, version })) });

  beforeEach(() => {
    server = new FakeServer();
    state = installStoresServer(server, household());
  });

  it('FM-L-2, FM-L-4: a store needs a colour and a receipt text on one line of at most 100 characters', async () => {
    expect(await send('POST', STORES_PATH, { ...store, color: 'red' })).toEqual([400, 'color PATTERN']);
    expect(await send('POST', STORES_PATH, { ...store, receiptText: 'a\nb' }))
      .toEqual([400, 'receiptText TEXT_NOT_SINGLE_LINE']);
    expect(await send('POST', STORES_PATH, { ...store, receiptText: 'x'.repeat(101) }))
      .toEqual([400, 'receiptText TEXT_TOO_LONG']);
  });

  it('W10.3, FM-L-3: the default order needs the version of every group', async () => {
    expect(await send('PUT', GROUP_ORDER_PATH, order([1, 0], [2], [3, 0], [4, 0])))
      .toEqual([400, 'productGroups[1].version NOT_NULL']);
    expect((await send('PUT', GROUP_ORDER_PATH, order([2, 0], [1, 0], [3, 0], [4, 0])))[0]).toBe(200);
    expect(state.groups.map(({ version, sortOrder }) => [version, sortOrder])).toEqual([[1, 2], [1, 1], [0, 3], [0, 4]]);
  });

  it('W10.3, FM-L-3: the order of a store has versions of its places; a group not placed yet has none', async () => {
    const path = `${GROUP_ORDER_PATH}?storeId=1`;
    expect(await send('PUT', `${GROUP_ORDER_PATH}?storeId=999`, order([1]))).toEqual([404, 'NOT_FOUND']);
    expect(await send('PUT', path, order([1, 0], [1, 0]))).toEqual([400, 'productGroups DUPLICATE']);
    expect(await send('PUT', path, order([3, 0], [1, 0], [2, 0]))).toEqual([409, 'ORDER_MISMATCH']);
    expect(await send('PUT', path, order([3, 0], [1, 0], [2, 0], [4, 0]))).toEqual([409, 'CONCURRENT_MODIFICATION']);
    expect((await send('PUT', path, order([3, 0], [1, 0], [4], [2, 0])))[0]).toBe(200);
    expect(state.orders[1]?.map(({ id, version }) => [id, version])).toEqual([[3, 0], [1, 0], [4, 0], [2, 1]]);
    expect(await send('DELETE', GROUP_ORDER_PATH)).toEqual([400, 'storeId REQUIRED']);
    expect(await send('DELETE', path)).toEqual([204, '']);
    expect(await send('DELETE', path)).toEqual([204, '']); // nothing left to delete is fine
    expect(state.orders[1]).toBeUndefined();
  });
});
