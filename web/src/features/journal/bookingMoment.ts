import type { LocationQuery } from 'vue-router';
import { isRecordId } from '@/shared/list';
import type { Transaction } from './journalApi';

/** FM-BK-4: the booking the address of the page names (`?transactionId=`); the filters in it are read by the list (`preset`). */
export function bookingIn({ transactionId }: LocationQuery): number | undefined {
  const id = [transactionId].flat().find(isRecordId);
  return id === undefined ? undefined : Number(id);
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
