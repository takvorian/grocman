import { screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { StockEntryResponse } from '@/api';
import { stockChanged } from '@/shared/booking';
import {
  changeAndChangeBack, chooseProduct, chooseWithKeys, confirmation, confirmed, deactivate, discardInput, effectOf,
  entryRadios, expectRepetition, openFromMenu, pressButton, renderBooking, renderEntries, said, tabTo, UNDOER,
} from '@/test/booking/bookingPages';
import { bookingsTo, ENTRIES, entriesOf, isBooking, loseAnswers, reversalOf, useUp, type BookingState } from '@/test/booking/bookingServer';
import { holdBookings, type HeldRequests } from '@/test/booking/heldBookings';
import { STATE_CHANGES, type StateChangesState } from '@/test/booking/stateChangeServer';
import { onPage, pageBecomes, removed } from '@/test/events';
import type { FakeServer } from '@/test/fakeServer';
import { LOCATIONS_PATH } from '@/test/locations/locationsServer';
import { problem, serverText } from '@/test/masterData/masterDataServer';
import { closeMenu, openMenu, plain, replace, sent, type User } from '@/test/pageActions';
import { simulateKeys } from '@/test/products/scannerKeys';
import { transition, TRANSITIONS_PATH } from '@/test/states/transitionsServer';
import { named, READER } from '@/test/stock/stockPages';
import { stockedEntry, STOCK_PATH } from '@/test/stock/stockServer';

const PAGE = '/bookings/state-change';
const keys = simulateKeys();
const MILK = 'Milk, 1,000 ml, Fridge, purchased 12/14/2026, ALDI, due 12/20/2026';
/** Of the dialog; the page behind it has fields of the same names. */
const form = () => within(screen.queryByRole('dialog') ?? document.body);
const actions = () => within(screen.getByRole('radiogroup', { name: 'Action' })).getAllByRole('radio');
const action = (name: string) => screen.queryByRole('radio', { name: new RegExp(`^\\s*${name} →`) }) as HTMLElement;
const whole = () => screen.getByRole('checkbox', { name: 'The whole entry' });
const amount = () => screen.getByRole('textbox', { name: 'Amount' });
const result = () => within(screen.getByRole('group', { name: 'Resulting amount' })).getByRole('textbox');
const resultUnit = () => within(screen.getByRole('group', { name: 'Resulting amount' })).getByRole('combobox');
const location = () => form().getByRole('combobox', { name: 'Location' });
const due = () => form().getByLabelText('Due date');
const chill = () => form().getByLabelText('Chill from');
const freezeAnyway = () => screen.queryByRole('checkbox', { name: 'Freeze it anyway' });
const effect = () => effectOf('What the state change does');
const book = (user: User) => user.click(within(screen.queryByRole('dialog') ?? document.body).getByRole('button', { name: 'Change state' }));
const booked = async (server: FakeServer) => sent(bookingsTo(server, STATE_CHANGES).at(-1));
const DONE = 'State changed: 950 ml Milk (cooked)';
/** Milk is there once, so the entry and its only action are chosen at once. */
const oneMilk = (state: BookingState): void => {
  state.stock.products[0]?.entries.splice(1);
};
const milk = (state: BookingState) => entriesOf(state).find(({ id }) => id === 101) as StockEntryResponse;
/** The page with the only entry of Milk and what "Cook" makes of it. */
async function renderMilk(arrange: (state: BookingState, server: FakeServer, changes: StateChangesState) => void = () => undefined) {
  const app = await renderBooking(PAGE, { arrange: (state, server, changes) => {
    oneMilk(state);
    arrange(state, server, changes);
  } });
  await chooseProduct(app.user, 'Milk');
  await pageBecomes(() => expect(entryRadios()[0]).toBeChecked());
  return app;
}
const noneMaintained = (where: string) => pageBecomes(() => expect(document.body).toHaveTextContent(`No state change is maintained for this product ${where}.`));
const proposed = () => pageBecomes(() => expect(result()).toHaveValue('950'));

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], shouldAdvanceTime: true, now: new Date('2026-12-26T12:00:00Z') });
});
afterEach(() => {
  vi.useRealTimers();
});

