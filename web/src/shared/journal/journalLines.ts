import type { JournalRow } from './journalApi';

/** A line of the table: a row of the journal, or below it another row of the same booking. */
export interface JournalLine extends JournalRow {
  /** Its own in the table; `key` is that of the booking. */
  lineKey: string;
  isPart: boolean;
}

export const lineOf = (row: JournalRow): JournalLine => ({ ...row, lineKey: String(row.id), isPart: false });

/** W21.3: the other rows of the booking a line belongs to; what is said of the booking holds for each of them. */
export const partsOf = (line: JournalLine, rows: readonly JournalRow['booking'][]): JournalLine[] => rows
  .filter(({ id }) => id !== line.id)
  .map((booking) => ({ ...line, id: booking.id, booking, lineKey: `${line.lineKey}/${booking.id}`, isPart: true }));

/** The entry was there before, or came from another one (a part taken out): what the server says of before is about that one. */
export const hasBefore = ({ booking: { openedOld } }: JournalRow): boolean => openedOld !== undefined;

/** The element of the list, which takes the focus when there is nothing better. */
export const LIST_ID = 'journal-list';

/** The element of a line that takes the focus. */
export const lineId = ({ lineKey }: JournalLine): string => `journal-line-${lineKey}`;

/** From when on the moment of recording is worth a word of its own. */
const LATER_MS = 60_000;

/** FM-BK-5: the booking was entered at another time than it happened. */
export const isRecordedLater = ({ occurredAt, createdAt }: JournalRow): boolean =>
  Math.abs(Date.parse(createdAt) - Date.parse(occurredAt)) >= LATER_MS;
