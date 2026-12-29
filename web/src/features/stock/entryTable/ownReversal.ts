import type { StockBookingResponse } from '@/api';
import { onOwnReversal } from '@/shared/booking';
import type { GridEdits } from '@/shared/list/grid';
import type { Entry } from './entryApi';
import type { EditableField } from './entryList';

type Restored = Pick<Entry, 'location' | 'dueDate' | 'chillFrom'>;

/** What the reversal of a booking gives an entry back of what the table edits; container, tare and note are no part of it (FM-CT-2). */
const restoredBy = (row: StockBookingResponse, { location }: Entry): Restored =>
  ({ location: row.locationFrom ?? location, dueDate: row.dueDateOld, chillFrom: row.chillFromOld });

/**
 * D51, W00.8: "undo" of a booking this browser made changes entries under the open input of the table. That is the user's own change: the input
 * follows it as after a save of the user, and only what somebody else has changed besides is theirs. A reversal raises the version of an entry
 * by one at most. After a lost answer nobody knows whether it was undone: what may be of it is then called nobody's. `known`: the newest state of
 * an entry the page has.
 */
export function useOwnReversals(edits: GridEdits<Entry>, known: (id: number) => Entry | undefined): {
  /** This state of an entry may come from an undo whose answer was lost. */
  mayBeUndone: (entry: Pick<Entry, 'id' | 'version'>) => boolean;
} {
  /** The versions entries may have because of an undo without an answer. */
  const perhaps = new Map<number, number>();

  onOwnReversal(({ undone, entries }) => {
    for (const row of undone.rows) {
      const before = known(row.stockEntryId);
      const now = entries?.find(({ id }) => id === row.stockEntryId);
      if (before === undefined) {
        continue; // not on the page: nothing is entered for it
      }
      const own = { ...before, ...restoredBy(row, before), version: before.version + 1 };
      if (entries === undefined) {
        perhaps.set(before.id, own.version);
        edits.unanswered([{ ...edits.stateOf(before), changes: new Map<EditableField, string>([['locationId', String(own.location.id)],
          ['dueDate', own.dueDate ?? ''], ['chillFrom', own.chillFrom ?? '']]) }]);
      } else if (now === undefined || now.closedAt !== undefined) {
        edits.markGone([before.id]);
      } else if (now.version <= own.version) {
        edits.follow([now]);
      } else { // somebody else has changed it, too
        edits.follow([own]);
        edits.rebase([now]);
      }
    }
  });

  return { mayBeUndone: ({ id, version }) => version <= (perhaps.get(id) ?? 0) };
}
