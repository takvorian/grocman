import { beforeEach, describe, expect, it } from 'vitest';
import { FakeServer } from '@/test/fakeServer';
import { household, installServicesServer, SERVICES_PATH, type ServicesState } from './servicesServer';

/** The test server refuses what the backend refuses, in the same order: else a page test proves too little. */
describe('the test server of the barcode services (FM-BC-6, W23.3)', () => {
  const service = { name: 'Mine', active: true, timeoutSeconds: 3, address: 'https://api.example.org/{barcode}',
    paths: [{ lookupField: 'NAME', path: '$.name' }] };
  const CODE = '4006381333931';
  let server: FakeServer;
  let state: ServicesState;

  async function send(method: string, path: string, body: unknown): Promise<[number, ...string[]]> {
    const response = await server.handlerFor(method, path)(new Request(`http://localhost:3000${path}`,
      { method, body: JSON.stringify(body) }));
    const { code, errors = [] } = await response.json() as { code?: string; errors?: { field: string; code: string }[] };
    return [response.status, ...(errors.length > 0 ? errors.map((error) => `${error.field} ${error.code}`)
      : code === undefined ? [] : [code])];
  }
  const create = (changes: object) => send('POST', SERVICES_PATH, { ...service, ...changes });
  const test = (barcode?: string, id = 3) => send('POST', `${SERVICES_PATH}/${id}/test`, { barcode });

  beforeEach(() => {
    server = new FakeServer();
    state = installServicesServer(server, household());
  });

  it('FM-BC-6: lengths and numbers of entries are checked before their content', async () => {
    const headers = (count: number) => Array.from({ length: count }, (_, index) => ({ name: `X-${index}`, value: 'v' }));
    expect(await create({ headers: headers(10) })).toEqual([201]);
    expect(await create({ headers: headers(11), address: 'x' })).toEqual([400, 'headers SIZE']);
    expect(await create({ headers: [{ name: 'x'.repeat(101), value: 'v'.repeat(4097) }] }))
      .toEqual([400, 'headers[0].name SIZE', 'headers[0].value SIZE']);
    expect(await create({ key: 'k'.repeat(4097) })).toEqual([400, 'key SIZE']);
    expect(await create({ paths: Array.from({ length: 21 }, () => ({ lookupField: 'NAME', path: '$.n' })) }))
      .toEqual([400, 'paths SIZE']);
    expect(await create({ paths: [{ lookupField: 'NAME', path: `$.${'n'.repeat(299)}` }] }))
      .toEqual([400, 'paths[0].path SIZE']);
  });

  it('FM-BC-6: a taken name is said before the rules between the fields, a version before both', async () => {
    expect(await create({ name: 'OPEN food facts', address: 'x' })).toEqual([409, 'name NAME_NOT_UNIQUE']);
    const update = (changes: object) => send('PUT', `${SERVICES_PATH}/3`, { ...service, ...changes });
    expect(await update({})).toEqual([400, 'version REQUIRED']);
    expect(await update({ version: 6, name: 'Open Food Facts' })).toEqual([409, 'CONCURRENT_MODIFICATION']);
    expect(await update({ version: 7 })).toEqual([200]);
    expect(state.services[2]?.version).toBe(8);
  });

  it('W23.3, FM-BC-4: the barcode of a test: its length, what no barcode can be, what is not looked up', async () => {
    expect(await test()).toEqual([400, 'barcode NOT_NULL']);
    expect(await test('1'.repeat(201))).toEqual([400, 'barcode SIZE']);
    expect(await test('1'.repeat(200))).toEqual([400, 'barcode BARCODE_INVALID']);
    expect(await test('  ')).toEqual([400, 'barcode REQUIRED']);
    expect(await test('12/3')).toEqual([400, 'barcode BARCODE_INVALID']);
    expect(await test('grocman:p:1')).toEqual([400, 'barcode BARCODE_IS_LABEL']);
    expect(await test('4006381333932', 99)).toEqual([400, 'barcode BARCODE_NOT_SEARCHABLE']);
    expect(await test(CODE, 99)).toEqual([404, 'NOT_FOUND']);
    expect(await test(` ${CODE} `)).toEqual([200]);
  });
});
