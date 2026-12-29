import { fireEvent, screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, onTestFinished, vi } from 'vitest';
import type { StockEntryResponse } from '@/api';
import { stockChanged } from '@/shared/booking';
import {
  changeAndChangeBack, chooseWithKeys, confirmation, discardInput, effectOf, expectRepetition, openedDialog,
  openFromMenu, renderEntries, renderStockForBooking, said, tabTo,
} from '@/test/booking/bookingPages';
import { bookingsTo, ENTRIES, entriesOf, isBooking, loseAnswers, reversalOf, useUp, type BookingState } from '@/test/booking/bookingServer';
import { CORRECTIONS, entryPath } from '@/test/booking/entryServer';
import { holdBookings, type HeldRequests } from '@/test/booking/heldBookings';
import { onPage, pageBecomes, removed } from '@/test/events';
import type { FakeServer } from '@/test/fakeServer';
import { problem } from '@/test/masterData/masterDataServer';
import { chooseFrom, sent, type User } from '@/test/pageActions';
import { simulateKeys } from '@/test/products/scannerKeys';
import { named, READER } from '@/test/stock/stockPages';
import { STOCK_PATH } from '@/test/stock/stockServer';

const keys = simulateKeys();
const MILK = 'Milk, 1,000 ml, Fridge, purchased 12/14/2026, ALDI, due 12/20/2026';
const FLOUR = 'Flour, 250 g, Fridge, cooked, due 01/02/2027, chilled';
const CHEESE = 'Cheese, 200 g, Pantry, due 02/01/2027, chill from 12/26/2026';
const dialog = () => within(screen.getByRole('dialog'));
const counted = () => dialog().getByRole('textbox', { name: 'Counted amount' });
const reason = () => dialog().getByRole('combobox', { name: 'Reason' });
const due = () => dialog().getByLabelText('Due date');
const chill = () => dialog().getByLabelText('Chill from');
const correct = (user: User) => user.click(dialog().getByRole('button', { name: 'Correct' }));
const effect = () => effectOf('What the correction changes');
const entry = (state: BookingState, id: number) => entriesOf(state).find((one) => one.id === id) as StockEntryResponse;
/** The entry itself cannot be read (again): the page goes on with what it knows. */
const unreadable = (server: FakeServer) => server.on('GET', new RegExp(`^${ENTRIES}/\\d+$`), () => problem(500, 'INTERNAL_ERROR'));
/** Everything the region of the statuses says from now on, empty in between. */
function statusesAnnounced(box: HTMLElement): string[] {
  const announced: string[] = [];
  const observer = new MutationObserver(() => {
    const now = [...box.querySelectorAll('[aria-live]')].map(({ textContent }) => textContent).find((text) => text.startsWith('Status before:')) ?? '';
    if (now !== (announced.at(-1) ?? '')) {
      announced.push(now);
    }
  });
  observer.observe(box, { childList: true, characterData: true, subtree: true });
  onTestFinished(() => observer.disconnect());
  return announced;
}
const readsOf = (server: FakeServer) => server.requestsTo('GET', entryPath(101)).length + server.requestsTo('GET', entryPath(105)).length;
const CHANGED = 'This time nothing was booked: the stock entry has changed in the meantime.';
const because = async (user: User) => {
  await onPage(() => within(reason()).queryByRole('option', { name: 'Counted' }));
  await user.selectOptions(reason(), 'Counted');
};

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], shouldAdvanceTime: true, now: new Date('2026-12-26T12:00:00Z') });
});
afterEach(() => {
  vi.useRealTimers();
});