describe('the state change (W20.4, FM-BK-15, FM-ST-4)', () => {
  it('W20.4, W00.2: the only action is chosen; amount, location and due date of the transition are proposed and booked as shown', async () => {
    const { user, server, state } = await renderMilk();
    expect(screen.getByRole('heading', { level: 1, name: 'Change state' })).toBeInTheDocument();
    await proposed();
    expect(actions().map((radio) => radio.closest('label')?.textContent.trim())).toEqual(['Cook → cooked']);
    expect(actions()[0]).toBeChecked();
    expect(result()).toHaveAccessibleDescription('Proposed');
    expect(location()).toHaveDisplayValue('Freezer');
    expect(due()).toHaveValue('2026-12-29');
    expect(effect()).toEqual(['Changes the whole entry: 1,000 ml become 950 ml, cooked', 'Value of the result: €1.19 (€0.0013 per ml)', 'Moves it from Fridge to Freezer',
      'It is frozen by this', 'Due date: 12/20/2026 before, 12/29/2026 afterwards', 'Chill from: none before, 12/27/2026 afterwards']);
    await book(user);
    await confirmation(DONE);
    expect(confirmed()).toBe(DONE);
    expect(await booked(server)).toEqual({ useDefaults: false, lines: [{ stockEntryId: 101, version: 3, actionId: 1, locationId: 2, dueDate: '2026-12-29', chillFrom: '2026-12-27', resultAmount: { amount: 950, unit: '3' } }] });
    expect(milk(state)).toMatchObject({ state: { name: 'cooked' }, stockAmount: { amount: 950 }, value: 1.19 });
    expect(screen.getByRole('searchbox')).toHaveFocus();
  });

  it('FM-ST-4: a part becomes an entry of its own; what stays is said; an amount, a date and a place of the user are booked with the head', async () => {
    const { user, server, state } = await renderMilk();
    await user.click(whole());
    await user.type(amount(), '400');
    await pageBecomes(() => expect(result()).toHaveValue('380'));
    await replace(user, result(), '300');
    await user.selectOptions(location(), 'Pantry');
    await user.clear(due());
    await user.type(due(), '2026-12-31');
    await said('400 ml become an entry of its own: 300 ml, cooked');
    await said('600 ml stay as they are in: Fridge');
    await said('Value of the result: €0.476');
    await user.selectOptions(screen.getByRole('combobox', { name: 'Key' }), 'For the week');
    await user.type(screen.getByRole('textbox', { name: 'Note' }), 'soup');
    await user.type(screen.getByLabelText('Time'), '2026-12-25T18:30');
    await book(user);
    await confirmation('State changed: 300 ml Milk');
    expect(confirmed(), 'W00.8: what came out, not the 400 ml that went in').toBe('State changed: 300 ml Milk (cooked)');
    expect(await booked(server)).toEqual({ useDefaults: false, keyId: 83, note: 'soup', occurredAt: '2026-12-25T17:30:00.000Z', lines: [{ stockEntryId: 101, version: 3, actionId: 1, amount: 400,
      unit: '3', locationId: 3, dueDate: '2026-12-31', chillFrom: '2026-12-29', resultAmount: { amount: 300, unit: '3' } }] });
    expect(state.stock.products[0]?.entries.map(({ entry }) => [entry.stockAmount.amount, entry.state?.name])).toEqual([[600, undefined], [300, 'cooked']]);
  });

  it('W20.4: in another unit the user says what comes out; nothing is converted here', async () => {
    const { user, server } = await renderMilk();
    await proposed();
    await user.selectOptions(resultUnit(), 'Package (pack)');
    await pageBecomes(() => expect(result()).toHaveValue(''));
    await book(user);
    expect(result()).toBeInvalid();
    expect(bookingsTo(server, STATE_CHANGES)).toHaveLength(0);
    await user.type(result(), '0.5');
    await said('Changes the whole entry: 1,000 ml become 500 ml, cooked');
    await book(user);
    await confirmation('State changed: 500 ml Milk');
    expect(await booked(server)).toMatchObject({ lines: [{ resultAmount: { amount: 0.5, unit: '4' } }] });
  });

  it('W20.4, D57: an emptied due date leaves that of the entry, and the effect says what is booked', async () => {
    const { user, server } = await renderMilk();
    await proposed();
    await user.clear(due());
    expect(due()).toHaveAccessibleDescription('Empty: the entry keeps its due date');
    await pageBecomes(() => expect(effect()).toEqual(['Changes the whole entry: 1,000 ml become 950 ml, cooked', 'Value of the result: €1.19 (€0.0013 per ml)',
      'Moves it from Fridge to Freezer', 'It is frozen by this']));
    await book(user);
    await confirmation(DONE);
    expect((await booked(server) as { lines: object[] }).lines[0]).not.toHaveProperty('dueDate');
  });

  it('W20.4, FM-CH-1, D62: the day to chill from is proposed, set and emptied, and booked as shown', async () => {
    const { user, server, state } = await renderMilk((household) => { milk(household).chillFrom = '2026-12-18'; });
    await pageBecomes(() => expect(chill()).toHaveValue('2026-12-27'));
    expect(chill()).toHaveAccessibleDescription('Proposed');
    await user.clear(chill());
    expect(chill()).toHaveAccessibleDescription('Empty: no day to chill from');
    await said('Chill from: 12/18/2026 before, none afterwards');
    expect(due()).toHaveValue('2026-12-29'); // the other proposals stay
    await book(user);
    await confirmation(DONE);
    expect(await booked(server)).toMatchObject({ lines: [{ dueDate: '2026-12-29', leaveEmpty: ['CHILL_FROM'] }] });
    expect(milk(state)).not.toHaveProperty('chillFrom');
  });

  it('W20.4, FM-CH-1: a day of the user is booked, whatever the due date becomes', async () => {
    const { user, server } = await renderMilk();
    await pageBecomes(() => expect(chill()).toHaveValue('2026-12-27'));
    await replace(user, chill(), '2026-12-28');
    await replace(user, due(), '2026-12-31');
    await said('Chill from: none before, 12/28/2026 afterwards');
    await book(user);
    await confirmation(DONE);
    expect(await booked(server)).toMatchObject({ lines: [{ dueDate: '2026-12-31', chillFrom: '2026-12-28' }] });
  });

  it('FM-ST-4: what was opened counts as unopened, and stock without a price has no value', async () => {
    await renderMilk((state) => {
      milk(state).opened = true;
      delete milk(state).value;
    });
    await said('The result counts as unopened');
    await said('This stock entry has no price, so what becomes of it has no price and no value either.');
    expect(effect().join()).not.toContain('Value');
  });

  it('D35, D61 (m): what never expires has a due date here only where the transition has days of its own', async () => {
    const { user } = await renderBooking(PAGE, { arrange: (state, _server, { transitions }) => {
      state.details[1] = { ...state.details[1], neverExpires: true };
      state.details[2] = { ...state.details[2], neverExpires: true };
      delete milk(state).dueDate;
      transitions.push(transition(44, 2, 1, 1));
    } });
    await chooseProduct(user, 'Flour');
    await user.click(screen.getByRole('radio', { name: /Pantry/ }));
    await said('Changes the whole entry');
    expect(screen.queryByLabelText('Due date')).toBeNull();
    await user.click(screen.getByRole('button', { name: 'Choose another product' }));
    await discardInput(user);
    await chooseProduct(user, 'Milk');
    await user.click(screen.getByRole('radio', { name: /ALDI/ }));
    await pageBecomes(() => expect(due()).toHaveValue('2026-12-29'));
  });

  it('D35, Q-UX-1: the due date of what never expires is typed through, while the server is asked again and when it cannot be asked', async () => {
    let isDown = false;
    let previews: HeldRequests | undefined;
    const { user, server } = await renderMilk((state, fake) => {
      state.details[1] = { ...state.details[1], neverExpires: true };
      delete milk(state).dueDate;
      const answer = fake.handlerFor('POST', STATE_CHANGES);
      fake.on('POST', STATE_CHANGES, (request) => (isDown ? problem(503, 'UNAVAILABLE') : answer(request)));
      previews = holdBookings(fake, STATE_CHANGES, 'preview');
    });
    await pageBecomes(() => expect(due()).toHaveValue('2026-12-29'));
    const field = due();
    previews?.arm();
    isDown = true;
    await user.clear(field);
    expect(field).toHaveFocus();
    await pageBecomes(() => expect(previews?.waiting).toHaveLength(1));
    await user.type(field, '2026-12-31');
    expect(due()).toBe(field);
    expect(field).toHaveFocus();
    await pageBecomes(() => expect(previews?.waiting).toHaveLength(2));
    previews?.waiting.forEach((answer) => answer());
    await said('What would be booked could not be determined.');
    expect(due()).toBe(field);
    expect(field).toHaveValue('2026-12-31');
    isDown = false;
    const press = book(user);
    await pageBecomes(() => expect(previews?.waiting).toHaveLength(3));
    previews?.waiting[2]?.();
    await press;
    await said('Changed: Chill from.'); // it follows the date, which no answer had shown
    await pageBecomes(() => expect(chill()).toHaveValue('2026-12-29'));
    await book(user);
    await confirmation(DONE);
    expect(await booked(server)).toMatchObject({ lines: [{ dueDate: '2026-12-31' }] });
  });

  it('D35, Q-UX-1: the due date is typed through also when neither the state changes maintained nor what would be booked can be read', async () => {
    let isDown = false;
    let previews: HeldRequests | undefined;
    const { user } = await renderEntries({ arrange: (state, fake) => {
      state.details[1] = { ...state.details[1], neverExpires: true };
      delete milk(state).dueDate;
      fake.on('GET', TRANSITIONS_PATH, () => problem(503, 'UNAVAILABLE'));
      const answer = fake.handlerFor('POST', STATE_CHANGES);
      fake.on('POST', STATE_CHANGES, (request) => (isDown ? problem(503, 'UNAVAILABLE') : answer(request)));
      previews = holdBookings(fake, STATE_CHANGES, 'preview');
    } });
    await openFromMenu(user, 'Milk, 1,000 ml, Fridge, purchased 12/14/2026, ALDI', 'Cook', 'Change state');
    await said('The possible state changes could not be loaded.');
    await pageBecomes(() => expect(due()).toHaveValue('2026-12-29'));
    const field = due();
    previews?.arm();
    isDown = true;
    await user.clear(field);
    await pageBecomes(() => expect(previews?.waiting).toHaveLength(1));
    expect(due()).toBe(field);
    previews?.waiting[0]?.();
    await said('What would be booked could not be determined.'); // nobody says any more what the action does with the date
    expect(due()).toBe(field);
    expect(field).toHaveFocus();
  });

  it('D35: without any preview the state change itself says that there is a due date', async () => {
    await renderMilk((state, fake) => {
      state.details[1] = { ...state.details[1], neverExpires: true };
      delete milk(state).dueDate;
      fake.on('POST', STATE_CHANGES, () => problem(503, 'UNAVAILABLE'));
    });
    await said('What would be booked could not be determined.');
    expect(due()).toHaveValue('');
  });

  it('D35: a date entered for one action goes with its field when another action keeps the due date', async () => {
    const { user, server } = await renderMilk((state, _server, { transitions }) => {
      state.details[1] = { ...state.details[1], neverExpires: true };
      delete milk(state).dueDate;
      transitions.push(transition(44, 1, 2, 2));
    });
    await user.click(await onPage(() => action('Cook')));
    await pageBecomes(() => expect(due()).toHaveValue('2026-12-29'));
    await replace(user, due(), '2026-12-31');
    await user.click(action('Thaw'));
    expect(screen.queryByLabelText('Due date')).toBeNull();
    await said('become 1,000 ml, thawed');
    await book(user);
    await confirmation('State changed: 1,000 ml Milk');
    expect((await booked(server) as { lines: object[] }).lines[0]).not.toHaveProperty('dueDate');
  });

  it('W20.4, D66: with an emptied due date another action or entry still brings its own location, and it is booked', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: (state, _server, { transitions }) => {
      transitions.push(transition(44, 1, 2, 2, { targetLocationId: 3 }));
      state.stock.products[0]?.entries.push(stockedEntry(108, { id: 1, name: 'Milk' }, 'Pantry', { amount: 200, unit: milk(state).stockAmount.unit }, { value: 0.2 }));
    } });
    await chooseProduct(user, 'Milk');
    await user.click(screen.getByRole('radio', { name: /ALDI/ }));
    await user.click(await onPage(() => action('Cook')));
    await proposed();
    await user.clear(due());
    await pageBecomes(() => expect(effect()).toContain('Moves it from Fridge to Freezer'));
    await user.click(action('Thaw'));
    await pageBecomes(() => expect(location()).toHaveDisplayValue('Pantry'));
    await said('Moves it from Fridge to Pantry');
    await user.click(within(screen.getByRole('radiogroup', { name: 'Stock entry' })).getByRole('radio', { name: /200\sml/ }));
    await user.click(await onPage(() => action('Cook')));
    await pageBecomes(() => expect(location()).toHaveDisplayValue('Freezer'));
    await said('Moves it from Pantry to Freezer');
    expect(due()).toHaveValue('');
    await book(user);
    await confirmation('State changed: 190 ml Milk');
    expect(await booked(server)).toMatchObject({ useDefaults: false, lines: [{ stockEntryId: 108, actionId: 1, locationId: 2 }] });
  });

  it('FM-L-1: the inactive location the entry is in already can stay', async () => {
    const { user, server } = await renderMilk((_state, fake, { transitions }) => {
      deactivate(fake, LOCATIONS_PATH, 1);
      delete transitions[0]?.targetLocationId;
    });
    await proposed();
    expect(location()).toHaveDisplayValue('Fridge (inactive)');
    await book(user);
    await confirmation(DONE);
    expect(await booked(server)).toMatchObject({ lines: [{ locationId: 1 }] });
  });

  it('FM-BK-12: what is not meant for freezing needs the confirmation, which another location takes back', async () => {
    const { user, server } = await renderMilk((state) => { state.details[1] = { ...state.details[1], freezable: false }; });
    await pageBecomes(() => expect(freezeAnyway()).toBeInTheDocument());
    await proposed();
    await book(user);
    expect(freezeAnyway()).toBeInvalid();
    expect(freezeAnyway()).toHaveFocus();
    await user.click(freezeAnyway() as HTMLElement);
    await user.selectOptions(location(), 'Fridge');
    expect(freezeAnyway()).toBeNull();
    await user.selectOptions(location(), 'Freezer');
    await pageBecomes(() => expect(freezeAnyway()).not.toBeChecked());
    await user.click(freezeAnyway() as HTMLElement);
    await said('It is frozen by this');
    await book(user);
    await confirmation(DONE);
    expect(await booked(server)).toMatchObject({ lines: [{ locationId: 2, confirmNotFreezable: true }] });
  });
});

