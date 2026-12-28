import { fireEvent, screen, within } from '@testing-library/vue';
import { describe, expect, it } from 'vitest';
import { bookingDone, stockChanged } from '@/shared/booking';
import { confirmation, openedDialog } from '@/test/booking/bookingPages';
import { loseAnswers } from '@/test/booking/bookingServer';
import { onPage, pageBecomes, routeIs } from '@/test/events';
import { cellOf, lineOf, lines, renderJournal, REVERSER, sums, table, type JournalPageOptions } from '@/test/journal/journalPages';
import { BOOKING_TYPES_PATH, JOURNAL_PATH, reversalPath, TOTALS_PATH, type JournalState } from '@/test/journal/journalServer';
import { problem } from '@/test/masterData/masterDataServer';
import { expectBusyWithFocus, holdAnswers, sent, type User } from '@/test/pageActions';
import { simulateKeys } from '@/test/products/scannerKeys';

/** W21.3, FM-BK-3, FM-BK-4, FM-BK-6: a booking reversed from the journal. */
const render = (options: JournalPageOptions = {}, path = '/journal') => renderJournal(path, { permissions: REVERSER, ...options });
const reverseButton = (id: number) => within(lineOf(id)).queryByRole('button', { name: /^(Reverse|Stornieren):/ });
const reason = () => screen.getByRole('combobox', { name: 'Reason for the reversal' });
const press = () => within(screen.getByRole('dialog')).getByRole('button', { name: 'Reverse' });
const reversalsOf = ({ transactions }: JournalState) => transactions.filter(({ id }) => id > 509);
const needsReason = ({ reversal }: JournalState): void => {
  reversal.required = true;
  reversal.keys.forEach((key) => Object.assign(key, { isDefault: false }));
};

const keys = simulateKeys();

/** The dialog of a line, with the keys of reversals in it. */
async function openReversal(user: User, id: number): Promise<HTMLElement> {
  await user.click(reverseButton(id) as HTMLElement);
  const dialog = await openedDialog('Reverse booking');
  await onPage(() => screen.queryByRole('option', { name: 'Typing error' }));
  return dialog;
}
const closed = () => pageBecomes(() => expect(screen.queryByRole('dialog')).toBeNull());