describe('correcting the amount (W03.7, FM-BK-16, D59)', () => {
  it('W03.7, FM-BK-16: the counted amount, the difference the preview says, reason and note; read again once, "undo" restores it', async () => {
    const { user, server, booking: state } = await renderEntries();
    const box = await openFromMenu(user, MILK, 'Correct amount');
    await pageBecomes(() => expect(counted()).toHaveFocus());
    expect(counted()).toHaveValue('');
    expect(box).toHaveTextContent('Milk');
    expect(server.requestsTo('POST', CORRECTIONS)).toHaveLength(0); // nothing counted yet
    await user.type(counted(), '800');
    await pageBecomes(() => expect(effect()).toEqual(['Amount: 1,000 ml before, 800 ml afterwards', '200 ml less than recorded']));
    await because(user);
    await user.type(dialog().getByRole('textbox', { name: 'Note' }), ' weighed ');
    const reads = server.requestsTo('GET', STOCK_PATH).length;
    await correct(user);
    await removed(box);
    const notice = await confirmation('Amount corrected: 800 ml Milk');
    expect(await sent(bookingsTo(server, CORRECTIONS).at(-1))).toEqual({ keyId: 85, note: 'weighed',
      lines: [{ stockEntryId: 101, version: 3, amount: 800, unit: '3' }] });
    await onPage(() => screen.queryByRole('button', { name: /^Actions for Milk, 800.ml/ }));
    expect(server.requestsTo('GET', STOCK_PATH)).toHaveLength(reads + 1);
    expect(document.body).not.toHaveFocus();
    await user.click(within(notice).getByRole('button', { name: /Undo/ }));
    await onPage(() => screen.queryByRole('button', { name: named(`Actions for ${MILK}`) }));
    expect(server.requestsTo('POST', reversalOf(501))).toHaveLength(1);
    expect(entry(state, 101).stockAmount.amount).toBe(1000);
  });

  it('D59: more than recorded, counted in another unit', async () => {
    const { user, server } = await renderEntries();
    await openFromMenu(user, MILK, 'Correct amount');
    await onPage(() => dialog().queryByRole('option', { name: 'Package (pack)' }));
    await user.type(counted(), '1.5');
    await user.selectOptions(dialog().getByRole('combobox', { name: 'Unit' }), '4');
    await pageBecomes(() => expect(effect()).toEqual(['Amount: 1,000 ml before, 1,500 ml afterwards', expect.stringContaining('500 ml') as string]));
    expect(effect()[1]).toMatch(/0\.5\s?pack.*more than recorded/);
    await because(user);
    await correct(user);
    await confirmation('Amount corrected: 1.5 pack Milk');
    expect(await sent(bookingsTo(server, CORRECTIONS).at(-1))).toMatchObject({ lines: [{ amount: 1.5, unit: '4' }] });
  });

  it('D59: nothing counted closes the entry, which is said before', async () => {
    const { user, booking: state } = await renderEntries();
    const box = await openFromMenu(user, MILK, 'Correct amount');
    await user.type(counted(), '0');
    await said('The entry is used up by this and leaves the stock');
    expect(screen.queryByText('Status afterwards')).toBeNull(); // what is used up has none
    await because(user);
    await correct(user);
    await removed(box);
    await confirmation('Amount corrected: 0 ml Milk');
    expect(state.closed.has(101)).toBe(true);
    await pageBecomes(() => expect(document.body).not.toHaveFocus());
  });

  it('FM-K-3, W19.1: amount and reason are required; the first one missing has the focus and nothing is sent', async () => {
    const { user, server } = await renderEntries();
    await openFromMenu(user, MILK, 'Correct amount');
    await onPage(() => within(reason()).queryByRole('option', { name: 'Counted' }));
    await correct(user);
    expect(counted()).toBeInvalid();
    expect(counted()).toHaveFocus();
    expect(reason()).toBeInvalid();
    await user.type(counted(), '-1');
    await user.tab();
    expect(counted()).toBeInvalid();
    expect(server.requestsTo('POST', CORRECTIONS)).toHaveLength(0);
  });

  it('D59: the amount that is recorded is nothing to correct; the server says it at the field', async () => {
    const { user, booking: state } = await renderEntries();
    await openFromMenu(user, MILK, 'Correct amount');
    await user.type(counted(), '1000');
    await because(user);
    await correct(user);
    await pageBecomes(() => expect(counted()).toBeInvalid());
    expect(counted()).toHaveAccessibleDescription(/nothing to correct/);
    expect(counted()).toHaveFocus();
    expect(state.transactions).toHaveLength(0);
  });
});

describe('an entry that changes meanwhile (D59)', () => {
  const changedByOthers = (state: BookingState) => Object.assign(entry(state, 101), { version: 4, stockAmount: { ...entry(state, 101).stockAmount, amount: 900 } });

  it('D59: an outdated version is refused: said, read again on "Reload", and booked against the new state', async () => {
    const { user, server, booking: state } = await renderEntries();
    await openFromMenu(user, MILK, 'Correct amount');
    await user.type(counted(), '800');
    await said('200 ml less than recorded');
    await because(user);
    changedByOthers(state);
    await correct(user);
    const reload = await onPage(() => dialog().queryByRole('button', { name: 'Reload' }));
    expect(state.transactions).toHaveLength(0);
    expect(counted()).toHaveValue('800'); // the input stays
    await user.click(reload);
    await said('100 ml less than recorded');
    expect(counted()).toHaveValue('800');
    expect(document.body).not.toHaveFocus();
    await correct(user);
    await confirmation('Amount corrected: 800 ml Milk');
    expect(await sent(bookingsTo(server, CORRECTIONS).at(-1))).toMatchObject({ lines: [{ version: 4, amount: 800 }] });
  });

  it('D59: a newer state the page has read beside the count: the first press books nothing and says so, the second books what is shown', async () => {
    const { user, server, booking: state } = await renderEntries();
    const box = await openFromMenu(user, MILK, 'Correct amount');
    await user.type(counted(), '800');
    await because(user);
    changedByOthers(state);
    stockChanged();
    await pageBecomes(() => expect(box).toHaveTextContent(/900\sml/));
    await said('100 ml less than recorded');
    await correct(user);
    await said(CHANGED);
    expect(bookingsTo(server, CORRECTIONS)).toHaveLength(0);
    expect(counted()).toHaveValue('800');
    await correct(user);
    await confirmation('Amount corrected: 800 ml Milk');
    expect(await sent(bookingsTo(server, CORRECTIONS).at(-1))).toMatchObject({ lines: [{ version: 4, amount: 800 }] });
  });

  it('D59: without input the dialog follows the entry', async () => {
    const { user, booking: state } = await renderEntries();
    const box = await openFromMenu(user, MILK, 'Correct amount');
    changedByOthers(state);
    stockChanged();
    await pageBecomes(() => expect(box).toHaveTextContent(/900\sml/));
    await user.type(counted(), '800');
    await said('100 ml less than recorded');
  });

  it('D59: an entry used up meanwhile: said, nothing to fill in any more, the focus stays in the dialog', async () => {
    const { user, booking: state } = await renderEntries();
    const box = await openFromMenu(user, MILK, 'Correct amount');
    await user.type(counted(), '800');
    await because(user);
    useUp(state, 101);
    await correct(user);
    await said('used up');
    await pageBecomes(() => expect(dialog().queryByRole('textbox', { name: 'Counted amount' })).toBeNull());
    await pageBecomes(() => expect(box).toContainElement(document.activeElement as HTMLElement));
    expect(state.transactions).toHaveLength(0);
    await user.keyboard('{Escape}'); // nothing can be booked, so nothing is asked
    await removed(box);
    expect(screen.queryByRole('alertdialog')).toBeNull();
  });

  it('Q-UX-1: an entry used up behind an input leaves a "Cancel" that asks nothing', async () => {
    const { user, booking: state } = await renderEntries();
    const box = await openFromMenu(user, MILK, 'Correct amount');
    await user.type(counted(), '800');
    useUp(state, 101);
    stockChanged();
    await said('used up');
    await user.click(dialog().getByRole('button', { name: 'Cancel' }));
    await removed(box);
    expect(screen.queryByRole('alertdialog')).toBeNull();
  });

  it('D59, Q-UX-1: an entry used up that only the preview knows of: said at once, and Escape asks nothing', async () => {
    const { user, booking: state } = await renderEntries();
    const box = await openFromMenu(user, MILK, 'Correct amount');
    useUp(state, 101);
    await user.type(counted(), '800');
    await said('has been used up in the meantime');
    await pageBecomes(() => expect(dialog().queryByRole('textbox', { name: 'Counted amount' })).toBeNull());
    await user.keyboard('{Escape}');
    await removed(box);
    expect(screen.queryByRole('alertdialog')).toBeNull();
  });

  it('D59: nothing is shown of what was said about the entry as it was before', async () => {
    let previews: HeldRequests | undefined;
    const { user, booking: state } = await renderEntries({ arrange: (_state, fake) => {
      previews = holdBookings(fake, CORRECTIONS, 'preview');
    } });
    const box = await openFromMenu(user, MILK, 'Correct amount');
    await user.type(counted(), '800');
    await said('200 ml less than recorded');
    await because(user);
    previews?.arm(); // the answer to the next question takes its time
    changedByOthers(state);
    await correct(user);
    await pageBecomes(() => expect(box).toHaveTextContent(/900\sml/));
    expect(effect()).toEqual([]);
    expect(box).not.toHaveTextContent(/less than recorded/); // nor in the region that announces it
  });
});