describe('the actions there are (FM-ST-3)', () => {
  it('FM-ST-3, D61 (k): only those for the state of the entry; one that is inactive or leads to an inactive state cannot be chosen and says why', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: (_state, _server, { transitions }) => {
      transitions.push(transition(40, 1, 3, 4), transition(41, 1, 4, 1), transition(42, 1, 2, 2), transition(43, 2, 2, 2));
    } });
    await chooseProduct(user, 'Milk');
    expect(screen.queryByRole('radiogroup', { name: 'Action' })).toBeNull();
    await user.click(entryRadios()[0] as HTMLElement);
    await pageBecomes(() => expect(actions().map((radio) => radio.closest('label')?.textContent.replace(/\s+/g, ' ').trim())).toEqual(
      ['Bless → cooked', 'Cook → cooked', 'Pickle → pickled', 'Thaw → thawed']));
    expect(action('Bless')).toHaveAccessibleDescription('Not possible: the action is inactive');
    expect(action('Pickle')).toHaveAccessibleDescription('Not possible: the state "pickled" is inactive');
    expect(action('Cook')).not.toHaveAccessibleDescription();
    expect(actions().map((radio) => (radio as HTMLInputElement).disabled)).toEqual([true, false, true, false]);
    expect(server.requestsTo('GET', '/api/v1/actions')).toHaveLength(0); // the transitions say it themselves
    expect(server.requestsTo('GET', '/api/v1/states')).toHaveLength(0);
    expect(actions().filter((radio) => (radio as HTMLInputElement).checked)).toEqual([]); // two: the user chooses
    await book(user);
    await pageBecomes(() => expect(screen.getByRole('radiogroup', { name: 'Action' })).toHaveAttribute('aria-invalid', 'true'));
    expect(action('Cook')).toHaveFocus(); // the first that can be chosen
  });

  it('FM-ST-3, D61 (k): the only one that can be booked is chosen; with none the reason is there and nothing can be booked', async () => {
    const { user } = await renderBooking(PAGE, { arrange: (_state, _server, { states, transitions }) => {
      transitions.push(transition(40, 1, 4, 1), transition(43, 2, 4, 1));
      expect(states.actions.find(({ id }) => id === 4)?.active).toBe(false);
    } });
    await chooseProduct(user, 'Milk');
    await user.click(entryRadios()[0] as HTMLElement);
    await pageBecomes(() => expect(action('Cook')).toBeChecked());
    await user.click(screen.getByRole('button', { name: 'Choose another product' }));
    await discardInput(user);
    await chooseProduct(user, 'Flour');
    await user.click(screen.getByRole('radio', { name: /Pantry/ }));
    await said('Not possible: the action is inactive');
    expect(actions()).toHaveLength(1);
    expect(actions()[0]).toBeDisabled();
    expect(screen.queryByRole('button', { name: 'Change state' })).toBeNull();
  });

  it('W20.4, D47: an inactive location a state change leads to is said; the stock stays where it is and can still be changed', async () => {
    const { user, server } = await renderMilk((_state, _server, { transitions }) => { (transitions[0] as { targetLocationId?: number }).targetLocationId = 4; });
    await said('The location "Café shelf" it leads to is inactive: the stock stays where it is unless you choose another location');
    await proposed();
    expect(actions()[0]).toBeEnabled();
    expect(location()).toHaveDisplayValue('Fridge');
    await book(user);
    await confirmation(DONE);
    expect(await booked(server)).toMatchObject({ lines: [{ locationId: 1 }] });
  });

  it('W20.4, W09.2: without any the form says so and leads to where they are maintained; nothing can be booked', async () => {
    const { user, server } = await renderBooking(PAGE);
    await chooseProduct(user, 'Flour');
    await user.click(screen.getByRole('radio', { name: /cooked/ }));
    await noneMaintained('in the state "cooked"');
    expect(screen.getByRole('link', { name: 'Maintain state changes' })).toHaveAttribute('href', expect.stringContaining('states'));
    expect(screen.queryByRole('button', { name: 'Change state' })).toBeNull();
    await user.click(screen.getByRole('radio', { name: /Pantry/ }));
    await noneMaintained('without a state');
    expect(server.requestsTo('POST', STATE_CHANGES)).toHaveLength(0);
  });

  it('W20.4: who may not open that page is told its name', async () => {
    const { user } = await renderBooking(PAGE, { permissions: UNDOER.filter((permission) => permission !== 'MASTERDATA_READ') });
    await chooseProduct(user, 'Flour');
    await user.click(screen.getByRole('radio', { name: /Pantry/ }));
    await pageBecomes(() => expect(document.body).toHaveTextContent('State changes are maintained on the page "Actions & states".'));
    expect(screen.queryByRole('link', { name: 'Maintain state changes' })).toBeNull();
  });

  it('FM-ST-3: state changes that cannot be read are said, and read again on request', async () => {
    let isDown = true;
    await renderBooking(PAGE, { arrange: (state, server) => {
      oneMilk(state);
      const answer = server.handlerFor('GET', TRANSITIONS_PATH);
      server.on('GET', TRANSITIONS_PATH, (request) => (isDown ? problem(503, 'UNAVAILABLE') : answer(request)));
    } }).then(async ({ user }) => {
      await chooseProduct(user, 'Milk');
      await said('The possible state changes could not be loaded.');
      expect(screen.queryByText(/No state change is maintained/)).toBeNull();
      isDown = false;
      await pressButton(user, 'Try again');
      await proposed();
    });
  });

  it('FM-ST-3: a state change deleted meanwhile is refused; the actions are read again and the form says that there is none', async () => {
    let changes: StateChangesState | undefined;
    const { user, state, server } = await renderMilk((_state, _server, maintained) => { changes = maintained; });
    await proposed();
    changes?.transitions.splice(0);
    await book(user);
    await noneMaintained('without a state');
    expect(document.body).not.toHaveFocus();
    expect(server.requestsTo('GET', TRANSITIONS_PATH).length).toBeGreaterThan(1);
    expect(state.transactions).toHaveLength(0);
  });
});

