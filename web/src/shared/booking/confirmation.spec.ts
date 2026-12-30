import { afterEach, describe, expect, it } from 'vitest';
import { bookedNotices, bookingDone, clearBookedNotices, dismissBookedNotice, keepBookedNotice } from './confirmation';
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
});