describe('reversing a booking from the journal (W21.3, FM-BK-3)', () => {
  it('W21.3, Q-SEC-7: only what the server calls reversible has the button, and only for who may reverse', async () => {
    const { server, session } = await render();
    expect(lines().filter((id) => reverseButton(Number(id)) !== null)).toEqual(['12', '10', '11', '8', '5', '6']);
    server.user = { ...server.user as NonNullable<typeof server.user>, permissions: ['JOURNAL_READ'] };
    await session.refresh();
    await pageBecomes(() => expect(within(table()).queryByRole('button', { name: /^Reverse:/ })).toBeNull());
  });

  it('FM-BK-3, FM-BK-4: with the default reason; list and sums are read again and the focus is on the line', async () => {
    const { user, server, state } = await render();
    await pageBecomes(() => expect(sums()['Consumption']).toMatch(/300 ml/));
    const dialog = await openReversal(user, 12);
    expect(dialog).toHaveTextContent(/Consumption of Milk, 12\/27\/2026/);
    expect(dialog).not.toHaveTextContent('rows of the booking');
    expect(within(dialog).queryByLabelText('Time')).toBeNull(); // a reversal happens now
    await pageBecomes(() => expect(reason()).toHaveValue('97'));
    await user.click(press());
    await closed();
    const [request] = server.requestsTo('POST', reversalPath(509));
    expect(await sent(request)).toEqual({ keyId: 97 });
    expect(request?.headers.get('Idempotency-Key')).toMatch(/^[0-9a-f-]{36}$/);
    await onPage(() => screen.queryByText(/^Reversed: Consumption of Milk/));
    await pageBecomes(() => expect(cellOf(12, 'Booking type')).toMatch(/reversed/));
    await pageBecomes(() => expect(document.activeElement?.id).toBe('journal-line-12'));
    await pageBecomes(() => expect(sums()['Consumption']).toBe('€0.24 | 200 ml'));
    expect(reversalsOf(state)).toHaveLength(1);
    expect(server.requestsTo('GET', JOURNAL_PATH)).toHaveLength(2);
    expect(server.requestsTo('GET', TOTALS_PATH)).toHaveLength(2);
    expect(document.querySelector('.booked-notice')).toBeNull(); // a reversal cannot be undone
    expect(reverseButton(2)).not.toBeNull(); // it was blocked by the one reversed
  });

  it('FM-BK-3: with another reason and a note, for all rows of the booking', async () => {
    const { user, server } = await render();
    const dialog = await openReversal(user, 6);
    expect(dialog).toHaveTextContent('All 2 rows of the booking are reversed together.');
    await user.selectOptions(reason(), 'Wrong product');
    await user.type(within(dialog).getByRole('textbox', { name: 'Note' }), 'Not poured together');
    await user.click(press());
    await closed();
    expect(await sent(server.requestsTo('POST', reversalPath(504))[0])).toEqual({ keyId: 98, note: 'Not poured together' });
    await pageBecomes(() => expect(cellOf(5, 'Booking type')).toMatch(/reversed/));
    expect(cellOf(6, 'Booking type')).toMatch(/reversed/);
  });

  it('FM-BK-4: a reason that is required and has no default is asked for before anything is sent', async () => {
    const { user, server } = await render({ arrange: needsReason });
    await openReversal(user, 12);
    await user.click(press());
    await onPage(() => screen.queryByText('Please choose a key; this booking needs one.'));
    expect(reason()).toHaveFocus();
    expect(server.requestsTo('POST', reversalPath(509))).toHaveLength(0);
    await user.selectOptions(reason(), 'Typing error');
    await user.click(press());
    await closed();
    expect(await sent(server.requestsTo('POST', reversalPath(509))[0])).toEqual({ keyId: 97 });
  });

  it('W21.3, Q-UX-1: when the filters hide the reversed booking, the focus is on the line that took its place', async () => {
    const { user } = await render();
    await user.selectOptions(screen.getByRole('combobox', { name: 'Reversals' }), 'Hide reversed bookings and reversals');
    await pageBecomes(() => expect(lines()).not.toContain('7'));
    await openReversal(user, 12);
    await user.click(press());
    await closed();
    await pageBecomes(() => expect(lines()[0]).toBe('10'));
    await pageBecomes(() => expect(document.activeElement?.id).toBe('journal-line-10'));
  });

  it('FM-BK-3: later bookings that block it are named in order and lead to their place in the journal', async () => {
    const { user, state, router } = await render({}, '/journal?productId=1');
    const later = state.transactions[8] as JournalState['transactions'][number];
    const blocked = state.transactions[1] as JournalState['transactions'][number];
    state.transactions = state.transactions.filter((one) => one !== later);
    stockChanged();
    await pageBecomes(() => expect(lines()).toEqual(['2', '1']));
    const dialog = await openReversal(user, 2);
    state.transactions.push(later); // someone else consumes meanwhile
    await user.click(press());
    await within(dialog).findByText('Later bookings changed the same stock. Reverse those first.');
    const link = within(within(dialog).getByRole('list', { name: 'Later bookings' })).getByRole('link', { name: /^Consumption, 12\/27\/2026/ });
    expect(link).toHaveAttribute('href', '/journal?transactionId=509');
    await pageBecomes(() => expect(lines()).toEqual(['12', '2', '1'])); // read again behind the dialog
    expect(blocked.reversedByTransactionId).toBeUndefined();
    await user.click(link);
    await routeIs(router, ({ query }) => expect(query).toEqual({ transactionId: '509' }));
    await closed();
    await pageBecomes(() => expect(lines()).toEqual(['12']));
    expect(reverseButton(12)).not.toBeNull();
    await pageBecomes(() => expect(document.body).not.toHaveFocus());
  });

  it('W00.7: a note typed is not lost by following such a link without a question', async () => {
    const { user, state, router } = await render();
    const later = { ...state.transactions[8] as JournalState['transactions'][number], id: 510 };
    const dialog = await openReversal(user, 12);
    await user.type(within(dialog).getByRole('textbox', { name: 'Note' }), 'Oops');
    state.transactions.push(later);
    await user.click(press());
    await user.click(await within(dialog).findByRole('link'));
    await user.click(await screen.findByRole('button', { name: 'Keep editing' }));
    expect(within(dialog).getByRole('textbox', { name: 'Note' })).toHaveValue('Oops');
    expect(router.currentRoute.value.query).toEqual({});
  });

  it('FM-BK-3: someone else has reversed it meanwhile: said in the dialog; the line shows it, and has the focus afterwards', async () => {
    const { user, state } = await render();
    const dialog = await openReversal(user, 12);
    Object.assign(state.transactions[8] ?? {}, { reversedByTransactionId: 507 });
    await user.click(press());
    await onPage(() => within(dialog).queryByText(/already been reversed|already reversed/i));
    await pageBecomes(() => expect(cellOf(12, 'Booking type')).toMatch(/reversed/));
    await user.keyboard('{Escape}');
    await closed();
    await pageBecomes(() => expect(document.activeElement?.id).toBe('journal-line-12'));
  });

  it('FM-BK-6, D54: after a lost answer the same request goes again with the same key and reverses once', async () => {
    const { user, server, state } = await render({ arrange: (_state, fake) => loseAnswers(fake, reversalPath(509)) });
    const dialog = await openReversal(user, 12);
    await user.type(within(dialog).getByRole('textbox', { name: 'Note' }), 'Twice?');
    await user.click(press());
    await onPage(() => within(dialog).queryByText(/Nobody knows whether this was booked/));
    await pageBecomes(() => expect(server.requestsTo('GET', JOURNAL_PATH)).toHaveLength(2)); // the rows may have changed
    await user.click(press());
    await closed();
    const requests = server.requestsTo('POST', reversalPath(509));
    expect(requests).toHaveLength(2);
    expect(requests[1]?.headers.get('Idempotency-Key')).toBe(requests[0]?.headers.get('Idempotency-Key'));
    expect(await sent(requests[1])).toEqual(await sent(requests[0]));
    expect(reversalsOf(state)).toHaveLength(1);
  });

  it('FM-BK-3: a conflict offers "reload" and keeps the input; a booking gone or not reversible is said', async () => {
    let code = 'CONCURRENT_MODIFICATION';
    const { user } = await render({ arrange: (_state, server) => {
      server.on('POST', reversalPath(509), () => problem(code === 'CONCURRENT_MODIFICATION' ? 409 : 422, code));
    } });
    const dialog = await openReversal(user, 12);
    await user.type(within(dialog).getByRole('textbox', { name: 'Note' }), 'Kept');
    await user.click(press());
    await user.click(await within(dialog).findByRole('button', { name: 'Reload' }));
    expect(within(dialog).getByRole('textbox', { name: 'Note' })).toHaveValue('Kept');
    code = 'REVERSAL_NOT_REVERSIBLE';
    await user.click(press());
    await onPage(() => within(dialog).queryByText(/cannot be reversed/i));
  });

  it('Q-UX-1, W00.7: while it runs the button is busy with the focus, and the dialog stays', async () => {
    const held = holdAnswers('POST', reversalPath(509));
    const { user } = await render({ before: held.before });
    await openReversal(user, 12);
    await user.click(press());
    expectBusyWithFocus(press());
    await user.keyboard('{Escape}');
    expect(screen.getByRole('dialog')).toBeInTheDocument();
    held.open();
    await closed();
  });

  it('W00.7, Q-UX-1: cancelled, nothing is sent and the button has the focus again', async () => {
    const { user, server } = await render();
    const dialog = await openReversal(user, 12);
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await closed();
    await pageBecomes(() => expect(reverseButton(12)).toHaveFocus());
    expect(server.requestsTo('POST', reversalPath(509))).toHaveLength(0);
  });

  it('FM-BK-4: reasons that cannot be read are said, and can be read again', async () => {
    let fails = true;
    const { user } = await render({ before: (server) => {
      const answer = server.handlerFor('GET', BOOKING_TYPES_PATH);
      server.on('GET', BOOKING_TYPES_PATH, (request) => (fails ? problem(500, 'INTERNAL_ERROR') : answer(request)));
    } });
    await user.click(reverseButton(12) as HTMLElement);
    const dialog = await openedDialog('Reverse booking');
    await within(dialog).findByText('The keys could not be loaded.');
    fails = false;
    await user.click(within(dialog).getByRole('button', { name: 'Try again' }));
    await pageBecomes(() => expect(reason()).toHaveValue('97'));
  });

  it('W04.4: a scan in the dialog presses nothing and is said', async () => {
    const { user, server } = await render();
    const dialog = await openReversal(user, 12);
    press().focus();
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    keys.likePerson();
    await within(dialog).findByText(/The scanned code “4001234567893” was not used/);
    expect(server.requestsTo('POST', reversalPath(509))).toHaveLength(0);
  });

  it('Q-I18N: German', async () => {
    const { user, state } = await render({ german: true });
    await user.click(reverseButton(10) as HTMLElement);
    const dialog = await openedDialog('Vorgang stornieren');
    expect(dialog).toHaveTextContent('Alle 2 Zeilen des Vorgangs werden zusammen storniert.');
    await onPage(() => within(dialog).queryByRole('option', { name: 'Typing error' }));
    await user.click(within(dialog).getByRole('button', { name: 'Stornieren' }));
    await onPage(() => screen.queryByText(/^Storniert: Zustandsänderung von Flour, 26\.12\.2026/));
    expect(reversalsOf(state)).toHaveLength(1);
  });
});

describe('from "undo" to the journal (FM-BK-4, W00.8)', () => {
  it('FM-BK-4: a booking that needs a reason is one press away from its reversal', async () => {
    const { user, state, router } = await render({ arrange: needsReason });
    bookingDone('consumption', { transaction: state.transactions[8] });
    const notice = await confirmation('Consumed');
    await fireEvent.pointerEnter(notice);
    await user.click(within(notice).getByRole('button', { name: 'Undo' }));
    await user.click(await within(notice).findByRole('link', { name: 'Open the journal' }));
    await routeIs(router, ({ query }) => expect(query).toEqual({ transactionId: '509' }));
    await pageBecomes(() => expect(lines()).toEqual(['12']));
    expect(lineOf(12)).toHaveClass('data-table__row--selected');
    await openReversal(user, 12);
    await user.selectOptions(reason(), 'Typing error');
    await user.click(press());
    await closed();
    await pageBecomes(() => expect(cellOf(12, 'Booking type')).toMatch(/reversed/));
  });
});
