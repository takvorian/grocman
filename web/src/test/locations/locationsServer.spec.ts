import { beforeEach, describe, expect, it } from 'vitest';
import { FakeServer } from '@/test/fakeServer';
import { CONTAINER_TYPES_PATH, household, installLocationsServer, LOCATIONS_PATH, type LocationsState } from './locationsServer';

/** The test server refuses what the backend refuses, in the same order: else a page test proves too little. */
describe('the test server of locations and container types (FM-L-1, FM-CT-1)', () => {
  const jar = { name: 'Tube', tareWeight: 10, active: true };
  let server: FakeServer;
  let state: LocationsState;

  async function send(method: string, path: string, body?: unknown): Promise<[number, ...string[]]> {
    const request = new Request(`http://localhost:3000${path}`, { method,
      ...(body === undefined ? {} : { body: JSON.stringify(body) }) });
    const response = await server.handlerFor(method, path)(request);
    const { code, errors = [] } = await response.json() as {
      code?: string; errors?: { field: string; code: string }[];
    };
    return [response.status, ...(errors.length > 0 ? errors.map((error) => `${error.field} ${error.code}`)
      : [code ?? ''])];
  }

  beforeEach(() => {
    server = new FakeServer();
    state = installLocationsServer(server, household());
  });

  it('FM-CT-1: a capacity is complete, positive and of a known unit; the empty weight is not negative', async () => {
    expect(await send('POST', CONTAINER_TYPES_PATH, { ...jar, capacityAmount: 1 }))
      .toEqual([400, 'capacityUnitId CAPACITY_INCOMPLETE']);
    expect(await send('POST', CONTAINER_TYPES_PATH, { ...jar, capacityUnitId: 1 }))
      .toEqual([400, 'capacityAmount CAPACITY_INCOMPLETE']);
    expect(await send('POST', CONTAINER_TYPES_PATH, { ...jar, capacityAmount: 1, capacityUnitId: 999 }))
      .toEqual([400, 'capacityUnitId UNIT_UNKNOWN']);
    expect(await send('POST', CONTAINER_TYPES_PATH, { ...jar, tareWeight: -1, capacityAmount: 0 }))
      .toEqual([400, 'tareWeight POSITIVE_OR_ZERO', 'capacityAmount POSITIVE']);
  });

  it('W08.1: the order names every record once, with its version; only moved records get a new one', async () => {
    const order = (...entries: [number, number][]) => ({ locations: entries.map(([id, version]) => ({ id, version })) });
    const path = `${LOCATIONS_PATH}/order`;
    expect(await send('PUT', path, order([1, 0], [1, 0]))).toEqual([400, 'locations DUPLICATE']);
    expect(await send('PUT', path, order([1, 0], [2, 0]))).toEqual([409, 'ORDER_MISMATCH']);
    expect(await send('PUT', path, order([1, 0], [2, 5], [3, 0], [4, 0]))).toEqual([409, 'CONCURRENT_MODIFICATION']);
    expect((await send('PUT', path, order([1, 0], [3, 0], [2, 0], [4, 0])))[0]).toBe(200);
    expect(state.locations.map(({ version, sortOrder }) => [version, sortOrder])).toEqual([[0, 1], [1, 3], [1, 2], [0, 4]]);
  });

  it('W08.1: saving an unchanged record keeps its version, a change raises it (as Hibernate writes only changes)', async () => {
    const same = { name: 'Fridge', type: 'COOLING', description: 'Kitchen', active: true, version: 0 };
    expect((await send('PUT', `${LOCATIONS_PATH}/1`, same))[0]).toBe(200);
    expect(state.locations[0]?.version).toBe(0);
    expect((await send('PUT', `${LOCATIONS_PATH}/1`, { ...same, description: undefined }))[0]).toBe(200);
    expect(state.locations[0]).toMatchObject({ version: 1, description: undefined });
  });

  it('W08.3: version, then record, then its version, then its use', async () => {
    const change = { name: 'Pantry', type: 'NORMAL', active: true };
    expect(await send('PUT', `${LOCATIONS_PATH}/999`, change)).toEqual([400, 'version REQUIRED']);
    expect((await send('PUT', `${LOCATIONS_PATH}/999`, { ...change, version: 0 }))[0]).toBe(404);
    expect(await send('PUT', `${LOCATIONS_PATH}/3`, { ...change, name: 'FRIDGE', version: 4 }))
      .toEqual([409, 'CONCURRENT_MODIFICATION']);
    expect(await send('PUT', `${LOCATIONS_PATH}/3`, { ...change, name: 'FRIDGE', version: 0 }))
      .toEqual([409, 'name NAME_NOT_UNIQUE']);
  });
});
