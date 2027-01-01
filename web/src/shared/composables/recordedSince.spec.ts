import { describe, expect, it } from 'vitest';
import { isNotBefore } from './recordedSince';

const PRESSED = '2026-12-30T10:00:00.000Z';
const sentAt = Date.parse(PRESSED);

describe('what a request can have created (W05.1, W26.4)', () => {
  it.each([
    ['at the very moment', PRESSED, true],
    ['exactly five minutes before, by clocks that differ', '2026-12-30T09:55:00.000Z', true],
    ['just more than five minutes before', '2026-12-30T09:54:59.999Z', false],
    ['just less than five minutes after', '2026-12-30T10:04:59.999Z', true],
    ['more than five minutes after: the request may have waited', '2026-12-30T10:05:00.001Z', true],
  ])('W05.1, W26.4: recorded %s', (_when, recordedAt, expected) => {
    expect(isNotBefore(recordedAt, sentAt)).toBe(expected);
  });
});
