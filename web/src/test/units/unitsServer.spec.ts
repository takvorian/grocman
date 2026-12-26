import { beforeEach, describe, expect, it } from 'vitest';
import { FakeServer } from '@/test/fakeServer';
import { CONVERSIONS_PATH, installUnitsServer, shippedUnits, UNITS_PATH } from './unitsServer';

/** The test server refuses what the backend refuses, in the same order: else a page test proves too little. */
describe('the test server of the units (FM-U-1, FM-U-2)', () => {
  const unit = { name: 'Tube', namePlural: 'Tubes', abbreviation: 'tb', kind: 'PACKAGE', decimals: 1, active: true };
  let server: FakeServer;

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
    installUnitsServer(server, shippedUnits());
  });

  it('FM-U-1: a request with missing or invalid values is refused with every field', async () => {
    expect(await send('POST', UNITS_PATH, { ...unit, name: undefined, decimals: 4, description: 'x'.repeat(501) }))
      .toEqual([400, 'name NOT_NULL', 'decimals MAX', 'description SIZE']);
    expect(await send('POST', CONVERSIONS_PATH, { fromUnitId: 1, factor: 0, note: 'x'.repeat(501) }))
      .toEqual([400, 'toUnitId NOT_NULL', 'factor POSITIVE', 'note SIZE']);
    expect(await send('POST', CONVERSIONS_PATH, { fromUnitId: 1, toUnitId: 4, factor: 0.0000001 }))
      .toEqual([400, 'factor FACTOR']);
  });

  it('FM-U-1: empty and too long names are refused one by one', async () => {
    expect(await send('POST', UNITS_PATH, { ...unit, name: ' ', abbreviation: '' })).toEqual([400, 'name REQUIRED']);
    expect(await send('POST', UNITS_PATH, { ...unit, abbreviation: 'x'.repeat(21) }))
      .toEqual([400, 'abbreviation NAME_TOO_LONG']);
  });

  it('FM-U-1: a missing version is refused before the record is looked up', async () => {
    const conversion = { fromUnitId: 1, toUnitId: 4, factor: 2 };
    for (const [path, body] of [[`${UNITS_PATH}/999`, unit], [`${CONVERSIONS_PATH}/999`, conversion]] as const) {
      expect(await send('PUT', path, body)).toEqual([400, 'version REQUIRED']);
      expect(await send('DELETE', path)).toEqual([400, 'version REQUIRED']);
      expect((await send('PUT', path, { ...body, version: 0 }))[0]).toBe(404);
    }
  });

  it('FM-U-1: "ß" and "ss" are the same name', async () => {
    expect((await send('POST', UNITS_PATH, { ...unit, name: 'Maß' }))[0]).toBe(201);
    expect(await send('POST', UNITS_PATH, { ...unit, name: 'MASS', abbreviation: 'm2' }))
      .toEqual([409, 'name NAME_NOT_UNIQUE']);
    expect(await send('POST', UNITS_PATH, { ...unit, abbreviation: 'KG' }))
      .toEqual([409, 'abbreviation ABBREVIATION_NOT_UNIQUE']);
  });
});
