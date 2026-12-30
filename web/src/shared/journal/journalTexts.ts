import type { StoredArgument } from '@/shared/form';
import { dateIn, installationTimeZone, useFormat } from '@/shared/format';
import { enumKey, useText } from '@/shared/i18n';
import { hasBefore, type JournalLine } from './journalLines';

/** How the journal words a line. Every amount, sign and value is the server's. */
export function useJournalTexts() {
  const { t } = useText();
  const format = useFormat();

  const type = (line: Pick<JournalLine, 'type'>): string => t(enumKey('BookingType', line.type));
  /** FM-BK-5: nobody is named for what the system booked; a deleted user has only a number. */
  const user = ({ userId, userName }: JournalLine): string => userName
    ?? (userId === undefined ? t('web.journal.system') : t('web.journal.deletedUser', [String(userId)]));
  const due = (date: string | undefined): string => (date === undefined ? t('web.journal.noDate') : format.date(date));

  /** What was moved, with its sign, in the unit it was entered in. A row that moved no amount says what the entry holds. */
  function moved({ type: kind, booking }: JournalLine): string {
    const { amount, amountNew, unit, enteredAmount, enteredUnit } = booking;
    if (amount === 0 && amountNew !== 0) {
      return format.amount(amountNew, unit.abbreviation);
    }
    // a count and the result of a state change say something else than what was moved ({@link entered})
    return enteredAmount === undefined || enteredUnit === undefined || kind === 'INVENTORY' || kind === 'STATE_CHANGE'
      ? format.amount(amount, unit.abbreviation) : format.amount(Math.sign(amount) * enteredAmount, enteredUnit.abbreviation);
  }

  /**
   * What was counted, or what went into a state change: that is said by the row of the entry it was taken from; where a part became
   * an entry of its own, the row that created it holds the result instead (FM-BK-15).
   */
  function entered({ type: kind, booking: { amountOld, enteredAmount, enteredUnit } }: JournalLine): string | undefined {
    if (enteredAmount === undefined || enteredUnit === undefined) {
      return undefined;
    }
    const amount = format.amount(enteredAmount, enteredUnit.abbreviation);
    return kind === 'INVENTORY' ? t('web.journal.counted', [amount])
      : kind === 'STATE_CHANGE' && amountOld !== undefined ? t('web.journal.wentIn', [amount]) : undefined;
  }

  /** What the entry held before and after. */
  function stock({ booking: { amountOld, amountNew, unit } }: JournalLine): string | undefined {
    return amountOld === undefined || amountOld === amountNew ? undefined
      : t('web.journal.change', [format.amount(amountOld, unit.abbreviation), format.amount(amountNew, unit.abbreviation)]);
  }

  const location = ({ booking: { locationFrom, locationTo } }: JournalLine): string =>
    (locationFrom === undefined || locationFrom.id === locationTo.id ? locationTo.name
      : t('web.journal.change', [locationFrom.name, locationTo.name]));

  /** W21.2: what else changed, what it belongs to and what it was worth, without the links between a booking and its reversal. */
  function reference(line: JournalLine): string[] {
    const { booking, referenceType, note } = line;
    const { dueDateOld, dueDateNew, chillFromOld, chillFromNew, value } = booking;
    return [
      referenceType === undefined ? undefined : t(enumKey('BookingReferenceType', referenceType)),
      !hasBefore(line) || dueDateOld === dueDateNew ? undefined
        : t('web.journal.dueDate', [due(dueDateOld), due(dueDateNew)]),
      !hasBefore(line) || chillFromOld === chillFromNew ? undefined
        : t('web.journal.chillFrom', [due(chillFromOld), due(chillFromNew)]),
      value === undefined ? undefined : t('web.journal.value', [format.price(value)]),
      note === undefined ? undefined : t('web.journal.note', [note]),
    ].filter((text) => text !== undefined);
  }

  /** What tells a line apart for assistive technology. */
  const name = (line: JournalLine): string =>
    t('web.journal.rowName', [type(line), line.booking.product.name, format.dateTime(line.occurredAt)]);

  /** Type, product and day, for a message that is kept (Q-I18N-3). */
  const nameArguments = ({ type: kind, booking, occurredAt }: JournalLine): StoredArgument[] =>
    [{ key: enumKey('BookingType', kind) }, booking.product.name, { date: dateIn(installationTimeZone.value, new Date(occurredAt)) }];

  return { type, user, moved, entered, stock, location, reference, name, nameArguments };
}