describe('what is refused (FM-BK-15, D61)', () => {
  it('W20.4: a location deactivated meanwhile is refused at its field and shown as inactive', async () => {
    const { user, server, state } = await renderMilk();
    await proposed();
    deactivate(server, LOCATIONS_PATH, 2);
    await book(user);
    await pageBecomes(() => expect(location()).toBeInvalid());
    expect(location()).toHaveFocus();
    await pageBecomes(() => expect(location()).toHaveDisplayValue('Freezer (inactive)'));
    expect(state.transactions).toHaveLength(0);
  });

  it('FM-BK-15: more than the entry holds: said before booking, the available amount can be taken', async () => {
    const { user, server } = await renderMilk();
    await proposed();
    await user.click(whole());
    await user.type(amount(), '2000');
    await said('There is not that much left in this stock entry.');
    await replace(user, result(), '900');
    await book(user);
    await pageBecomes(() => expect(amount()).toBeInvalid());
    await pressButton(user, 'Use the available amount (1,000 ml)');
    expect(amount()).toHaveValue('1000');
    await said('Changes the whole entry');
    await book(user);
    await confirmation('State changed: 900 ml Milk (cooked)'); // W00.8: also of a whole entry whose amount was entered
    expect(await booked(server)).toMatchObject({ lines: [{ amount: 1000, resultAmount: { amount: 900 } }] });
  });

  it('D61: an amount from which nothing comes out is refused at the amount of the result', async () => {
    const { user, state } = await renderMilk((_state, _server, { transitions }) => { Object.assign(transitions[0] ?? {}, { yieldFactor: 0.0001 }); });
    await user.click(whole());
    await user.type(amount(), '0.1');
    await said('The resulting amount is too small or too large to be stored.');
    await book(user);
    expect(result()).toBeInvalid();
    expect(state.transactions).toHaveLength(0);
  });

  it('D61: a price per unit that cannot be stored is said at the amount of the result', async () => {
    const { user, state } = await renderMilk((state) => { milk(state).value = 99_999_999_999; });
    await proposed();
    await replace(user, result(), '0.0001');
    await book(user);
    await pageBecomes(() => expect(result()).toBeInvalid());
    expect(result()).toHaveFocus();
    expect(plain(result().closest('[role=group]')?.textContent)).toContain(serverText('server.validation.PRICE_OUT_OF_RANGE'));
    expect(state.transactions).toHaveLength(0);
  });

  it('D57: an entry used up meanwhile is refused, the choice read again, and the focus stays in the form', async () => {
    const { user, state } = await renderMilk();
    await proposed();
    useUp(state, 101);
    await book(user);
    await said('This stock entry');
    await pageBecomes(() => expect(screen.queryByRole('radiogroup', { name: 'Stock entry' })).toBeNull());
    expect(document.body).not.toHaveFocus();
    expect(state.transactions).toHaveLength(0);
  });
});

