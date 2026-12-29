import { beforeEach, describe, expect, it } from 'vitest';
import type { ContainerTypeUpdateRequest, Permission, StockEntryResponse } from '@/api';
import { FakeServer } from '@/test/fakeServer';
import { MILLILITRE, stockedEntry } from '@/test/stock/stockServer';
import { installContainerTares, tareUsePath } from './containerTares';
import { CONTAINER_TYPES_PATH, household, installLocationsServer, type LocationsState } from './locationsServer';

/** The stand-in answers like the backend (`ContainerTaresIT`), or tests prove nothing. */
let server: FakeServer;
let state: LocationsState;
let entries: StockEntryResponse[];
const permissions: Permission[] = [];
const JAR = { id: 1, name: 'Clip jar 1 l' };
const inJar = (id: number, more: Partial<StockEntryResponse>): StockEntryResponse =>
  stockedEntry(id, { id: 1, name: 'Milk' }, 'Fridge', { amount: 1, unit: MILLILITRE }, { containerType: JAR, ...more }).entry;

beforeEach(() => {
  server = new FakeServer();
  state = installLocationsServer(server, household());
  // like the type, typed alike, of its own, none, of another type
  entries = [inJar(1, { tareWeight: 345 }), inJar(2, { tareWeight: 345 }), inJar(3, { tareWeight: 350 }), inJar(4, {}),
    inJar(5, { tareWeight: 345, containerType: { id: 2, name: 'Screw jar' } })];
  permissions.splice(0, permissions.length, 'MASTERDATA_READ', 'MASTERDATA_WRITE', 'STOCK_BOOK');
  installContainerTares(server, state, { entries: () => entries, permissions });
});

const ask = (method: string, path: string, body?: object): Promise<Response> =>
  server.fetch(new Request(`http://localhost${path}`, { method, ...(body === undefined ? {} : { body: JSON.stringify(body) }) }));
const use = async (): Promise<unknown> => (await ask('GET', tareUsePath(1))).json();
const change = async (more: Partial<ContainerTypeUpdateRequest>): Promise<[number, string | undefined]> => {
  const { version } = state.containerTypes[0] as { version: number };
  const answer = await ask('PUT', `${CONTAINER_TYPES_PATH}/1`, { name: 'Clip jar 1 l', tareWeight: 345, active: true, version, ...more });
  return [answer.status, answer.ok ? undefined : (await answer.json() as { code: string }).code];
};
const tares = (): (number | undefined)[] => entries.map(({ tareWeight }) => tareWeight);

describe('the test server of tares (W08.4, FM-CT-1, FM-CT-2)', () => {
  it('W08.4, FM-CT-2: only entries of this type with the tare of the type follow; the numbers say so before', async () => {
    expect(await use()).toEqual({ following: 2, ownTare: 2 });
    expect(await change({ tareWeight: 360, stockEntriesFollow: true })).toEqual([200, undefined]);
    expect(tares()).toEqual([360, 360, 350, undefined, 345]);
    expect(entries.map(({ version }) => version)).toEqual([4, 4, 3, 3, 3]);
    expect(await use()).toEqual({ following: 2, ownTare: 2 });
    expect((await ask('GET', tareUsePath(99))).status).toBe(404);
  });

  it('W08.4, FM-CT-1: without following, or with the same tare, the entries stay; left out once, an entry has a tare of its own', async () => {
    await change({ stockEntriesFollow: true, note: 'x' });
    expect(entries.map(({ version }) => version)).toEqual([3, 3, 3, 3, 3]);
    await change({ tareWeight: 360, stockEntriesFollow: false });
    expect(tares()).toEqual([345, 345, 350, undefined, 345]);
    expect(await use()).toEqual({ following: 0, ownTare: 4 });
  });

  it('W08.4, Q-SEC-5: following needs STOCK_BOOK, checked first; a refusal changes neither type nor entries', async () => {
    expect(await change({ tareWeight: 360, stockEntriesFollow: true, version: 9 })).toEqual([409, 'CONCURRENT_MODIFICATION']);
    expect(await change({ name: 'Screw jar', tareWeight: 360, stockEntriesFollow: true })).toEqual([409, 'NAME_NOT_UNIQUE']);
    permissions.pop();
    expect(await change({ tareWeight: 360, stockEntriesFollow: true, version: 9 })).toEqual([403, 'FORBIDDEN']);
    expect([state.containerTypes[0]?.tareWeight, ...tares()]).toEqual([345, 345, 345, 350, undefined, 345]);
    expect(await change({ tareWeight: 360 })).toEqual([200, undefined]);
  });
});