describe('correcting dates (W03.7, FM-BK-16)', () => {
  it('W03.7: the due date as it is; another one moves "chill from" along where the product says so', async () => {
    const { user, server } = await renderEntries();
    const box = await openFromMenu(user, MILK, 'Change due date');
    await pageBecomes(() => expect(due()).toHaveFocus());
    expect(due()).toHaveValue('2026-12-20');
    expect(due()).toHaveAccessibleDescription('Empty: the entry never expires');
    await user.clear(due());
    await user.type(due(), '2027-01-10');
    await pageBecomes(() => expect(effect()).toEqual(['Due date: 12/20/2026 before, 01/10/2027 afterwards',
      expect.stringMatching(/01\/08\/2027/) as string]));
    await because(user);
    await correct(user);
    await removed(box);
    await confirmation('Due date changed: 1,000 ml Milk');
    expect(await sent(bookingsTo(server, CORRECTIONS).at(-1))).toEqual({ keyId: 85, lines: [{ stockEntryId: 101, version: 3, dueDate: '2027-01-10' }] });
  });

  it('W03.7, D59, FM-S-3: the statuses before and after, as the server says them', async () => {
    const { user } = await renderEntries();
    await openFromMenu(user, MILK, 'Change due date');
    expect(screen.queryByText('Status before')).toBeNull(); // nothing entered, nothing asked
    await user.clear(due());
    await user.type(due(), '2026-12-28');
    await said('Status before: Expired. Status afterwards: Expiring soon.');
    const statuses = (label: string) => within(screen.getByText(label).parentElement as HTMLElement).getAllByRole('definition').map((of) => of.textContent);
    expect([statuses('Status before'), statuses('Status afterwards')]).toEqual([['Expired'], ['Expiring soon']]);
    await user.clear(due());
    await user.type(due(), '2027-06-01');
    await pageBecomes(() => expect(statuses('Status afterwards')).toEqual(['None']));
  });

  it('Q-UX-1, FM-S-3: only a status the correction changes is announced, and only when it is another one than said last', async () => {
    const { user } = await renderEntries();
    const box = await openFromMenu(user, MILK, 'Change due date');
    const announced = statusesAnnounced(box);
    const dated = async (date: string, text: string) => {
      await fireEvent.update(due(), date);
      await said(`Due date: 12/20/2026 before, ${text} afterwards`);
    };
    await dated('2026-12-21', '12/21/2026');
    expect(within(box).getAllByText('Expired')).toHaveLength(2); // before and after: nothing to announce
    await dated('2026-12-28', '12/28/2026');
    await said('Status before: Expired. Status afterwards: Expiring soon.');
    await dated('2026-12-27', '12/27/2026');
    await dated('2026-12-21', '12/21/2026'); // as before again
    await said('Status before: Expired. Status afterwards: Expired.');
    await dated('2026-12-22', '12/22/2026');
    await dated('2027-06-01', '06/01/2027');
    await said('Status before: Expired. Status afterwards: None.');
    await fireEvent.update(due(), '2026-12-20'); // nothing is corrected any more
    await said('Status before: Expired. Status afterwards: Expired.');
    expect(announced.filter((text) => text !== '')).toEqual(['Expiring soon', 'Expired', 'None', 'Expired'].map((after) => `Status before: Expired. Status afterwards: ${after}.`));
  });

  it('FM-BK-16: an emptied due date is none', async () => {
    const { user, server, booking: state } = await renderEntries();
    await openFromMenu(user, FLOUR, 'Change due date');
    await user.clear(due());
    await said('Due date: 01/02/2027 before, none afterwards');
    await because(user);
    await correct(user);
    await confirmation('Due date changed: 250 g Flour');
    expect(await sent(bookingsTo(server, CORRECTIONS).at(-1))).toMatchObject({ lines: [{ stockEntryId: 104, clearDueDate: true }] });
    expect(entry(state, 104)).not.toHaveProperty('dueDate');
  });

  it('FM-BK-16: "chill from" is set and emptied', async () => {
    const { user, server, booking: state } = await renderEntries();
    const box = await openFromMenu(user, CHEESE, 'Change "chill from"');
    await pageBecomes(() => expect(chill()).toHaveFocus());
    expect(chill()).toHaveValue('2026-12-26');
    await user.clear(chill());
    await because(user);
    await correct(user);
    await removed(box);
    await confirmation('"Chill from" changed: 200 g Cheese');
    expect(await sent(bookingsTo(server, CORRECTIONS).at(-1))).toMatchObject({ lines: [{ stockEntryId: 105, clearChillFrom: true }] });
    expect(entry(state, 105)).not.toHaveProperty('chillFrom');
  });

  it.each([
    ['Change due date', FLOUR, due, 'Due date changed: 250 g Flour', 104, 'dueDate', '2027-01-02'],
    ['Change "chill from"', CHEESE, chill, '"Chill from" changed: 200 g Cheese', 105, 'chillFrom', '2026-12-26'],
  ] as const)('W00.8, W03.7: "%s": the confirmation can undo it, and the day is back', async (item, of, field, done, id, property, before) => {
    const { user, server, booking: state } = await renderEntries();
    const box = await openFromMenu(user, of, item);
    await user.clear(field());
    await user.type(field(), '2027-01-10');
    await because(user);
    await correct(user);
    await removed(box);
    const notice = await confirmation(done);
    expect(entry(state, id)[property]).toBe('2027-01-10');
    await user.click(within(notice).getByRole('button', { name: /Undo/ }));
    await onPage(() => screen.queryByRole('button', { name: named(`Actions for ${of}`) }));
    expect(server.requestsTo('POST', reversalOf(501))).toHaveLength(1);
    expect(entry(state, id)[property]).toBe(before);
  });

  it('D59: "chill from" as it is already is refused by the server at its field', async () => {
    const { user, booking: state } = await renderEntries();
    await openFromMenu(user, CHEESE, 'Change "chill from"');
    await because(user);
    await correct(user);
    await pageBecomes(() => expect(chill()).toBeInvalid());
    expect(chill()).toHaveAccessibleDescription(/nothing to correct/);
    expect(chill()).toHaveFocus();
    expect(state.transactions).toHaveLength(0);
  });

  it('D59: nothing changed is refused by the server at the date', async () => {
    const { user } = await renderEntries();
    await openFromMenu(user, MILK, 'Change due date');
    await because(user);
    await correct(user);
    await pageBecomes(() => expect(due()).toBeInvalid());
    expect(due()).toHaveAccessibleDescription(/nothing to correct/);
    expect(due()).toHaveFocus();
  });

  it('D35: an entry without due date of a product that never expires: said, and nothing to book', async () => {
    const { user } = await renderEntries({ arrange: (state) => {
      state.details[2] = { ...state.details[2], neverExpires: true };
    } });
    await openFromMenu(user, 'Flour, 1,250 g, Pantry, purchased 12/01/2026', 'Change due date');
    await pageBecomes(() => expect(dialog().queryByLabelText('Due date')).toBeNull());
    expect(dialog().queryByRole('button', { name: 'Correct' })).toBeNull();
    expect(screen.getByRole('dialog')).toHaveTextContent(/never expires/);
  });
});