describe('proposals and lost answers (FM-BK-6, D54, D66)', () => {
  it('D66: pressed right after a change: what nobody has seen is shown and named first', async () => {
    const { user, server } = await renderMilk();
    await proposed();
    await user.click(whole());
    await user.type(amount(), '400');
    await book(user);
    await said('Please check them and book again. Changed: Resulting amount.');
    expect(bookingsTo(server, STATE_CHANGES)).toHaveLength(0);
    await pageBecomes(() => expect(result()).toHaveValue('380'));
    await book(user);
    await confirmation('State changed: 380 ml Milk (cooked)');
    expect(await booked(server)).toMatchObject({ lines: [{ resultAmount: { amount: 380 } }] });
  });

  it('D66: a preview that failed has shown nothing: what the server proposes at the press is shown first', async () => {
    let isDown = true;
    const { user, server } = await renderMilk((_state, fake) => {
      const answer = fake.handlerFor('POST', STATE_CHANGES);
      fake.on('POST', STATE_CHANGES, (request) => (isDown ? problem(503, 'UNAVAILABLE') : answer(request)));
    });
    await said('What would be booked could not be determined.');
    await user.type(result(), '900');
    await user.selectOptions(location(), 'Fridge');
    isDown = false;
    await book(user);
    await said('Please check them and book again. Changed: Due date, Chill from.');
    expect(bookingsTo(server, STATE_CHANGES)).toHaveLength(0);
    await pageBecomes(() => expect(due()).toHaveValue('2026-12-29'));
    await book(user);
    await confirmation('State changed: 900 ml Milk');
  });

  it('FM-BK-12, D66: into the freezer and pressed at once: the confirmation is asked for, nothing is sent', async () => {
    const { user, server } = await renderMilk((state) => { state.details[1] = { ...state.details[1], freezable: false }; });
    await proposed();
    await user.selectOptions(location(), 'Fridge');
    await pageBecomes(() => expect(effect()).toHaveLength(4));
    await user.selectOptions(location(), 'Freezer');
    expect(freezeAnyway()).toBeNull();
    await book(user);
    await said('Please check them and book again. Changed: Freeze it anyway.');
    expect(bookingsTo(server, STATE_CHANGES)).toHaveLength(0);
    await user.click(await onPage(freezeAnyway));
    await book(user);
    await confirmation(DONE);
  });

  it('W19: what was said of an input before is not shown while the server is asked', async () => {
    let previews: HeldRequests | undefined;
    const { user } = await renderMilk((_state, fake) => { previews = holdBookings(fake, STATE_CHANGES, 'preview'); });
    await said('It is frozen by this');
    previews?.arm();
    await user.selectOptions(location(), 'Pantry');
    await pageBecomes(() => expect(effect()).toEqual([]));
    await pageBecomes(() => expect(previews?.waiting).toHaveLength(1));
    previews?.waiting[0]?.();
    await said('Moves it from Fridge to Pantry');
  });

  it('FM-BK-6, D54: a lost answer, then the same again: changed once, with the same key and body', async () => {
    const { user, server, state } = await renderMilk((_state, fake) => { loseAnswers(fake, STATE_CHANGES); });
    await proposed();
    await book(user);
    await said('Nobody knows whether this was booked.');
    await book(user);
    await confirmation(DONE);
    const [first, second] = bookingsTo(server, STATE_CHANGES);
    expect(second?.headers.get('Idempotency-Key')).toBe(first?.headers.get('Idempotency-Key'));
    expect(await sent(second)).toEqual(await sent(first));
    expect(state.transactions).toHaveLength(1);
  });
});

describe('a lost answer, then another input or none (FM-BK-6, D54, D72)', () => {
  it('FM-BK-6, D54, D72: the input changed and changed back: the same request again; an input that differs is another with the present version', async () => {
    const { user, server, state } = await renderMilk((_state, fake) => { loseAnswers(fake, STATE_CHANGES); });
    await proposed();
    await user.click(whole());
    await user.type(amount(), '400');
    await pageBecomes(() => expect(result()).toHaveValue('380'));
    await book(user);
    await said('Nobody knows whether this was booked.');
    await pageBecomes(() => expect(entryRadios()[0]?.closest('label')).toHaveTextContent(/600\sml/));
    await changeAndChangeBack(user);
    loseAnswers(server, STATE_CHANGES); // once more
    await book(user);
    await said('Nobody knows whether this was booked.');
    await expectRepetition(server, STATE_CHANGES);
    expect(await booked(server)).toMatchObject({ lines: [{ version: 3 }] });
    expect(state.transactions).toHaveLength(1);
    await replace(user, amount(), '200');
    await pageBecomes(() => expect(result()).toHaveValue('190'));
    await book(user);
    await confirmation(/^State changed: /);
    expect(await booked(server)).toMatchObject({ lines: [{ version: 4, amount: 200 }] });
    expect(new Set(bookingsTo(server, STATE_CHANGES).map(({ headers }) => headers.get('Idempotency-Key'))).size).toBe(2);
    expect(state.transactions).toHaveLength(2);
  });
});

