import { screen, within } from '@testing-library/vue';
import { describe, expect, it } from 'vitest';
import type { BookingRequest } from '@/shared/booking';
import { withBookings } from '@/test/booking/testBookings';
import { onPage, pageBecomes, removed, routeIs } from '@/test/events';
import { chooseFrom, closeMenu, openMenu, plain, type User } from '@/test/pageActions';
import { BOOKER, buttonsOf, heads, named, READER, renderStock, rowOf, table } from '@/test/stock/stockPages';
import { COOKED, removeEntry, STOCK_PATH } from '@/test/stock/stockServer';

/** W03.3, W03.4, W03.7: the actions, whose dialogs stand for those of later packages. */
const MILK_ENTRY = 'Milk, 1,000 ml, Fridge, due 12/20/2026';
const unfold = (user: User, product: string) => user.click(screen.getByRole('button', { name: `Entries of ${product}` }));
const press = (user: User, name: string) => user.click(screen.getByRole('button', { name: named(name) }));
const mark = (user: User, name: string) => user.click(screen.getByRole('checkbox', { name: named(`Mark ${name}`) }));
const dialog = () => onPage(() => screen.queryByRole('dialog'));

async function handedOver(): Promise<BookingRequest> {
  return JSON.parse(within(await dialog()).getByRole('status').textContent) as BookingRequest;
}

async function book(user: User): Promise<void> {
  const open = await dialog();
  await user.click(within(open).getByRole('button', { name: 'Book stock' }));
  await removed(open);
}

async function menuOf(user: User, name: string): Promise<string[]> {
  const menu = await openMenu(user, screen.getByRole('button', { name: named(`Actions for ${name}`) }));
  const entries = within(menu).getAllByRole('menuitem').map((entry) => plain(entry.textContent));
  await closeMenu(user, menu);
  return entries;
}

describe('which actions are offered (W03.3, W03.4, W03.7)', () => {
  it('W03.3: without a registered dialog no booking is offered, as in this build', async () => {
    const { user } = await renderStock({ permissions: BOOKER });
    await unfold(user, 'Milk');
    expect(buttonsOf(rowOf('MilkFrozen'))).toEqual(['Entries of Milk', 'Details: Milk']);
    expect(within(rowOf('MilkPurchased')).queryByRole('button')).toBeNull();
    expect(screen.queryByRole('button', { name: 'Book stock' })).toBeNull();
  });

  it('W03.3: only the kinds with a dialog are offered', async () => {
    withBookings(['transfer']);
    const { user } = await renderStock({ permissions: BOOKER });
    await unfold(user, 'Milk');
    expect(buttonsOf(rowOf('MilkPurchased'))).toEqual([`Move: ${MILK_ENTRY}`]);
  });

  it('W03.3: a reader sees no booking, with every dialog registered', async () => {
    withBookings();
    const { user } = await renderStock({ permissions: READER });
    await unfold(user, 'Milk');
    expect(buttonsOf(rowOf('MilkFrozen'))).toEqual(['Entries of Milk', 'Details: Milk']);
    expect(within(rowOf('MilkPurchased')).queryByRole('button')).toBeNull();
    expect(screen.queryByRole('button', { name: 'Book stock' })).toBeNull();
    await mark(user, MILK_ENTRY);
    expect(screen.queryByRole('button', { name: /^Merge/ })).toBeNull();
  });

  it('W03.3, FM-CK-9: a product offers consumption, the shopping list and its page; a dish never the shopping list', async () => {
    withBookings();
    const { user, router } = await renderStock({ permissions: BOOKER });
    expect(buttonsOf(rowOf('Milk'))).toEqual(['Entries of Milk', 'Consume: Milk', 'Onto the shopping list: Milk', 'Details: Milk']);
    expect(buttonsOf(rowOf('Stew'))).toEqual(['Entries of Stew', 'Consume: Stew', 'Details: Stew']);
    await press(user, 'Details: Milk');
    await routeIs(router, (route) => expect(route.path).toBe('/products/1'));
  });

  it('W03.5: a product without stock has nothing to consume', async () => {
    withBookings();
    const { user } = await renderStock({ permissions: BOOKER });
    await user.click(screen.getByRole('checkbox', { name: 'Out of stock (1)' }));
    await pageBecomes(() => expect(heads()).toEqual(['Salt']));
    expect(buttonsOf(rowOf('Salt'))).toEqual(['Onto the shopping list: Salt', 'Details: Salt']);
  });

  it('W03.3, W03.4, FM-ST-3, W03.7: an entry offers the bookings, and in its menu the state changes the server names', async () => {
    withBookings();
    const { user } = await renderStock({ permissions: BOOKER });
    await unfold(user, 'Milk');
    expect(buttonsOf(rowOf('MilkPurchased 12/14'))).toEqual(['Consume', 'Open', 'Spoiled', 'Move', 'Split']
      .map((action) => `${action}: ${MILK_ENTRY}`).concat(`Actions for ${MILK_ENTRY}`));
    const details = ['Correct amount', 'Change due date', 'Change "chill from"', 'Container and tare', 'Note'];
    expect(await menuOf(user, MILK_ENTRY)).toEqual(['Cook', ...details]);
    const opened = 'Milk, 500 ml, Fridge, due 12/29/2026'; // opened already, and no state change is maintained for it
    expect(buttonsOf(rowOf('MilkPurchased 12/15'))).not.toContain(`Open: ${opened}`);
    expect(await menuOf(user, opened)).toEqual(details);
  });

  it('W03.3: an entry on a line of its own offers what its product does in the menu', async () => {
    withBookings(['shoppingList', 'consumption']);
    const { user } = await renderStock({ permissions: BOOKER });
    await user.click(screen.getByRole('radio', { name: 'Single entries' }));
    await pageBecomes(() => expect(heads()).toHaveLength(7));
    expect(await menuOf(user, MILK_ENTRY)).toEqual(['Consume', 'Onto the shopping list', 'Details']);
  });
});

