import { afterEach, describe, expect, it } from 'vitest';
import type { StockBookingResponse } from '@/api';
import { bookedNotices, bookingDone, clearBookedNotices, dismissBookedNotice, keepBookedNotice } from './confirmation';
import type { BookingKind } from './requests';
import { useStockRevision } from './stockRevision';

afterEach(clearBookedNotices);
const kinds = (): string[] => bookedNotices().value.map(({ kind }) => kind);
const idOf = (index: number): number => bookedNotices().value[index]?.id ?? 0;

describe('what was booked last (W00.8, Q-UX-5)', () => {
  it('W00.8: a booking is confirmed and tells the pages that the stock has changed', () => {
    const revision = useStockRevision();
    const before = revision.value;
    bookingDone('note', {}, 'Milk');
    expect(revision.value).toBe(before + 1);
    expect(bookedNotices().value).toMatchObject([{ kind: 'note', result: {}, subject: 'Milk' }]);
  });

  it('W00.8: the next booking takes the place of the last, except of one that must stay', () => {
    bookingDone('consumption', {});
    bookingDone('spoilage', {});
    expect(kinds()).toEqual(['spoilage']);
    keepBookedNotice(idOf(0), true);
    bookingDone('opening', {});
    expect(kinds()).toEqual(['spoilage', 'opening']);
    keepBookedNotice(idOf(0), false);
    bookingDone('purchase', {});
    expect(kinds()).toEqual(['purchase']);
  });

  it('W00.8: one is dismissed by itself, all go with the session', () => {
    bookingDone('consumption', {});
    keepBookedNotice(idOf(0), true);
    bookingDone('spoilage', {});
    dismissBookedNotice(idOf(1));
    expect(kinds()).toEqual(['consumption']);
    clearBookedNotices();
    expect(kinds()).toEqual([]);
  });

  it('W00.8, FM-BK-14: a merge names the mixture, a state change of a whole entry what came out of it, a part what was entered', () => {
    const ML = { id: 3, name: 'ml', namePlural: 'ml', abbreviation: 'ml', decimals: 0 };
    const row = (stockEntryId: number, amount: number, amountNew: number, more: Partial<StockBookingResponse> = {}): StockBookingResponse => ({ id: stockEntryId, stockEntryId, amount, amountNew,
      product: { id: 1, name: 'Milk' }, unit: ML, entryCreated: false, locationTo: { id: 1, name: 'Fridge' }, openedNew: false, ...more });
    const named = (kind: BookingKind, ...rows: StockBookingResponse[]) => {
      bookingDone(kind, { transaction: { id: 501, type: 'MERGE', source: 'WEB', occurredAt: '2026-12-26T12:00:00Z', createdAt: '2026-12-26T12:00:00Z', rows } });
      return bookedNotices().value[0]?.result.transaction?.rows.map((one) => [one.stockEntryId, one.amount, one.amountNew]);
    };
    expect(named('merge', row(1, 500, 1500), row(2, -500, 0))).toEqual([[1, 0, 1500]]);
    expect(named('stateChange', row(1, -50, 950))).toEqual([[1, 0, 950]]);
    expect(named('stateChange', row(1, -400, 600, { enteredAmount: 400, enteredUnit: ML }))).toEqual([[1, -400, 600]]);
    expect(named('consumption', row(1, -50, 950))).toEqual([[1, -50, 950]]);
  });
});