describe('the day to chill from nobody knows about (D62, D66)', () => {
  it('D62, D66: the preview fails: the booking sets the day, which the field says; the day of the entry stays', async () => {
    const { user, server, state } = await renderMilk((household, fake) => {
      milk(household).chillFrom = '2026-12-19';
      const answer = fake.handlerFor('POST', STATE_CHANGES);
      fake.on('POST', STATE_CHANGES, (request) => (isBooking(request) ? answer(request) : problem(503, 'UNAVAILABLE')));
    });
    await said('What would be booked could not be determined.');
    expect(chill()).toHaveValue('');
    expect(chill()).toHaveAccessibleDescription('Empty: the booking sets the day');
    await user.type(result(), '950');
    await user.selectOptions(location(), 'Fridge');
    await user.type(due(), '2026-12-20');
    await book(user);
    await said('whether the proposals fit your input could not be checked');
    await book(user);
    await confirmation(DONE);
    expect(((await booked(server)) as { lines: object[] }).lines[0]).not.toHaveProperty('leaveEmpty');
    expect(milk(state).chillFrom).toBe('2026-12-19');
  });

  it('D62: what an answer said of another entry is not said of this one: it is unknown again when the preview fails', async () => {
    let isDown = false;
    const { user, server } = await renderBooking(PAGE, { arrange: (state, fake) => {
      Object.assign(entriesOf(state).find(({ id }) => id === 102) as StockEntryResponse, { chillFrom: '2026-12-19' });
      state.details[1] = { ...state.details[1], chillMode: 'NONE' };
      const answer = fake.handlerFor('POST', STATE_CHANGES);
      fake.on('POST', STATE_CHANGES, (request) => (isDown && !isBooking(request) ? problem(503, 'UNAVAILABLE') : answer(request)));
    } });
    await chooseProduct(user, 'Milk');
    await user.click(entryRadios()[0] as HTMLElement);
    await pageBecomes(() => expect(chill()).toHaveAccessibleDescription('Empty: no day to chill from'));
    isDown = true;
    await user.click(entryRadios()[1] as HTMLElement);
    await pageBecomes(() => expect(chill()).toHaveAccessibleDescription('Empty: the booking sets the day'));
    await book(user);
    await said('whether the proposals fit your input could not be checked');
    await book(user);
    await confirmation(/^State changed: /);
    expect(((await booked(server)) as { lines: object[] }).lines[0]).not.toHaveProperty('leaveEmpty');
  });

  it('D62: the hint of a day known to be empty stays while the server is asked about the next input', async () => {
    let previews: HeldRequests | undefined;
    const { user } = await renderMilk((state, fake) => {
      state.details[1] = { ...state.details[1], chillMode: 'NONE' };
      previews = holdBookings(fake, STATE_CHANGES, 'preview');
    });
    await proposed();
    await pageBecomes(() => expect(chill()).toHaveAccessibleDescription('Empty: no day to chill from'));
    previews?.arm();
    await user.selectOptions(location(), 'Pantry');
    await pageBecomes(() => expect(previews?.waiting).toHaveLength(1));
    expect(effect()).toEqual([]);
    expect(chill()).toHaveAccessibleDescription('Empty: no day to chill from');
    previews?.waiting[0]?.();
    await said('Moves it from Fridge to Pantry');
    expect(chill()).toHaveAccessibleDescription('Empty: no day to chill from');
  });

  it('D62: a day the user has emptied stays so with another entry, also when the preview fails', async () => {
    let isDown = false;
    const { user, server } = await renderBooking(PAGE, { arrange: (household, fake) => {
      milk(household).chillFrom = '2026-12-19';
      household.details[1] = { ...household.details[1], chillMode: 'NONE' };
      const answer = fake.handlerFor('POST', STATE_CHANGES);
      fake.on('POST', STATE_CHANGES, (request) => (isDown && !isBooking(request) ? problem(503, 'UNAVAILABLE') : answer(request)));
    } });
    await chooseProduct(user, 'Milk');
    await user.click(entryRadios()[0] as HTMLElement);
    await pageBecomes(() => expect(chill()).toHaveValue('2026-12-19'));
    isDown = true;
    await user.clear(chill());
    await user.click(entryRadios()[1] as HTMLElement);
    await said('What would be booked could not be determined.');
    expect(chill()).toHaveAccessibleDescription('Empty: no day to chill from');
    await book(user);
    await said('whether the proposals fit your input could not be checked');
    await book(user);
    await pageBecomes(() => expect(bookingsTo(server, STATE_CHANGES)).toHaveLength(1));
    expect(await booked(server)).toMatchObject({ lines: [{ leaveEmpty: ['CHILL_FROM'] }] });
  });

  it('D62: a day the user has emptied is booked empty, also when the preview fails afterwards', async () => {
    let isDown = false;
    const { user, server } = await renderMilk((household, fake) => {
      milk(household).chillFrom = '2026-12-19';
      household.details[1] = { ...household.details[1], chillMode: 'NONE' };
      const answer = fake.handlerFor('POST', STATE_CHANGES);
      fake.on('POST', STATE_CHANGES, (request) => (isDown && !isBooking(request) ? problem(503, 'UNAVAILABLE') : answer(request)));
    });
    await pageBecomes(() => expect(chill()).toHaveValue('2026-12-19'));
    isDown = true;
    await user.clear(chill());
    await said('What would be booked could not be determined.');
    expect(chill()).toHaveAccessibleDescription('Empty: no day to chill from');
    await book(user);
    await said('whether the proposals fit your input could not be checked');
    await book(user);
    await confirmation(DONE);
    expect(await booked(server)).toMatchObject({ lines: [{ leaveEmpty: ['CHILL_FROM'] }] });
  });
});