describe('what a dialog gets (W03.3)', () => {
  it('W03.3, FM-S-4: for a product the product and its stock unit, for the server to choose the entries', async () => {
    withBookings();
    const { user } = await renderStock({ permissions: BOOKER });
    await press(user, 'Consume: Milk');
    expect(await handedOver()).toEqual({ kind: 'consumption',
      product: { id: 1, name: 'Milk', kind: 'FOOD', stockUnit: expect.objectContaining({ abbreviation: 'ml' }) as unknown } });
  });

  it('W03.3: for an entry the entry with its version', async () => {
    withBookings();
    const { user } = await renderStock({ permissions: BOOKER });
    await unfold(user, 'Milk');
    await press(user, `Split: ${MILK_ENTRY}`);
    expect(await handedOver()).toMatchObject({ kind: 'split', entry: { entry: { id: 101, version: 3 } } });
  });

  it('W03.4, FM-ST-3: for a state change the action the user chose', async () => {
    withBookings();
    const { user } = await renderStock({ permissions: BOOKER });
    await unfold(user, 'Milk');
    await chooseFrom(user, screen.getByRole('button', { name: named(`Actions for ${MILK_ENTRY}`) }), 'Cook');
    expect(await handedOver()).toMatchObject({ kind: 'stateChange', entry: { entry: { id: 101 } }, action: { id: 1, name: 'Cook' } });
  });

  it('W03.6, FM-BK-7: "book stock" opens the purchase', async () => {
    withBookings(['purchase']);
    const { user } = await renderStock({ permissions: BOOKER });
    await press(user, 'Book stock');
    expect(await handedOver()).toEqual({ kind: 'purchase' });
  });
});

