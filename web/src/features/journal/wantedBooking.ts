import type { LocationQuery } from 'vue-router';
import { isRecordId } from '@/shared/list';

/**
 * FM-BK-4: the booking the address of the page names (`?transactionId=`); the filters in it are read by the list
 * (`preset`).
 */
export function bookingIn({ transactionId }: LocationQuery): number | undefined {
  const id = [transactionId].flat().find(isRecordId);
  return id === undefined ? undefined : Number(id);
}
