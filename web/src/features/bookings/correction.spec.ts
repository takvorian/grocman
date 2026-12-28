import { screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { StockEntryResponse } from '@/api';
import { stockChanged } from '@/shared/booking';
import {
  confirmation, discardInput, effectOf, openedDialog, openFromMenu, renderEntries, renderStockForBooking, said,
} from '@/test/booking/bookingPages';
import { bookingsTo, entriesOf, loseAnswers, reversalOf, type BookingState } from '@/test/booking/bookingServer';
import { CORRECTIONS } from '@/test/booking/entryServer';
import { holdBookings, type HeldRequests } from '@/test/booking/heldBookings';
import { onPage, pageBecomes, removed } from '@/test/events';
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
    const [of] = state.stock.products;
    of?.entries.filter(({ entry: { id } }) => id === 101).forEach((one) => {
      of.entries.splice(of.entries.indexOf(one), 1);
      state.closed.set(101, { of, entry: one });
    });
    await correct(user);
    await said('used up');
    await pageBecomes(() => expect(dialog().queryByRole('textbox', { name: 'Counted amount' })).toBeNull());
    await pageBecomes(() => expect(box).toContainElement(document.activeElement as HTMLElement));
    expect(state.transactions).toHaveLength(0);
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

describe('sending a correction (FM-BK-6, D54, D66)', () => {
  it('FM-BK-6, D54: after a lost answer the same input repeats the same request; corrected once', async () => {
    const { user, server, booking: state } = await renderEntries();
    loseAnswers(server, CORRECTIONS);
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
