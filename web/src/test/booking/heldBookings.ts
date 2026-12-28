import type { FakeServer } from '@/test/fakeServer';
import { isBooking } from './bookingServer';

export interface HeldRequests {
  /** From now on. */
  arm: () => void;
  /** One function per request that waits, in the order of their arrival: it lets the server answer. */
  readonly waiting: (() => void)[];
}

/** Holds the bookings, or the previews, sent to `path`, each until the test lets it go: what happens between a press and its answer. */
export function holdBookings(server: FakeServer, path: string, kind: 'booking' | 'preview'): HeldRequests {
  const answer = server.handlerFor('POST', path);
  const waiting: (() => void)[] = [];
  let isArmed = false;
  server.on('POST', path, async (request) => {
    if (isArmed && isBooking(request) === (kind === 'booking')) {
      await new Promise<void>((resolve) => { waiting.push(resolve); });
    }
    return answer(request);
  });
  return { arm: () => { isArmed = true; }, waiting };
}
