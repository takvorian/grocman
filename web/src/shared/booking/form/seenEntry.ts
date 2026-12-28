import { nextTick } from 'vue';
import { api, call, ErrorCode, isApiError, type StockEntryResponse } from '@/api';
import { isSessionAnswer } from '@/shared/composables/lostAnswer';
import type { BookingForm, BookingNotice } from './bookingForm';
import type { BookingHeadValues } from './bookingHead';

export interface SeenEntry {
  readonly id: number;
  readonly version: number | undefined;
}

export interface SeenEntryOptions {
  /**
   * The entry the values of the form were shown against, and its version then, `undefined` while the form cannot show the entry (its
   * list could not be read). No entry at all: none is chosen.
   */
  seen: () => SeenEntry | undefined;
  /** Reads again what the form shows of the entry, never touching the input; `seen` then answers the state read. */
  refresh: () => Promise<unknown>;
  /** The stock is not what the pages show (`events.changed` of the form). */
  changed: () => void;
}

/**
 * D59, D66: for a booking whose request cannot name the version of its entry (transfer, split, a change of state): once per press, right
 * before it is sent, the entry is read again. If somebody has changed it since the form showed it, nothing is booked: the form
 * shows the entry as it is now, proposals are asked for again, input stays, and the next press books. If it cannot be read, nothing is
 * booked either; nor is it while the form cannot show its present state. Call it after `useProposals`, so that this is the last check before the request.
 *
 * A change between this reading and the booking itself still goes unnoticed; that ends only when the request can name the version.
 */
export function useSeenEntry<V extends BookingHeadValues>(booking: BookingForm<V>, { seen, refresh, changed }: SeenEntryOptions): void {
  /** `undefined`: there is none any more. */
  async function read(id: number): Promise<StockEntryResponse | undefined> {
    try {
      return await call(api.getStockEntry({ path: { id } }));
    } catch (error) {
      if (isApiError(error, ErrorCode.NOT_FOUND)) {
        return undefined;
      }
      throw error;
    }
  }

  async function check(): Promise<BookingNotice | undefined> {
    const shown = seen();
    if (shown === undefined) {
      return undefined;
    }
    let now: StockEntryResponse | undefined;
    try {
      now = await read(shown.id);
    } catch (error) {
      if (!isApiError(error) || isSessionAnswer(error)) {
        throw error;
      }
      return { reason: 'entryUnread', fields: [] };
    }
    const isInStock = now !== undefined && now.closedAt === undefined;
    if (isInStock && now?.version === shown.version) {
      return undefined;
    }
    const isKnownToDiffer = !isInStock || shown.version !== undefined;
    if (isKnownToDiffer) {
      changed();
      await nextTick(); // what follows the stock reads first; the reading below then is the one that counts
    }
    await refresh();
    if (!isInStock) {
      return { reason: 'entryGone', fields: [] };
    }
    if (!isKnownToDiffer) {
      return { reason: 'entryUnread', fields: [] };
    }
    const version = seen()?.version;
    return { reason: version === undefined || version === shown.version ? 'entryNotShown' : 'entryChanged', fields: [] };
  }
  booking.beforeSending(check);
}
