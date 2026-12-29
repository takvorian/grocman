import { describe, expect, it } from 'vitest';
import type { BookingTypeResponse } from '@/api';
import { FakeServer } from '@/test/fakeServer';
import { household } from '@/test/products/productsServer';
import { installKeysServer, type KeysState } from './keysServer';

/** The stand-in answers like the backend (`BookingTypesIT`), or tests prove nothing. */
async function read(state: KeysState): Promise<(type: BookingTypeResponse['bookingType']) => BookingTypeResponse | undefined> {
  const server = new FakeServer();
  installKeysServer(server, state);
  const answer = await server.fetch(new Request('http://localhost/api/v1/booking-types'));
  const { content } = await answer.json() as { content: BookingTypeResponse[] };
  return (type) => content.find(({ bookingType }) => bookingType === type);
}

describe('the test server of the booking types (FM-K)', () => {
  it('FM-K-3: a shipped key says so, whatever it is called now; an own key does not', async () => {
    const state = household().keys;
    Object.assign(state.keys.find(({ id }) => id === 31) ?? {}, { name: 'Too old' });
    const expired = state.keys.find(({ id }) => id === 31) as KeysState['keys'][number];
    state.keys.push({ ...expired, id: 90, name: 'Own reason', isDefault: false });
    const keys = (await read(state))('SPOIL')?.keys ?? [];
    expect(keys.find(({ name }) => name === 'Too old')).toMatchObject({ shippedKey: 'SPOILAGE_REASON_EXPIRED' });
    expect(keys.find(({ name }) => name === 'Own reason')).not.toHaveProperty('shippedKey');
  });

  it('FM-P-6, FM-K: the key of the initial stock with its state, for the two types it can be booked as', async () => {
    const state = household().keys;
    const all = await read(state);
    expect(all('INVENTORY')?.initialStockKey)
      .toEqual({ shippedKey: 'INVENTORY_REASON_INITIAL_STOCK', state: 'OFFERED', key: { id: 44, name: 'Initial stock' } });
    expect(all('PURCHASE')?.initialStockKey).toMatchObject({ shippedKey: 'PURCHASE_KIND_INITIAL_STOCK', state: 'OFFERED' });
    expect(all('CONSUME')).not.toHaveProperty('initialStockKey');

    Object.assign(state.keys.find(({ id }) => id === 44) ?? {}, { active: false });
    expect((await read(state))('INVENTORY')?.initialStockKey).toMatchObject({ state: 'INACTIVE', key: { id: 44 } });
    Object.assign(state.types.find(({ bookingTypes }) => bookingTypes.includes('INVENTORY')) ?? {}, { bookingTypes: [] });
    expect((await read(state))('INVENTORY')?.initialStockKey).toMatchObject({ state: 'OTHER_BOOKING_TYPE', key: { id: 44 } });
    state.keys.splice(state.keys.findIndex(({ id }) => id === 44), 1);
    expect((await read(state))('INVENTORY')?.initialStockKey)
      .toEqual({ shippedKey: 'INVENTORY_REASON_INITIAL_STOCK', state: 'DELETED' });
  });
});
