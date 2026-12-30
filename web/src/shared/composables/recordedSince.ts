/** How much older than the press, by the clock of the browser, what it created may look: the tolerance bookings allow (D52). */
const CLOCK_TOLERANCE_MS = 5 * 60 * 1000;

/**
 * After a lost answer: whether something the server recorded at `recordedAt` can come from a request sent at `sentAt`. The one
 * rule for every page that looks for what it may have created.
 */
export const isNotBefore = (recordedAt: string, sentAt: number): boolean => Date.parse(recordedAt) >= sentAt - CLOCK_TOLERANCE_MS;