describe('what a correction does beyond the input (FM-BK-16, D59, D66)', () => {
  /** The flour is to be chilled five days before it is due. */
  const chilledBeforeDue = (state: BookingState): void => {
    state.details[2] = { ...state.details[2], chillMode: 'DAYS_BEFORE_DUE', chillDays: 5 };
  };
  const MORE = 'the booking changes more than what you have entered';

  it('D66: an emptied due date takes "chill from" along: pressed before that was said, it is said first, and the next press books', async () => {
    const { user, server, booking: state } = await renderEntries({ arrange: chilledBeforeDue });
    await openFromMenu(user, FLOUR, 'Change due date');
    await because(user);
    await user.clear(due());
    const scroll = vi.fn();
    Element.prototype.scrollIntoView = scroll; // the DOM of the tests has none
    onTestFinished(() => {
      Reflect.deleteProperty(Element.prototype, 'scrollIntoView');
    });
    await correct(user);
    await said(MORE);
    await pageBecomes(() => expect(scroll).toHaveBeenCalledWith({ block: 'center' })); // it can stand below what the dialog shows
    expect(bookingsTo(server, CORRECTIONS)).toHaveLength(0);
    expect(effect()).toEqual(['Due date: 01/02/2027 before, none afterwards', 'Chill from: 12/20/2026 before, none afterwards']);
    await correct(user);
    await confirmation('Due date changed: 250 g Flour');
    expect(entry(state, 104)).not.toHaveProperty('chillFrom');
  });

  it('D66: a counted 0 pressed before the preview has come closes nothing unannounced', async () => {
    const { user, server, booking: state } = await renderEntries();
    await openFromMenu(user, MILK, 'Correct amount');
    await because(user);
    await user.type(counted(), '0');
    await correct(user);
    await said(MORE);
    expect(effect()).toContain('The entry is used up by this and leaves the stock');
    expect(bookingsTo(server, CORRECTIONS)).toHaveLength(0);
    await correct(user);
    await confirmation('Amount corrected: 0 ml Milk');
    expect(state.closed.has(101)).toBe(true);
  });

  it.each([
    ['Correct amount', MILK, (user: User) => user.type(counted(), '0'), 'The entry is used up by this and leaves the stock', 'Amount corrected: 0 ml Milk'],
    ['Change due date', FLOUR, (user: User) => user.clear(due()), 'Chill from: 12/20/2026 before, none afterwards', 'Due date changed: 250 g Flour'],
  ] as const)('D66: "%s": a preview that failed has said nothing: what the server says at the press is shown first', async (item, of, fillIn, more, done) => {
    let isDown = true;
    const { user, server } = await renderEntries({ arrange: (state, fake) => {
      chilledBeforeDue(state);
      const answer = fake.handlerFor('POST', CORRECTIONS);
      fake.on('POST', CORRECTIONS, (request) => (isDown ? problem(503, 'UNAVAILABLE') : answer(request)));
    } });
    await openFromMenu(user, of, item);
    await because(user);
    await fillIn(user);
    await said('What would be booked could not be determined.');
    isDown = false;
    await correct(user);
    await said(MORE);
    expect(effect()).toContain(more);
    expect(bookingsTo(server, CORRECTIONS)).toHaveLength(0);
    await correct(user);
    await confirmation(done);
    expect(bookingsTo(server, CORRECTIONS)).toHaveLength(1);
  });

  it('D66: a correction that does what was entered and nothing else is booked by one press', async () => {
    const { user, server } = await renderEntries({ arrange: chilledBeforeDue });
    await openFromMenu(user, FLOUR, 'Change "chill from"');
    await because(user);
    await user.clear(chill());
    await correct(user);
    await confirmation('"Chill from" changed: 250 g Flour');
    expect(bookingsTo(server, CORRECTIONS)).toHaveLength(1);
  });

  it('D66: a server that cannot be asked is said once; the next press books', async () => {
    const { user, server } = await renderEntries({ arrange: (_state, fake) => {
      const answer = fake.handlerFor('POST', CORRECTIONS);
      fake.on('POST', CORRECTIONS, (request) => (isBooking(request) ? answer(request) : problem(500, 'INTERNAL_ERROR')));
    } });
    await openFromMenu(user, MILK, 'Correct amount');
    await because(user);
    await user.type(counted(), '0');
    await correct(user);
    await said('whether the booking changes more than what you have entered could not be determined');
    expect(bookingsTo(server, CORRECTIONS)).toHaveLength(0);
    await correct(user);
    await confirmation('Amount corrected: 0 ml Milk');
  });
});

