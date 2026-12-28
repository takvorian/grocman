import type { LocationQuery, LocationQueryValue } from 'vue-router';
import { BOOKING_TYPES } from '@/shared/i18n/dynamicKeys';
import { isRecordId } from '@/shared/list';
import type { Transaction } from './journalApi';

/**
 * W21, W04.6: what the address of the page presets, for links from other pages: `productId`, `locationId`, `type`
 * (repeatable), or `transactionId` alone, one booking to be shown. A value that is none is ignored. Without any of them the
 * page opens with the filters the user had last.
 */
export interface JournalPreset {
  transactionId?: number;
  filters?: { product?: string; location?: string; type?: readonly string[] };
}

const valuesOf = (value: LocationQueryValue | LocationQueryValue[] | undefined): LocationQueryValue[] =>
  (value === undefined ? [] : [value].flat());

const idIn = (value: LocationQuery[string] | undefined): string | undefined => valuesOf(value).find(isRecordId);

export function journalPreset({ transactionId, productId, locationId, type }: LocationQuery): JournalPreset {
  const booking = idIn(transactionId);
  if (booking !== undefined) {
    return { transactionId: Number(booking) };
  }
  const [product, location] = [idIn(productId), idIn(locationId)];
  const types = BOOKING_TYPES.filter((name) => valuesOf(type).includes(name));
  const filters = {
    ...(product === undefined ? {} : { product }), ...(location === undefined ? {} : { location }),
    ...(types.length === 0 ? {} : { type: types }),
  };
  return Object.keys(filters).length === 0 ? {} : { filters };
}

/** The moment of one booking as the period of a request: the list has no filter for a transaction. */
export interface BookingMoment {
  transactionId: number;
  from: string;
  before: string;
}

/** The server's moments have microseconds, those of the browser milliseconds: the next full one is after the booking. */
export function momentOf({ id, occurredAt }: Transaction): BookingMoment {
  return { transactionId: id, from: occurredAt, before: new Date(Date.parse(occurredAt) + 1).toISOString() };
}
