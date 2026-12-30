import { describe, expect, it } from 'vitest';
import { instantOf, isLocalDateTime } from './calendarDate';

describe('a local date and time (FM-BK-5, Q-NF-5)', () => {
  it.each(['2026-12-25T18:30', '2026-02-28T00:00'])('FM-BK-5: "%s" is complete', (value) => expect(isLocalDateTime(value)).toBe(true));
  it.each(['', '2026-12-25', '2026-02-30T10:00', '2026-12-25T24:00', 'INCOMPLETE', undefined])('FM-BK-5: "%s" is not', (value) =>
    expect(isLocalDateTime(value)).toBe(false));

  it.each([
    ['Europe/Berlin', '2026-12-25T18:30', '2026-12-25T17:30:00.000Z'],
    ['Europe/Berlin', '2026-07-01T00:15', '2026-06-30T22:15:00.000Z'],
    ['America/New_York', '2026-12-25T18:30', '2026-12-25T23:30:00.000Z'],
    // around both changes of the clocks: before, skipped, after; twice
    ['Europe/Berlin', '2026-03-29T01:30', '2026-03-29T00:30:00.000Z'],
    ['Europe/Berlin', '2026-03-29T02:30', '2026-03-29T01:30:00.000Z'],
    ['Europe/Berlin', '2026-03-29T03:30', '2026-03-29T01:30:00.000Z'],
    ['Europe/Berlin', '2026-10-25T02:30', '2026-10-25T01:30:00.000Z'],
  ])('Q-NF-5: in %s %s is %s', (zone, local, instant) => {
    expect(instantOf(zone, local).toISOString()).toBe(instant);
  });
});