describe('a lost answer, and the entry has its new state by then (FM-BK-6, D54, D35)', () => {
  it('FM-BK-6, D54, Q-UX-1: no action is maintained for the new state: the fields, the message and the focus stay with another input, too, and the repetition works', async () => {
    const { user, server, state } = await renderMilk((_state, fake) => { loseAnswers(fake, STATE_CHANGES); });
    await proposed();
    await book(user);
    await said('Nobody knows whether this was booked.');
    await pageBecomes(() => expect(entryRadios()[0]?.closest('label')).toHaveTextContent(/cooked/));
    const note = screen.getByRole('textbox', { name: 'Note' });
    await user.type(note, 'x');
    await said('What you have entered now would be booked in addition.');
    expect(note).toBeInTheDocument();
    expect(note).toHaveFocus();
    expect(actions()[0]).toBeChecked();
    expect(result()).toHaveValue('950');
    expect(screen.queryByText(/No state change is maintained/)).toBeNull();
    await user.clear(note);
    await said('If you book again without changing anything, it is not booked twice.');
    await book(user);
    await confirmation(DONE);
    await expectRepetition(server, STATE_CHANGES);
    expect(state.transactions).toHaveLength(1);
  });

  it('FM-BK-6, W20.4: the action that was offered stays only for the entry that was sent', async () => {
    const { user } = await renderBooking(PAGE, { arrange: (_state, fake) => { loseAnswers(fake, STATE_CHANGES); } }).then(async (app) => {
      await chooseProduct(app.user, 'Milk');
      return app;
    });
    await user.click(entryRadios()[0] as HTMLElement);
    await proposed();
    await book(user);
    await said('Nobody knows whether this was booked.');
    await pageBecomes(() => expect(entryRadios().filter((radio) => /cooked/.test(radio.closest('label')?.textContent ?? ''))).toHaveLength(1));
    const sentEntry = entryRadios().find((radio) => (radio as HTMLInputElement).checked) as HTMLElement;
    await user.click(entryRadios().find((radio) => radio !== sentEntry) as HTMLElement);
    await said('What you have entered now would be booked in addition.');
    expect(actions()[0]).toBeEnabled();
    await user.click(sentEntry);
    await pageBecomes(() => expect(actions()[0]).toBeEnabled()); // it can still be repeated
  });

  /** What never expires; "Cook" gives a date to fresh Milk and keeps that of cooked Milk. */
  async function renderLost(typed?: string) {
    const app = await renderMilk((state, fake, { transitions }) => {
      state.details[1] = { ...state.details[1], neverExpires: true };
      delete milk(state).dueDate;
      transitions.push(transition(44, 1, 1, 2, { fromStateId: 1 }));
      loseAnswers(fake, STATE_CHANGES);
    });
    await pageBecomes(() => expect(due()).toHaveValue('2026-12-29'));
    if (typed !== undefined) {
      await replace(app.user, due(), typed);
      await said(`none before, ${typed.slice(5, 7)}/${typed.slice(8)}/${typed.slice(0, 4)} afterwards`);
    }
    await book(app.user);
    await said('Nobody knows whether this was booked.');
    await pageBecomes(() => expect(entryRadios()[0]?.closest('label')).toHaveTextContent('cooked'));
    // the preview is about the new state by now, in which the action keeps the due date
    await said('become 950 ml, thawed');
    return app;
  }

  it.each([['typed', '2026-12-31'], ['proposed', undefined]])('D54: the due date, %s, stays on the page, and the same press again books nothing twice', async (_case, typed) => {
    const { user, server, state } = await renderLost(typed);
    expect(due()).toHaveValue(typed ?? '2026-12-29');
    expect(actions().map((radio) => radio.closest('label')?.textContent.trim())).toEqual(['Cook → cooked']);
    await book(user);
    await confirmation(DONE);
    const requests = bookingsTo(server, STATE_CHANGES);
    expect(requests).toHaveLength(2);
    expect(requests[1]?.headers.get('Idempotency-Key')).toBe(requests[0]?.headers.get('Idempotency-Key'));
    expect(await sent(requests[1])).toEqual(await sent(requests[0]));
    expect(await sent(requests[1])).toMatchObject({ lines: [{ dueDate: typed ?? '2026-12-29' }] });
    expect(state.transactions).toHaveLength(1);
  });

  it('D66, D75: what the form kept from the entry that was sent is never booked with another input unless the server has said what it does; the input that was sent is repeated', async () => {
    const { user, server, state } = await renderLost();
    const answer = server.handlerFor('POST', STATE_CHANGES);
    server.on('POST', STATE_CHANGES, (request) => (isBooking(request) ? answer(request) : problem(503, 'UNAVAILABLE')));
    await user.clear(due());
    await said('What would be booked could not be determined.');
    expect(actions().map((radio) => radio.closest('label')?.textContent.trim())).toEqual(['Cook → cooked']); // it would be thawed
    for (let press = 0; press < 3; press += 1) {
      await book(user);
      await said('This time nothing was booked: what would be booked could not be determined. Please try again.');
      await pageBecomes(() => expect(form().getByRole('button', { name: 'Change state' })).not.toHaveAttribute('aria-disabled', 'true'));
    }
    expect(bookingsTo(server, STATE_CHANGES)).toHaveLength(1);
    await user.type(due(), '2026-12-29');
    await said('If you book again without changing anything, it is not booked twice.');
    await book(user);
    await confirmation(DONE);
    await expectRepetition(server, STATE_CHANGES);
    expect(state.transactions).toHaveLength(1);
  });

  it('D66, D75: an answer that comes only with the press is shown first, and the next press books it', async () => {
    const { user, server } = await renderLost();
    const previews = holdBookings(server, STATE_CHANGES, 'preview');
    previews.arm();
    await user.selectOptions(location(), 'Pantry');
    await pageBecomes(() => expect(previews.waiting).toHaveLength(1));
    await book(user);
    previews.waiting[0]?.();
    await said('This time nothing was booked: what would be booked has only now been determined.');
    expect(bookingsTo(server, STATE_CHANGES)).toHaveLength(1);
    expect(effect().join()).toContain('thawed');
    await book(user);
    await confirmation('State changed: 950 ml Milk');
  });

  it('D66: another entry shows nothing that was kept: without a preview the second press books what is shown, as ever', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: (_state, fake) => { loseAnswers(fake, STATE_CHANGES); } });
    await chooseProduct(user, 'Milk');
    await user.click(entryRadios()[0] as HTMLElement);
    await proposed();
    await book(user);
    await said('Nobody knows whether this was booked.');
    await pageBecomes(() => expect(entryRadios().filter((radio) => /cooked/.test(radio.closest('label')?.textContent ?? ''))).toHaveLength(1));
    const answer = server.handlerFor('POST', STATE_CHANGES);
    server.on('POST', STATE_CHANGES, (request) => (isBooking(request) ? answer(request) : problem(503, 'UNAVAILABLE')));
    await user.click(entryRadios().find((radio) => !(radio as HTMLInputElement).checked) as HTMLElement);
    await said('What would be booked could not be determined.');
    await replace(user, result(), '400');
    await user.selectOptions(location(), 'Fridge');
    await book(user);
    await said('whether the proposals fit your input could not be checked');
    await book(user);
    await pageBecomes(() => expect(bookingsTo(server, STATE_CHANGES)).toHaveLength(2));
  });

  it('FM-BK-6, D54, D35: two bookings without an answer: the fields of the first one stay with its action, not with the other, and it is repeated', async () => {
    const { user, server, state } = await renderMilk((household, fake, { transitions }) => {
      household.details[1] = { ...household.details[1], neverExpires: true };
      delete milk(household).dueDate;
      transitions.push(transition(44, 1, 1, 2, { fromStateId: 1 }), transition(45, 1, 2, 2));
      const answer = fake.handlerFor('POST', STATE_CHANGES);
      fake.on('POST', STATE_CHANGES, (request) => (isBooking(request) ? Promise.reject(new TypeError('no connection')) : answer(request)));
    });
    await user.click(action('Cook'));
    await proposed();
    await pageBecomes(() => expect(due()).toHaveValue('2026-12-29'));
    await book(user);
    await said('Nobody knows whether this was booked.');
    await user.click(action('Thaw'));
    await pageBecomes(() => expect(form().queryByLabelText('Due date')).toBeNull());
    await said('become 1,000 ml, thawed');
    await pageBecomes(() => expect(result()).toHaveValue('1000'));
    await book(user);
    await pageBecomes(() => expect(bookingsTo(server, STATE_CHANGES)).toHaveLength(2));
    await said('Nobody knows whether this was booked.');
    Object.assign(milk(state), { state: { id: 1, name: 'cooked', color: '#7A3E8E' }, version: 9 });
    stockChanged();
    await pageBecomes(() => expect(entryRadios()[0]?.closest('label')).toHaveTextContent('cooked'));
    await user.click(action('Cook'));
    await said('become 1,000 ml, thawed'); // what it does now has no date of its own
    await pageBecomes(() => expect(location()).toHaveDisplayValue('Fridge'));
    await user.type(due(), '2026-12-29');
    await user.type(chill(), '2026-12-27');
    await replace(user, result(), '950');
    await user.selectOptions(location(), 'Freezer');
    await said('If you book again without changing anything, it is not booked twice.');
    await book(user);
    await pageBecomes(() => expect(bookingsTo(server, STATE_CHANGES)).toHaveLength(3));
    const [first, , third] = bookingsTo(server, STATE_CHANGES);
    expect(third?.headers.get('Idempotency-Key')).toBe(first?.headers.get('Idempotency-Key'));
    expect(await sent(third)).toEqual(await sent(first));
  });

  it('FM-BK-6, D54, D35: another input leaves the fields as they were sent, also where another action is maintained for the new state: what was sent can be entered again; else it is another booking', async () => {
    const { user, server } = await renderLost();
    await user.clear(due());
    await said('What you have entered now would be booked in addition.');
    await said('become 950 ml, thawed');
    expect(due()).toBeInTheDocument();
    expect(actions().map((radio) => radio.closest('label')?.textContent.trim())).toEqual(['Cook → cooked']);
    await user.type(due(), '2026-12-29');
    await said('If you book again without changing anything, it is not booked twice.');
    await user.clear(due());
    await said('What you have entered now would be booked in addition.');
    await said('become 950 ml, thawed'); // D66: what it does is on the page before it can be booked
    await book(user);
    await confirmation('State changed: 950 ml Milk');
    const [first, second] = bookingsTo(server, STATE_CHANGES);
    expect(second?.headers.get('Idempotency-Key')).not.toBe(first?.headers.get('Idempotency-Key'));
    expect((await sent(second) as { lines: object[] }).lines[0]).not.toHaveProperty('dueDate');
  });
});

