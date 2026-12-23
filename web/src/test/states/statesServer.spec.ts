import { beforeEach, describe, expect, it } from 'vitest';
import { FakeServer } from '@/test/fakeServer';
import { ACTIONS_PATH, household, installStatesServer, STATES_PATH, type StatesState } from './statesServer';

/** The test server refuses what the backend refuses, in the same order: else a page test proves too little. */
describe('the test server of states and actions (FM-ST-1, W09.1)', () => {
  let server: FakeServer;
  let state: StatesState;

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
    state = installStatesServer(server, household());
  });

  it('W09.1: the colour is #RRGGBB, the symbol one of the selection, the name free', async () => {
    expect(await send('POST', STATES_PATH, { name: 'raw', color: 'red', active: true })).toEqual([400, 'color PATTERN']);
    expect(await send('POST', STATES_PATH, { name: ' COOKED ', color: '#123456', active: true }))
      .toEqual([409, 'name NAME_NOT_UNIQUE']);
    expect(await send('POST', ACTIONS_PATH, { name: 'Fold', icon: 'FOLD', active: true })).toEqual([400, 'icon INVALID']);
  });

  it('W09.1: a proposed state exists and is active, unless the action has it already; the name comes first', async () => {
    const fold = { name: 'Fold', icon: 'OTHER', active: true };
    expect(await send('POST', ACTIONS_PATH, { ...fold, defaultStateId: 999 })).toEqual([400, 'defaultStateId UNKNOWN_ID']);
    expect(await send('POST', ACTIONS_PATH, { ...fold, defaultStateId: 4 }))
      .toEqual([400, 'defaultStateId REFERENCE_INACTIVE']);
    expect(await send('POST', ACTIONS_PATH, { ...fold, name: 'cook', defaultStateId: 4 }))
      .toEqual([409, 'name NAME_NOT_UNIQUE']);
    const pickle = { name: 'Pickle', icon: 'PICKLE', active: false, version: 0 };
    expect(await send('PUT', `${ACTIONS_PATH}/3`, { ...pickle, defaultStateId: 5 }))
      .toEqual([400, 'defaultStateId REFERENCE_INACTIVE']);
    expect((await send('PUT', `${ACTIONS_PATH}/3`, { ...pickle, defaultStateId: 4 }))[0]).toBe(200);
    expect(state.actions[2]).toMatchObject({ active: false, version: 1 });
  });

  it('W09.1: version, then record, then its version, then the name', async () => {
    const change = { name: 'cooked', color: '#123456', active: true };
    expect(await send('PUT', `${STATES_PATH}/999`, change)).toEqual([400, 'version REQUIRED']);
    expect((await send('PUT', `${STATES_PATH}/999`, { ...change, version: 0 }))[0]).toBe(404);
    expect(await send('PUT', `${STATES_PATH}/2`, { ...change, version: 4 })).toEqual([409, 'CONCURRENT_MODIFICATION']);
    expect(await send('PUT', `${STATES_PATH}/2`, { ...change, version: 0 })).toEqual([409, 'name NAME_NOT_UNIQUE']);
  });
});