describe('sending a correction (FM-BK-6, D54, D66)', () => {
  it('FM-BK-6: a counted 0 without an answer has closed the entry: the form stays, and the same is refused, not booked again', async () => {
    const { user, server, booking: state } = await renderEntries();
    loseAnswers(server, CORRECTIONS);
    const box = await openFromMenu(user, MILK, 'Correct amount');
    await user.type(counted(), '0');
    await said('The entry is used up by this');
    await because(user);
    await correct(user);
    await said('Nobody knows whether this was booked.');
    await pageBecomes(() => expect(within(box).getByRole('group', { name: 'Stock entry' })).toHaveTextContent(/[^\d,.]0\sml/)); // read again: used up
    expect(box).not.toHaveTextContent(/Nothing about it can be changed any more/); // the button can still repeat the booking
    expect(counted()).toHaveValue('0');
    await user.type(counted(), '5');
    await user.tab();
    expect(counted()).toHaveValue('05'); // still there with another input, and so is what was said of the earlier booking
    await user.clear(counted());
    await user.type(counted(), '0');
    await correct(user);
    await said('used up'); // D59: the page has read it as used up, so that is what counts
    expect(bookingsTo(server, CORRECTIONS)).toHaveLength(1);
    expect(state.transactions).toHaveLength(1);
  });

  it('D66, FM-BK-6: another input after a lost answer: the booking nobody knows about stays named', async () => {
    const { user, server, booking: state } = await renderEntries();
    loseAnswers(server, CORRECTIONS);
    await openFromMenu(user, MILK, 'Correct amount');
    await user.type(counted(), '800');
    await because(user);
    await correct(user);
    await said('Nobody knows whether this was booked.');
    await user.clear(counted());
    await user.type(counted(), '700');
    await correct(user);
    await said('The server did not answer to an earlier booking of this form: nobody knows whether it was booked.');
    expect(state.transactions).toHaveLength(1);
  });

  it('W19: for a date, too, nothing of an answer before is shown while the server is asked', async () => {
    let previews: HeldRequests | undefined;
    const { user } = await renderEntries({ arrange: (_state, fake) => {
      previews = holdBookings(fake, CORRECTIONS, 'preview');
    } });
    await openFromMenu(user, FLOUR, 'Change due date');
    previews?.arm();
    await user.clear(due());
    await said('What would be booked is being determined.');
    await pageBecomes(() => expect(previews?.waiting).toHaveLength(1));
    previews?.waiting[0]?.();
    await said('Due date: 01/02/2027 before, none afterwards');
    await user.type(due(), '2027-01-10');
    await pageBecomes(() => expect(effect()).toEqual([]));
    await pageBecomes(() => expect(previews?.waiting).toHaveLength(2));
    previews?.waiting[1]?.();
    await said('Due date: 01/02/2027 before, 01/10/2027 afterwards');
  });

  it.each([
    ['Correct amount', MILK, async (user: User) => {
      expect(counted()).toHaveFocus();
      await user.keyboard('800');
    }, 'Amount corrected: 800 ml Milk', { amount: 800, unit: '3' }],
    ['Change due date', FLOUR, async (user: User) => {
      expect(due()).toHaveFocus();
      await user.clear(due()); // the parts of a date are typed over in a browser
      await user.keyboard('2027-01-10');
    }, 'Due date changed: 250 g Flour', { dueDate: '2027-01-10' }],
    ['Change "chill from"', CHEESE, async (user: User) => {
      expect(chill()).toHaveFocus();
      await user.clear(chill());
      await user.keyboard('2027-01-10');
    }, '"Chill from" changed: 200 g Cheese', { chillFrom: '2027-01-10' }],
  ] as const)('Q-UX-1, W03.7: "%s" is filled in and booked with the keyboard alone', async (item, of, fillIn, done, line) => {
    const { user, server } = await renderEntries();
    const box = await openFromMenu(user, of, item);
    await onPage(() => within(reason()).queryByRole('option', { name: 'Counted' }));
    keys.likePerson();
    await fillIn(user);
    await chooseWithKeys(user, reason, 'Counted');
    await tabTo(user, () => dialog().getByRole('button', { name: 'Correct' }));
    await user.keyboard('{Enter}');
    await removed(box);
    await confirmation(done);
    expect(await sent(bookingsTo(server, CORRECTIONS).at(-1))).toMatchObject({ lines: [line] });
  });

  it('FM-BK-6, D54: after a lost answer the same input repeats the same request while the entry has not been read again; corrected once', async () => {
    const { user, server, booking: state } = await renderEntries();
    loseAnswers(server, CORRECTIONS);
    unreadable(server);
    await openFromMenu(user, MILK, 'Correct amount');
    await user.type(counted(), '800');
    await because(user);
    await correct(user);
    await said('Nobody knows whether this was booked.');
    await correct(user);
    await confirmation('Amount corrected: 800 ml Milk');
    const [first, second] = bookingsTo(server, CORRECTIONS);
    expect(second?.headers.get('Idempotency-Key')).toBe(first?.headers.get('Idempotency-Key'));
    expect(await sent(second)).toEqual(await sent(first));
    expect(state.transactions).toHaveLength(1);
  });

  it.each([
    ['Correct amount', MILK, counted, '800', '700'], ['Change due date', MILK, due, '2027-01-10', '2027-01-11'],
    ['Change "chill from"', CHEESE, chill, '2027-01-10', '2027-01-11'],
  ] as const)('FM-BK-6, D54, D59: "%s", a lost answer, the entry not read again, the input changed and changed back: the same request again; an input that differs is refused, for its version is old', async (item, of, field, value, other) => {
    const { user, server, booking: state } = await renderEntries();
    loseAnswers(server, CORRECTIONS);
    unreadable(server);
    await openFromMenu(user, of, item);
    await user.clear(field());
    await user.type(field(), value);
    await pageBecomes(() => expect(effect()).not.toEqual([]));
    await because(user);
    await correct(user);
    await said('Nobody knows whether this was booked.');
    await user.clear(field());
    await user.type(field(), other);
    await correct(user);
    await said('The stock has changed in the meantime.');
    expect(state.transactions).toHaveLength(1); // D59: counted or read off the entry as it was before
    await user.clear(field());
    await user.type(field(), value);
    await changeAndChangeBack(user);
    await correct(user);
    await confirmation(/corrected|changed/);
    expect(bookingsTo(server, CORRECTIONS)).toHaveLength(2); // the other input was refused by its preview already
    await expectRepetition(server, CORRECTIONS);
    expect(state.transactions).toHaveLength(1);
  });

  it.each([
    ['Correct amount', MILK, counted, '800'], ['Change due date', MILK, due, '2027-01-10'], ['Change "chill from"', CHEESE, chill, '2027-01-10'],
  ] as const)('FM-BK-6, D54, D59: "%s", a request that never arrived, the entry read again as it was: changed and changed back repeats it', async (item, of, field, value) => {
    const { user, server, booking: state } = await renderEntries();
    let isLost = true;
    const answer = server.handlerFor('POST', CORRECTIONS);
    server.on('POST', CORRECTIONS, (request) => (isLost && isBooking(request) ? Promise.reject(new TypeError('no connection')) : answer(request)));
    await openFromMenu(user, of, item);
    await fireEvent.update(field(), value);
    await pageBecomes(() => expect(effect()).not.toEqual([]));
    await because(user);
    const reads = readsOf(server);
    await correct(user);
    await said('Nobody knows whether this was booked.');
    await pageBecomes(() => expect(readsOf(server)).toBeGreaterThan(reads));
    isLost = false;
    await changeAndChangeBack(user);
    await correct(user);
    await confirmation(/corrected|changed/);
    await expectRepetition(server, CORRECTIONS);
    expect(state.transactions).toHaveLength(1);
  });

  it.each([
    ['Correct amount', MILK, counted, '800', 1, /800\sml/], ['Change due date', MILK, due, '2027-01-10', 2, /01\/10\/2027/],
    ['Change "chill from"', CHEESE, chill, '2027-01-10', 2, /chill from 01\/10\/2027/],
  ] as const)('D59, D66: "%s", a lost correction that did arrive: the entry is shown as corrected, and the same value again is "already the case"', async (item, of, field, value, requests, shown) => {
    const { user, server, booking: state } = await renderEntries();
    loseAnswers(server, CORRECTIONS);
    const box = await openFromMenu(user, of, item);
    await fireEvent.update(field(), value);
    await pageBecomes(() => expect(effect()).not.toEqual([]));
    await because(user);
    await correct(user);
    await said('Nobody knows whether this was booked.');
    await pageBecomes(() => expect(within(box).getByRole('group', { name: 'Stock entry' })).toHaveTextContent(shown));
    await said('nobody knows whether it was booked. What you have entered now');
    expect(field()).toHaveValue(value);
    await correct(user);
    await said(CHANGED);
    expect(bookingsTo(server, CORRECTIONS)).toHaveLength(1);
    await correct(user);
    await said('This is already the case, so there is nothing to correct.');
    expect(bookingsTo(server, CORRECTIONS)).toHaveLength(requests);
    expect(state.transactions).toHaveLength(1);
  });

  it('Q-UX-1, FM-S-3, D59: what was announced of the statuses goes with the state of the entry it was said of', async () => {
    const { user, server } = await renderEntries();
    loseAnswers(server, CORRECTIONS);
    const box = await openFromMenu(user, MILK, 'Change due date');
    await fireEvent.update(due(), '2026-12-28');
    await said('Status before: Expired. Status afterwards: Expiring soon.');
    const announced = statusesAnnounced(box);
    await because(user);
    await correct(user);
    await pageBecomes(() => expect(within(box).getByRole('group', { name: 'Stock entry' })).toHaveTextContent('12/28/2026'));
    await user.type(dialog().getByRole('textbox', { name: 'Note' }), 'typing that lasts longer than an announcement waits');
    await fireEvent.update(due(), '2027-06-01');
    await said('Status before: Expiring soon. Status afterwards: None.');
    expect(announced.filter((text) => text !== '')).toEqual([
      'Status before: Expired. Status afterwards: Expiring soon.', // still there from before the press
      'Status before: Expiring soon. Status afterwards: None.']);
  });

  /** The menu entry, the entry of the stock, the field with the value sent, another one and that of before; what others do to the entry. */
  type Again = [item: string, of: string, field: () => HTMLElement, value: string, other: string, before: string, change: (of: StockEntryResponse) => void];
  const AGAIN: Again[] = [
    ['Correct amount', MILK, counted, '800', '700', '', (one) => { one.stockAmount.amount = 400; }],
    ['Change due date', MILK, due, '2027-01-10', '2027-01-11', '2026-12-20', (one) => { one.dueDate = '2027-03-01'; }],
    ['Change "chill from"', CHEESE, chill, '2027-01-10', '2027-01-11', '2026-12-26', (one) => { one.chillFrom = '2027-01-20'; }],
  ];
  /** A correction whose answer was lost, and the entry changed by somebody else since. */
  async function lostAndChanged([item, of, field, value, , , change]: Again) {
    const app = await renderEntries();
    loseAnswers(app.server, CORRECTIONS);
    await openFromMenu(app.user, of, item);
    await fireEvent.update(field(), value);
    await pageBecomes(() => expect(effect()).not.toEqual([]));
    await because(app.user);
    await correct(app.user);
    await said('Nobody knows whether this was booked.');
    const one = entry(app.booking, of === MILK ? 101 : 105);
    change(one);
    one.version = 9;
    stockChanged();
    return app;
  }
  /** The same number once more: a correction of its own against the present state. `isStopped`: that state came beside input, so one press is stopped first. */
  async function correctAgain({ user, server, booking: state }: Awaited<ReturnType<typeof lostAndChanged>>, [, , field, value]: Again, isStopped: boolean) {
    await fireEvent.update(field(), value);
    await pageBecomes(() => expect(effect()).not.toEqual([]));
    await said('What you have entered now would be booked in addition.');
    await because(user);
    if (isStopped) {
      await correct(user);
      await said(CHANGED);
      expect(bookingsTo(server, CORRECTIONS)).toHaveLength(1);
    }
    await correct(user);
    await confirmation(/corrected|changed/);
    const [first, last] = [bookingsTo(server, CORRECTIONS)[0], bookingsTo(server, CORRECTIONS).at(-1)];
    expect(last?.headers.get('Idempotency-Key')).not.toBe(first?.headers.get('Idempotency-Key'));
    expect(await sent(last)).toMatchObject({ lines: [{ version: 9 }] });
    expect(state.transactions).toHaveLength(2);
  }

  it.each(AGAIN)('D59, D66: "%s" after a lost answer and a change by others that the page has read, another value and the same one again: a correction of its own against the state shown', async (...one) => {
    const app = await lostAndChanged(one);
    const [, , field, , other] = one;
    await said('What you have entered now would be booked in addition.');
    await fireEvent.update(field(), other);
    await pageBecomes(() => expect(effect()).not.toEqual([]));
    await correctAgain(app, one, true);
  });

  it.each(AGAIN)('D59, D66: "%s" after a lost answer and a change by others, everything taken back: the form takes the present state by itself, the same value is a correction of its own', async (...one) => {
    const app = await lostAndChanged(one);
    const [, , field, , , before] = one;
    await app.user.selectOptions(reason(), 'Please choose');
    await fireEvent.update(field(), before);
    await said('What you have entered now would be booked in addition.');
    await correctAgain(app, one, false);
  });

  it('D54, D59, FM-CH-1: a lost due date that has moved "chill from" along, then the date of before: the form holds what is there now, and a press is a correction of its own against that', async () => {
    const { user, server, booking: state } = await renderEntries();
    loseAnswers(server, CORRECTIONS);
    await openFromMenu(user, MILK, 'Change due date');
    await fireEvent.update(due(), '2027-01-10');
    await pageBecomes(() => expect(effect().join()).toContain('Chill from'));
    await because(user);
    await correct(user);
    await said('Nobody knows whether this was booked.');
    expect(entry(state, 101).chillFrom).toBe('2027-01-08');
    await said('What you have entered now would be booked in addition.');
    await fireEvent.update(due(), '2026-12-20');
    await said('Due date: 01/10/2027 before, 12/20/2026 afterwards');
    await correct(user);
    await said(CHANGED);
    await correct(user);
    await confirmation(/^Due date changed: /);
    expect(state.transactions).toHaveLength(2);
    const [first, second] = bookingsTo(server, CORRECTIONS);
    expect(second?.headers.get('Idempotency-Key')).not.toBe(first?.headers.get('Idempotency-Key'));
    expect(await sent(second)).toMatchObject({ lines: [{ version: 4, dueDate: '2026-12-20' }] });
  });

  it('D59: what was said of an input before is not shown while the server is asked; a failure can be tried again', async () => {
    let previews: HeldRequests | undefined;
    let isDown = false;
    const { user } = await renderEntries({ arrange: (_state, fake) => {
      const answer = fake.handlerFor('POST', CORRECTIONS);
      fake.on('POST', CORRECTIONS, (request) => (isDown ? problem(500, 'INTERNAL_ERROR') : answer(request)));
      previews = holdBookings(fake, CORRECTIONS, 'preview');
    } });
    await openFromMenu(user, MILK, 'Correct amount');
    await user.type(counted(), '8');
    await said('992 ml less than recorded');
    previews?.arm();
    await user.type(counted(), '0');
    await pageBecomes(() => expect(previews?.waiting).toHaveLength(1));
    expect(effect()).toEqual([]);
    previews?.waiting[0]?.();
    await said('920 ml less than recorded');
    isDown = true;
    await user.type(counted(), '0');
    await pageBecomes(() => expect(previews?.waiting).toHaveLength(2));
    previews?.waiting[1]?.();
    await said('What would be booked could not be determined.');
    expect(counted()).toHaveValue('800');
  });

  it('Q-UX-1, W04.4: Enter books nothing, a scan changes nothing, Escape asks; then the focus is back at the menu', async () => {
    const { user, server } = await renderEntries();
    const box = await openFromMenu(user, MILK, 'Correct amount');
    await pageBecomes(() => expect(counted()).toHaveFocus());
    keys.likePerson();
    await user.keyboard('8{Enter}');
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    await said('The scanned code 4001234567893 was not used');
    expect(counted()).toHaveValue('8');
    expect(bookingsTo(server, CORRECTIONS)).toHaveLength(0);
    keys.likePerson();
    await user.keyboard('{Escape}');
    await discardInput(user);
    await removed(box);
    await pageBecomes(() => expect(screen.getByRole('button', { name: named(`Actions for ${MILK}`) })).toHaveFocus());
  });

  it('W03.7: without the permission to book there is no menu', async () => {
    await renderStockForBooking({ permissions: READER });
    expect(screen.queryByRole('button', { name: /^Actions for/ })).toBeNull();
  });

  it('Q-I18N: in German', async () => {
    const { user } = await renderEntries({ german: true });
    await chooseFrom(user, await onPage(() => screen.queryAllByRole('button', { name: /^Aktionen für Milk, 1.000/ })[0] ?? null), 'Menge korrigieren');
    await openedDialog('Menge korrigieren');
    await user.type(dialog().getByRole('textbox', { name: 'Gezählte Menge' }), '999,5');
    await said('Menge: vorher 1.000 ml, danach 999,5 ml');
    await said('0,5 ml weniger als verzeichnet');
  });
});