describe('an entry somebody else changes (D59, D66)', () => {
  it('D59: it is said and shown, proposed anew, and booked by the next press; the input stays', async () => {
    const { user, server, state } = await renderMilk();
    await proposed();
    await user.selectOptions(location(), 'Pantry');
    await said('Moves it from Fridge to Pantry');
    Object.assign(milk(state), { stockAmount: { ...milk(state).stockAmount, amount: 800 }, version: 4 });
    await book(user);
    await said('the stock entry has changed in the meantime');
    expect(state.transactions).toHaveLength(0);
    expect(location()).toHaveDisplayValue('Pantry');
    await pageBecomes(() => expect(result()).toHaveValue('760'));
    await book(user);
    await confirmation('State changed: 760 ml Milk');
    expect(await Promise.all(bookingsTo(server, STATE_CHANGES).map(sent))).toMatchObject([{ lines: [{ version: 3 }] }, { lines: [{ version: 4 }] }]);
  });

  it('D72: a preview about an entry that has changed reads it again, which is said once, politely', async () => {
    const { user, server, state } = await renderMilk();
    await proposed();
    Object.assign(milk(state), { stockAmount: { ...milk(state).stockAmount, amount: 800 }, version: 4 });
    await user.selectOptions(location(), 'Pantry');
    await said('The stock entry has changed in the meantime. This is how it is now.');
    await said('Changes the whole entry: 800 ml become 760 ml');
    await book(user);
    await confirmation('State changed: 760 ml Milk');
    expect(bookingsTo(server, STATE_CHANGES)).toHaveLength(1);
  });

  it('D59: what was said of the entry before it changed is not shown, however long the server takes', async () => {
    let previews: HeldRequests | undefined;
    const { state } = await renderMilk((_state, fake) => { previews = holdBookings(fake, STATE_CHANGES, 'preview'); });
    await said('Changes the whole entry: 1,000 ml become 950 ml');
    previews?.arm();
    Object.assign(milk(state), { stockAmount: { ...milk(state).stockAmount, amount: 800 }, version: 4 });
    stockChanged();
    await pageBecomes(() => expect(entryRadios()[0]?.closest('label')).toHaveTextContent(/800\sml/));
    expect(effect()).toEqual([]);
    await pageBecomes(() => expect(previews?.waiting.length).toBeGreaterThan(0));
    previews?.waiting.forEach((answer) => answer());
  });

  it('FM-ST-3: an entry that got another state meanwhile has other actions', async () => {
    const { user, state } = await renderMilk();
    await proposed();
    Object.assign(milk(state), { state: { id: 3, name: 'sliced', color: '#F3C623' }, version: 4 });
    stockChanged();
    await pageBecomes(() => expect(actions().map((radio) => radio.closest('label')?.textContent.trim())).toEqual(['Thaw → thawed']));
    await said('become 1,000 ml, thawed');
    await book(user);
    await confirmation('State changed: 1,000 ml Milk');
  });

  it('D66: how it is now cannot be read: nothing is booked, also by the next press', async () => {
    const { user, server, state } = await renderMilk();
    await proposed();
    Object.assign(milk(state), { version: 4 });
    server.on('GET', ENTRIES, () => problem(503, 'UNAVAILABLE'));
    await book(user);
    await said('how it is now could not be loaded');
    await book(user);
    await said('whether the stock entry is still as shown could not be checked');
    expect(state.transactions).toHaveLength(0);
  });
});

describe('the dialog of the stock page (W03.3, W03.7)', () => {
  it('W03.3, W00.8: opened with entry and action; booked, the list is read again once, and undone', async () => {
    const { user, server, booking: state } = await renderEntries();
    const dialog = await openFromMenu(user, MILK, 'Cook', 'Change state');
    await pageBecomes(() => expect(actions()[0]).toBeChecked());
    await proposed();
    const reads = server.requestsTo('GET', STOCK_PATH).length;
    await book(user);
    await removed(dialog);
    await confirmation(DONE);
    await pageBecomes(() => expect(server.requestsTo('GET', STOCK_PATH)).toHaveLength(reads + 1));
    await pageBecomes(() => expect(document.body).not.toHaveFocus());
    await pressButton(user, 'Undo');
    await pageBecomes(() => expect(server.requestsTo('POST', reversalOf(501))).toHaveLength(1));
    await pageBecomes(() => expect(milk(state)).toMatchObject({ stockAmount: { amount: 1000 }, dueDate: '2026-12-20' }));
  });

  it('W20.4: a dialog given up after an input asks first and books nothing', async () => {
    const { user, server } = await renderEntries();
    const dialog = await openFromMenu(user, MILK, 'Cook', 'Change state');
    await proposed();
    await user.click(whole());
    await user.keyboard('{Escape}');
    await discardInput(user);
    await removed(dialog);
    expect(bookingsTo(server, STATE_CHANGES)).toHaveLength(0);
  });

  it('Q-UX-1: with the keyboard alone; Enter in a field books nothing', async () => {
    const { user, server } = await renderEntries();
    await openFromMenu(user, MILK, 'Cook', 'Change state');
    keys.likePerson();
    await proposed();
    await tabTo(user, whole);
    await user.keyboard(' ');
    await tabTo(user, amount);
    await user.keyboard('400{Enter}');
    expect(bookingsTo(server, STATE_CHANGES)).toHaveLength(0);
    await chooseWithKeys(user, location, 'Pantry');
    await said('Moves it from Fridge to Pantry');
    await tabTo(user, () => within(screen.getByRole('dialog')).getByRole('button', { name: 'Change state' }));
    await user.keyboard('{Enter}');
    await confirmation('State changed: 380 ml Milk (cooked)');
  });

  it('Q-SEC-7: without the permission to book there is no action', async () => {
    const { user } = await renderEntries({ permissions: READER });
    const menu = await openMenu(user, screen.getByRole('button', { name: named(`Actions for ${MILK}`) }));
    expect(within(menu).queryByRole('menuitem', { name: 'Cook' })).toBeNull();
    await closeMenu(user, menu);
  });

  it('Q-I18N-3: in German with German numbers and dates', async () => {
    const { user } = await renderBooking(PAGE, { german: true, arrange: (state) => { oneMilk(state); } });
    await user.type(screen.getByRole('searchbox'), 'Milk{Enter}');
    await said('Ändert den ganzen Satz: 1.000 ml werden zu 950 ml, cooked');
    await said('Fälligkeit: vorher 20.12.2026, danach 29.12.2026');
    await onPage(() => screen.queryByRole('button', { name: 'Zustand ändern' }));
  });
});