describe('merging (W03.4)', () => {
  const PANTRY = 'Cheese, 200 g, Pantry, due 02/01/2027';
  const FRIDGE = 'Cheese, 300 g, Fridge, due 02/03/2027';

  it('W03.4: two marked entries of one product in one state can be merged; their marks go with the reload', async () => {
    withBookings(['merge'], () => removeEntry(state, 105));
    const { user, state } = await renderStock({ permissions: BOOKER });
    await unfold(user, 'Cheese');
    await mark(user, PANTRY);
    expect(screen.queryByRole('button', { name: /^Merge/ })).toBeNull();
    await mark(user, FRIDGE);
    await press(user, 'Merge: Cheese');
    expect(await handedOver()).toMatchObject({ kind: 'merge', entries: [{ entry: { id: 105 } }, { entry: { id: 106 } }] });
    await book(user);
    await pageBecomes(() => expect(screen.getByText('Marked: 1')).toBeInTheDocument());
    expect(screen.queryByRole('button', { name: /^Merge/ })).toBeNull();
    await pageBecomes(() => expect(screen.getByRole('group', { name: 'Marked entries' })).toHaveFocus());
  });

  it('W03.4: entries in different states are not merged; the button names the state they have', async () => {
    withBookings(['merge']);
    const { user } = await renderStock({ permissions: BOOKER, arrange: (state) => {
      state.products[2]?.entries.forEach((stocked) => Object.assign(stocked.entry, { state: COOKED }));
    } });
    await unfold(user, 'Flour');
    await mark(user, 'Flour, 250 g, Fridge, due 01/02/2027');
    await mark(user, 'Flour, 1,250 g, Pantry');
    expect(screen.queryByRole('button', { name: /^Merge/ })).toBeNull();
    await unfold(user, 'Cheese');
    await mark(user, PANTRY);
    await mark(user, FRIDGE);
    expect(screen.getByRole('button', { name: 'Merge: Cheese, cooked' })).toBeInTheDocument();
  });
});

describe('after the dialog (W03.3, Q-UX-1)', () => {
  it('W03.3: a booking reads the list again; the focus is back on the button', async () => {
    withBookings(['opening', 'transfer'], () => undefined);
    const { user, server } = await renderStock({ permissions: BOOKER });
    await unfold(user, 'Milk');
    const reads = server.requestsTo('GET', STOCK_PATH).length;
    await press(user, `Move: ${MILK_ENTRY}`);
    await book(user);
    await pageBecomes(() => expect(server.requestsTo('GET', STOCK_PATH)).toHaveLength(reads + 1));
    await pageBecomes(() => expect(screen.getByRole('button', { name: named(`Move: ${MILK_ENTRY}`) })).toHaveFocus());
    expect(heads()).toContain('MilkPurchased 12/14/2026 · ALDI'); // still unfolded
  });

  it('W03.3, Q-UX-1: when the line is gone, the focus is on the list', async () => {
    withBookings(['consumption'], () => removeEntry(state, 101));
    const { user, state } = await renderStock({ permissions: BOOKER });
    await unfold(user, 'Milk');
    await press(user, `Consume: ${MILK_ENTRY}`);
    await book(user);
    await pageBecomes(() => expect(heads()).not.toContain('MilkPurchased 12/14/2026 · ALDI'));
    await pageBecomes(() => expect(screen.getByRole('region', { name: 'Stock' })).toHaveFocus());
    expect(within(table()).getAllByRole('rowheader').length).toBeGreaterThan(0);
  });

  it('W03.3: a cancelled dialog changes and reads nothing, and the focus is back on the button', async () => {
    withBookings(['consumption']);
    const { user, server } = await renderStock({ permissions: BOOKER });
    const reads = server.requestsTo('GET', STOCK_PATH).length;
    await press(user, 'Consume: Milk');
    const open = await dialog();
    await user.keyboard('{Escape}');
    await removed(open);
    await pageBecomes(() => expect(screen.getByRole('button', { name: 'Consume: Milk' })).toHaveFocus());
    expect(server.requestsTo('GET', STOCK_PATH)).toHaveLength(reads);
  });

  it('W03.3: a dialog that says the page is outdated makes the list read again and stays open', async () => {
    withBookings(['consumption']);
    const { user, server } = await renderStock({ permissions: BOOKER });
    const reads = server.requestsTo('GET', STOCK_PATH).length;
    await press(user, 'Consume: Milk');
    await user.click(within(await dialog()).getByRole('button', { name: 'Try again' }));
    await pageBecomes(() => expect(server.requestsTo('GET', STOCK_PATH)).toHaveLength(reads + 1));
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });
});
