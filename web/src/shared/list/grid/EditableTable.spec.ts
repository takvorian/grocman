import { fireEvent, screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { FEATURES } from '@/app/features/registry';
import { renderApp, settle, type AppOptions } from '@/test/app';
import { demoFeature } from '@/test/demo/demoFeature';
import { demoAnswers, demoRow, demoRows, demoTable, type DemoRow } from '@/test/demo/demoGrid';
import { installDemoServer } from '@/test/demo/demoServer';
import { dropFocusOfMovedElements } from '@/test/browserFocus';
import { pageHas } from '@/test/events';
import { testUser } from '@/test/fakeServer';
import { LAYER } from '@/shared/ui';
import { flushViewSaves } from '../viewMemory';
import { simulateKeys } from '@/test/products/scannerKeys';

/** The keys here are those of a person: as fast as a test sends them they would be a scan (W04.4). */
const speed = simulateKeys();
beforeEach(() => speed.likePerson());

const VIEW = 'demo.grid';

async function renderGrid(rows: readonly DemoRow[] = [1, 2, 3, 4, 5, 6, 7].map((id) => demoRow(id)), options: AppOptions = {}) {
  demoRows.value = rows;
  const app = await renderApp('/demo/grid', { user: testUser(), features: [...FEATURES, demoFeature], ...options,
    before: (server) => {
      installDemoServer(server, []);
      options.before?.(server);
    } });
  await pageHas(() => screen.queryByRole('rowheader', { name: rows[0]?.name ?? '' }) ?? undefined);
  return { ...app, user: userEvent.setup({ delay: null }) };
}

const grid = () => screen.getByRole('grid');
const row = (name: string) => screen.getByRole('rowheader', { name }).closest('tr') as HTMLElement;
/** Columns: 0 = check box, 1 = name, 2 = quantity, 3 = category, 4 = tags, 5 = active. */
const cell = (name: string, column: number) => (row(name) as HTMLTableRowElement).cells[column] as HTMLElement;
const [QUANTITY, CATEGORY, TAGS, ACTIVE] = [2, 3, 4, 5];
const described = (element: Element) => document.getElementById(element.getAttribute('aria-describedby') ?? '')
  ?.textContent.replace(/\s+/g, ' ').trim();
const plainText = (element: Element) => element.textContent.replace(/\s+/g, ' ').trim();
const note = () => screen.getAllByRole('status').map(({ textContent }) => textContent.trim());

/** What Ctrl+V does in a browser. */
async function paste(text: string): Promise<void> {
  await fireEvent.paste(document.activeElement as Element, { clipboardData: { getData: () => text } });
}

/** Holds the answers of the list until it is opened. */
function holdList(): () => Promise<void> {
  let open: () => void = () => undefined;
  demoAnswers.gate = new Promise((resolve) => {
    open = resolve;
  });
  return async () => {
    demoAnswers.gate = undefined;
    open();
    await settle();
  };
}

/** What Ctrl+C puts on the clipboard. */
async function copied(from = document.activeElement as Element): Promise<string> {
  const setData = vi.fn();
  await fireEvent.copy(from, { clipboardData: { setData } });
  return setData.mock.calls[0]?.[1] as string;
}

let restoreMoving: () => void;
beforeEach(() => {
  restoreMoving = dropFocusOfMovedElements();
});
afterEach(() => {
  restoreMoving();
  demoAnswers.gate = undefined;
});

describe('the editable table (W06)', () => {
  it('W06.1: Enter and Tab take what the text names, however the list is ordered; a click elsewhere only that', async () => {
    const { user } = await renderGrid();
    await user.click(cell('Item 1', CATEGORY));
    await user.keyboard('dr{Tab}');
    expect(cell('Item 1', CATEGORY)).toHaveTextContent('Drinks');
    await user.click(cell('Item 2', CATEGORY));
    await user.keyboard('da');
    await user.click(cell('Item 4', QUANTITY));
    expect(cell('Item 2', CATEGORY), 'part of a name').toHaveTextContent('Bread');
    expect(cell('Item 4', QUANTITY)).toHaveFocus();
    await user.click(cell('Item 2', CATEGORY));
    await user.keyboard('DAIRY');
    await user.click(cell('Item 4', QUANTITY));
    expect(cell('Item 2', CATEGORY), 'the whole name').toHaveTextContent('Dairy');
    await user.click(cell('Item 2', CATEGORY));
    await user.keyboard('{F2}{ArrowUp}');
    await user.click(cell('Item 4', QUANTITY));
    expect(cell('Item 2', CATEGORY), 'marked, not taken').toHaveTextContent('Dairy');
    await user.click(cell('Item 2', CATEGORY));
    await user.keyboard('{F2}{Control>}a{/Control}{Backspace}');
    await user.click(cell('Item 4', QUANTITY));
    expect(cell('Item 2', CATEGORY), 'emptied').toHaveTextContent('Dairy');
    await user.click(cell('Item 4', CATEGORY));
    await user.keyboard('da');
    await user.click(document.querySelector('.grid__keys') as Element); // nothing there takes the focus
    expect(cell('Item 4', CATEGORY)).toHaveTextContent('Bread');
    await settle();
    expect(document.body).not.toHaveFocus();
  });

  const notEntered = (what: string) => `Your entry was not taken over, because its row left the page while you were typing: ${what}`;

  it('W06.2, W06.4: input nobody confirmed is said, not entered, when a search, another order or another page takes its row away', async () => {
    const { user } = await renderGrid();
    const kept = (id: number) => Object.fromEntries(demoTable.edits?.stateOf(demoRows.value.find((one) => one.id === id) ?? demoRow(id)).changes ?? []);

    let open = holdList();
    await user.type(screen.getByRole('searchbox'), 'Item 7');
    await user.click(cell('Item 1', QUANTITY));
    await user.keyboard('99');
    await pageHas(() => grid().getAttribute('aria-busy') === 'true' || undefined);
    await open();
    expect(screen.queryByRole('rowheader', { name: 'Item 1' })).toBeNull();
    expect(kept(1)).toEqual({});
    expect(note()).toContain(notEntered('Item 1, Quantity: 99'));
    expect(document.body).not.toHaveFocus();
    expect(grid()).not.toContainElement(document.activeElement as HTMLElement); // the next key changes no other row
    await user.clear(screen.getByRole('searchbox'));
    await pageHas(() => screen.queryByRole('rowheader', { name: 'Item 1' }) ?? undefined);
    expect(cell('Item 1', QUANTITY)).toHaveTextContent(/^1$/);

    await user.click(screen.getByRole('button', { name: 'Name' }));
    await settle();
    open = holdList();
    await user.click(screen.getByRole('button', { name: 'Name' }));
    await user.click(cell('Item 2', CATEGORY));
    await user.keyboard('Dairy');
    await open();
    expect(screen.queryByRole('rowheader', { name: 'Item 2' })).toBeNull();
    expect(kept(2)).toEqual({});
    expect(note()).toContain(notEntered('Item 2, Category: Dairy'));
    expect(document.body).not.toHaveFocus();

    open = holdList();
    await user.click(screen.getByRole('button', { name: 'Next page' }));
    await user.click(cell('Item 6', CATEGORY));
    await user.keyboard('da');
    await open();
    expect(screen.queryByRole('rowheader', { name: 'Item 6' })).toBeNull();
    expect(kept(6), 'half a name').toEqual({});
    expect(note()).toContain(notEntered('Item 6, Category: da'));
    expect(document.body).not.toHaveFocus();
  });

  /** What is open, by row. */
  const open = () => Object.fromEntries((demoTable.edits?.changed.value ?? []).map((state) => [state.row.name, Object.fromEntries(state.changes)]));

  /** The table shows what the search finds, and an answer with more or fewer rows is on its way. */
  async function searching(user: ReturnType<typeof userEvent.setup>, from: string, to: string): Promise<() => Promise<void>> {
    const search = screen.getByRole('searchbox');
    if (from !== '') {
      await user.type(search, from);
      await pageHas(() => screen.queryAllByRole('rowheader').every(({ textContent }) => textContent.includes(from)) || undefined);
    }
    const answer = holdList();
    await user.clear(search);
    if (to !== '') {
      await user.type(search, to);
    }
    await pageHas(() => grid().getAttribute('aria-busy') === 'true' || undefined);
    return answer;
  }

  it.each([
    { action: 'typing', act: (user: ReturnType<typeof userEvent.setup>) => user.keyboard('40{Enter}'), makes: { quantity: '40' } },
    { action: 'Delete', act: (user: ReturnType<typeof userEvent.setup>) => user.keyboard('{Delete}'), makes: { quantity: '' } },
    { action: 'a paste', act: () => paste('40\tDairy'), makes: { quantity: '40', category: '3' } },
  ])('W06.1, W06.4: rows that arrive above the cell with the focus leave it with its row: $action', async ({ act, makes }) => {
    const { user } = await renderGrid();
    const answer = await searching(user, 'Item 3', '');
    await user.click(cell('Item 3', QUANTITY));
    await answer();
    expect(row('Item 3').previousElementSibling).toBe(row('Item 2'));
    expect(cell('Item 3', QUANTITY)).toHaveFocus();
    expect(cell('Item 3', QUANTITY)).toHaveAttribute('tabindex', '0');
    await act(user);
    expect(open()).toEqual({ 'Item 3': makes });
  });

  it('W06.2: after rows arrived above, the arrow keys go on from the row, and an undo leads to its own', async () => {
    const { user } = await renderGrid();
    const answer = await searching(user, 'Item 3', '');
    await user.click(cell('Item 3', QUANTITY));
    await user.keyboard('40{Enter}');
    await answer();
    await user.keyboard('{ArrowUp}');
    expect(cell('Item 2', QUANTITY)).toHaveFocus();
    await user.keyboard('{Control>}z{/Control}');
    expect(cell('Item 3', QUANTITY)).toHaveFocus();
    expect(open()).toEqual({});
  });

  it('W06.3: rows that arrive between the selected ones are not selected with them; a range begins at the row chosen last', async () => {
    const { user } = await renderGrid([demoRow(1, { name: 'A 1' }), demoRow(2), demoRow(3), demoRow(4, { name: 'A 4' }), demoRow(5)]);
    const answer = await searching(user, 'A ', '');
    await user.click(screen.getByRole('checkbox', { name: 'Select A 1' }));
    await user.click(screen.getByRole('checkbox', { name: 'Select A 4' }));
    await answer();
    await user.selectOptions(screen.getByLabelText('Field'), 'Note');
    await user.type(screen.getByLabelText('New value'), 'x');
    await user.click(screen.getByRole('button', { name: 'Apply to selection' }));
    expect(open()).toEqual({ 'A 1': { note: 'x' }, 'A 4': { note: 'x' } });
    await user.keyboard('{Shift>}');
    await user.click(screen.getByRole('checkbox', { name: 'Select Item 2' }));
    await user.keyboard('{/Shift}');
    expect(screen.getByText('Selected on this page: 4')).toBeVisible();
  });

  it('W06.1, Q-UX-1: when the row of the active cell leaves the page, no other row takes the keys until one is chosen', async () => {
    const { user } = await renderGrid();
    const answer = await searching(user, '', 'Item 5');
    await user.click(cell('Item 1', QUANTITY));
    await answer();
    expect(document.querySelector('[data-focus-home].grid__region')).toHaveFocus();
    await user.keyboard('40{Enter}{Delete}{ArrowDown} ');
    await paste('40');
    expect(open()).toEqual({});
    expect(screen.queryByRole('textbox', { name: /^Quantity, / })).toBeNull();
    await user.tab();
    expect(cell('Item 5', QUANTITY), 'the way back into the table').toHaveFocus();
    await user.keyboard('40{Enter}');
    expect(open()).toEqual({ 'Item 5': { quantity: '40' } });
  });

  it.each([
    { by: 'the column chooser', hide: async (user: ReturnType<typeof userEvent.setup>) => {
      await user.click(screen.getByRole('button', { name: 'Columns' }));
      await user.click(screen.getByRole('checkbox', { name: 'Category' }));
    } },
    { by: 'a set of columns', hide: (user: ReturnType<typeof userEvent.setup>) =>
      user.selectOptions(screen.getByLabelText('Column set'), 'Edit item') },
  ])('W06.1, D48: when the column of the active cell is hidden ($by), no other cell takes the keys', async ({ hide }) => {
    const { user } = await renderGrid();
    await user.click(cell('Item 1', CATEGORY));
    await hide(user);
    expect(screen.queryByRole('columnheader', { name: 'Category' })).toBeNull();
    await fireEvent.keyDown(grid(), { key: 'Delete' });
    await fireEvent.keyDown(grid(), { key: '4' });
    await fireEvent.keyDown(grid(), { key: ' ', shiftKey: true });
    await fireEvent.paste(grid(), { clipboardData: { getData: () => '40' } });
    expect(open()).toEqual({});
    expect(screen.queryByRole('textbox', { name: /, Item 1$/ })).toBeNull();
    expect(await copied(grid())).toBeUndefined();
  });

  it('W06.2, D48: Ctrl+C copies nothing while no cell is chosen, though one is in the Tab order', async () => {
    const { user } = await renderGrid();
    expect(cell('Item 1', 1)).toHaveAttribute('tabindex', '0');
    expect(await copied(grid())).toBeUndefined();
    await user.click(cell('Item 2', QUANTITY));
    expect(await copied(grid())).toBe('2');
  });

  it('Q-UX-1, D48: rows that arrive do not pull a focus into the table that was not there', async () => {
    const { user } = await renderGrid([1, 2, 3, 4].map((id) => demoRow(id)));
    const answer = await turning(user);
    await user.click(cell('Item 1', QUANTITY));
    (document.activeElement as HTMLElement).blur(); // the user pressed the mouse beside every control
    await answer();
    expect(row('Item 1').previousElementSibling).toBe(row('Item 2'));
    expect(document.body).toHaveFocus();
  });

  it('W06.4, Q-UX-1: the message at a cell shows only while the table has the focus, also after the rows changed', async () => {
    const inactive = { active: false, quantity: '' };
    const { user } = await renderGrid([demoRow(1, inactive), demoRow(2), demoRow(5, inactive)]);
    const hint = () => document.querySelector('.cell-hint') as HTMLElement;
    await user.click(cell('Item 1', QUANTITY));
    expect(hint()).toHaveTextContent('Active');
    expect(hint()).not.toHaveClass('visually-hidden');
    const answer = await searching(user, '', 'Item 5');
    expect(hint(), 'the focus is in the search').toHaveClass('visually-hidden');
    await user.click(cell('Item 1', QUANTITY));
    expect(hint()).not.toHaveClass('visually-hidden');
    await answer(); // the row leaves with the focus; that of Item 5 is reached by Tab, and is blocked as well
    expect(described(cell('Item 5', QUANTITY))).toBe('Active');
    expect(hint()).toHaveClass('visually-hidden');
    await user.tab();
    expect(cell('Item 5', QUANTITY)).toHaveFocus();
    expect(hint()).not.toHaveClass('visually-hidden');
  });

  it.each([{ on: 'the button to apply' }, { on: 'the value' }])('Q-UX-1, W06.3: when the selected row leaves the page, the focus stays at the bar ($on)', async ({ on }) => {
    const { user } = await renderGrid();
    await user.click(screen.getByRole('checkbox', { name: 'Select Item 1' }));
    await user.selectOptions(screen.getByLabelText('Field'), 'Note');
    const answer = await searching(user, '', 'Item 5');
    const apply = screen.getByRole('button', { name: 'Apply to selection' });
    const from = on === 'the value' ? screen.getByLabelText('New value') : apply;
    from.focus();
    await answer();
    expect(apply).toBeDisabled();
    expect(on === 'the value' ? from : screen.getByRole('form', { name: 'Set a field for the selection' })).toHaveFocus();
  });

  it('W06.1: a row that comes back is not chosen again, nor does a range begin at it', async () => {
    const { user } = await renderGrid();
    await user.click(screen.getByRole('checkbox', { name: 'Select Item 2' }));
    await user.click(cell('Item 2', QUANTITY));
    await user.click(screen.getByRole('button', { name: 'Next page' }));
    await settle();
    await user.click(screen.getByRole('button', { name: 'Previous page' }));
    await settle();
    await fireEvent.keyDown(grid(), { key: 'Delete' });
    await fireEvent.paste(grid(), { clipboardData: { getData: () => '40' } });
    await fireEvent.keyDown(grid(), { key: ' ', shiftKey: true });
    expect(open()).toEqual({});
    expect(screen.getByText('Selected on this page: 0')).toBeVisible();
    await user.keyboard('{Shift>}');
    await user.click(screen.getByRole('checkbox', { name: 'Select Item 4' }));
    await user.keyboard('{/Shift}');
    expect(screen.getByText('Selected on this page: 1')).toBeVisible();
  });

  /** The last row comes first with the next answer. */
  async function turning(user: ReturnType<typeof userEvent.setup>): Promise<() => Promise<void>> {
    await user.click(screen.getByRole('button', { name: 'Name' }));
    await settle();
    const answer = holdList();
    await user.click(screen.getByRole('button', { name: 'Name' }));
    return answer;
  }

  it('Q-UX-1, W06.1: another order that arrives takes the focus along with its cell', async () => {
    const { user } = await renderGrid([1, 2, 3, 4].map((id) => demoRow(id)));
    const answer = await turning(user);
    for (const name of ['Item 1', 'Item 2', 'Item 3', 'Item 4']) {
      await user.click(cell(name, QUANTITY));
    }
    await user.click(cell('Item 1', QUANTITY));
    await answer();
    expect(row('Item 1').previousElementSibling).toBe(row('Item 2'));
    expect(cell('Item 1', QUANTITY)).toHaveFocus();
    await user.keyboard('{Delete}');
    expect(open()).toEqual({ 'Item 1': { quantity: '' } });
  });

  it.each(['Item 1', 'Item 4'])('W06.2, Q-UX-1: an open editor moves with its row, with what was typed and the focus (%s)', async (name) => {
    const { user } = await renderGrid([1, 2, 3, 4].map((id) => demoRow(id)));
    const answer = await turning(user);
    await user.click(cell(name, QUANTITY));
    await user.keyboard('4');
    await answer();
    const editor = screen.getByRole('textbox', { name: `Quantity, ${name}` });
    expect(editor).toHaveValue('4');
    expect(editor).toHaveFocus();
    expect(open(), 'half of it is no value').toEqual({});
    await user.keyboard('0{Enter}');
    expect(open()).toEqual({ [name]: { quantity: '40' } });
  });

  it('W06.1, Q-UX-1: an open list of choices moves with its row and stays beside its cell', async () => {
    const { user } = await renderGrid([1, 2, 3, 4].map((id) => demoRow(id)));
    const answer = await turning(user);
    await user.click(cell('Item 1', TAGS));
    await user.keyboard(' ');
    vi.spyOn(cell('Item 1', TAGS), 'getBoundingClientRect').mockReturnValue({ ...new DOMRect(), bottom: 345, left: 7, right: 9, top: 300 });
    await answer();
    const list = screen.getByRole('listbox', { name: 'Categories, Item 1' });
    expect(list).toHaveFocus();
    expect(list.style.top).toBe('347px');
    await user.keyboard(' {Enter}');
    expect(open()).toEqual({ 'Item 1': { tags: ['7'] } });
  });

  it.each([
    { column: 'one choice', index: CATEGORY, unfolded: () => screen.getByRole('listbox', { name: 'Category, Item 1' }) },
    { column: 'a long text', index: 6, unfolded: () => screen.getByRole('textbox', { name: 'Note, Item 1' }) },
  ])('W06.1, W06.2: what the editor of $column unfolds stays beside its cell when its row moves', async ({ index, unfolded }) => {
    const { user } = await renderGrid([1, 2, 3, 4].map((id) => demoRow(id)));
    await user.click(screen.getByRole('button', { name: 'Columns' }));
    await user.click(screen.getByRole('checkbox', { name: 'Note' }));
    const answer = await turning(user);
    await user.click(cell('Item 1', index));
    await user.keyboard('{F2}');
    expect(unfolded().style.top).toBe('2px');
    vi.spyOn(cell('Item 1', index), 'getBoundingClientRect').mockReturnValue({ ...new DOMRect(), bottom: 345, left: 7, right: 9, top: 300 });
    await answer();
    expect(unfolded().style.top).toBe('347px');
  });

  it('W06.2: an editor left as it was opened says nothing when its row leaves the page', async () => {
    const { user } = await renderGrid();
    const answer = await searching(user, '', 'Item 5');
    await user.click(cell('Item 1', QUANTITY));
    await user.keyboard('{F2}');
    await answer();
    expect(note().join()).not.toContain('not taken over');
    expect(document.body).not.toHaveFocus();
  });

  it('W06.2: every kind of cell is pasted as it was copied, and nothing beside it changes', async () => {
    const { user } = await renderGrid([
      demoRow(1, { name: 'say "hi"', quantity: '1234.5', category: '2', tags: ['7', '9'], active: false, note: 'a "b"\nc\td' }),
      demoRow(2), demoRow(3)], { user: testUser({ language: 'de' }), storedLanguage: 'de' });
    await user.click(screen.getByRole('button', { name: 'Spalten' }));
    await user.click(screen.getByRole('checkbox', { name: 'Notiz' }));
    const keys = ['name', 'quantity', 'category', 'tags', 'active', 'note'];
    const values = (name: number, id: number) => keys.map((key) => demoTable.edits?.stateOf(demoRow(id)).valueOf(key))[name];
    for (const [index, key] of keys.entries()) {
      await user.click(cell('say "hi"', index + 1));
      const text = await copied();
      await user.keyboard('{ArrowDown}');
      await paste(text);
      expect(values(index, 2), key).toEqual({ name: 'say "hi"', quantity: '1234.5', category: '2', tags: ['7', '9'],
        active: false, note: 'a "b"\nc\td' }[key]);
      demoTable.edits?.undo();
      await settle();
    }
    expect(demoTable.edits?.stateOf(demoRow(3)).changes.size).toBe(0);
    await user.click(cell('Item 3', 6)); // empty
    const empty = await copied();
    demoTable.edits?.set([{ row: demoRow(2), column: 'note', value: 'old' }]);
    await user.keyboard('{ArrowUp}');
    await paste(empty);
    expect(demoTable.edits?.stateOf(demoRow(2)).valueOf('note')).toBe('');
  });

  it('W06.3: a value the rules refuse is refused at the field of the bar, with the text, and set nowhere', async () => {
    const { user } = await renderGrid();
    const bar = within(screen.getByRole('form', { name: 'Set a field for the selection' }));
    await user.click(screen.getByRole('checkbox', { name: 'Select all rows on this page' }));
    await user.selectOptions(bar.getByLabelText('Field'), 'Quantity');
    const value = bar.getByLabelText('New value');
    for (const [text, message] of [['abc', 'Please enter a number'], ['1.234', 'At most 2 decimal places']] as const) {
      await user.clear(value);
      await user.type(value, text);
      await user.click(bar.getByRole('button', { name: 'Apply to selection' }));
      expect(value).toHaveValue(text);
      expect(value).toHaveFocus();
      expect(value).toHaveAttribute('aria-invalid', 'true');
      expect(described(value)).toContain(message);
      expect(demoTable.edits?.changeCount.value).toBe(0);
    }
    await user.type(value, '{Backspace}');
    expect(value).not.toHaveAttribute('aria-invalid');
    await user.click(bar.getByRole('button', { name: 'Apply to selection' }));
    expect(demoTable.edits?.changeCount.value).toBe(5);
  });

  it('W06.3: the note counts the cells emptied beside the field, in hidden columns too; one undo brings all back', async () => {
    const { user } = await renderGrid([demoRow(1), demoRow(2), demoRow(3, { quantity: '' })]);
    const bar = within(screen.getByRole('form', { name: 'Set a field for the selection' }));
    await user.click(screen.getByRole('button', { name: 'Columns' }));
    await user.click(screen.getByRole('checkbox', { name: 'Quantity' }));
    await user.click(screen.getByRole('checkbox', { name: 'Select all rows on this page' }));
    await user.selectOptions(bar.getByLabelText('Field'), 'Active');
    await user.selectOptions(bar.getByLabelText('New value'), 'No');
    await user.click(bar.getByRole('button', { name: 'Apply to selection' }));
    expect(note()).toContain('“Active” set in rows: 3; not possible in: 0; other cells emptied with it, also in hidden columns: 2');
    expect(demoTable.edits?.changeCount.value).toBe(5);
    await user.click(cell('Item 1', 1));
    await user.keyboard('{Control>}z{/Control}');
    expect(demoTable.edits?.changeCount.value).toBe(0);
  });

  it('W06.2, W06.4: a refused number is shown as it was entered, never rounded', async () => {
    const { user } = await renderGrid();
    await user.click(cell('Item 1', QUANTITY));
    await paste('1.23456');
    expect(cell('Item 1', QUANTITY)).toHaveAttribute('aria-invalid', 'true');
    expect(cell('Item 1', QUANTITY)).toHaveTextContent('1.23456');
  });

  it('W06.2: AltGr starts the editing with its character, Ctrl and Alt alone do not', async () => {
    const { user } = await renderGrid();
    await user.click(cell('Item 1', 1));
    await fireEvent.keyDown(cell('Item 1', 1), { key: 'b', ctrlKey: true });
    await fireEvent.keyDown(cell('Item 1', 1), { key: 'b', altKey: true });
    expect(screen.queryByRole('textbox', { name: 'Name, Item 1' })).toBeNull();
    await fireEvent.keyDown(cell('Item 1', 1), { key: '@', ctrlKey: true, altKey: true });
    expect(screen.getByRole('textbox', { name: 'Name, Item 1' })).toHaveValue('@');
  });

  it('W06.4: the list of problems says how many it leaves out', async () => {
    await renderGrid(Array.from({ length: 53 }, (_, index) => demoRow(index + 1)));
    demoTable.edits?.set(Array.from({ length: 53 }, (_, index) => ({ row: demoRow(index + 1), column: 'quantity', value: '-1' })));
    await settle();
    expect(plainText(screen.getByText(/^Cells to check/))).toBe('Cells to check: 53 Not listed here: 3Show all');
    await userEvent.click(screen.getByRole('button', { name: 'Show all' }));
    expect(screen.getAllByRole('button', { name: /: / }).length).toBeGreaterThanOrEqual(53);
    expect(screen.getByRole('button', { name: 'Show fewer' })).toHaveFocus();
  });

  it('W06.2: a grid with one cell in the Tab order; arrows, Home, End and Page keys move the focus', async () => {
    const { user } = await renderGrid();
    expect(grid()).toHaveAttribute('aria-multiselectable', 'true');
    expect(grid().querySelectorAll('[tabindex="0"]')).toHaveLength(1);
    await user.click(cell('Item 1', QUANTITY));
    expect(cell('Item 1', QUANTITY)).toHaveFocus();
    await user.keyboard('{ArrowDown}{ArrowRight}');
    expect(cell('Item 2', CATEGORY)).toHaveFocus();
    await user.keyboard('{Home}');
    expect(cell('Item 2', 1)).toHaveFocus();
    await user.keyboard('{End}');
    expect(cell('Item 2', ACTIVE)).toHaveFocus();
    await user.keyboard('{PageDown}');
    expect(cell('Item 5', ACTIVE)).toHaveFocus();
    await user.keyboard('{Control>}{Home}{/Control}');
    expect(cell('Item 1', 1)).toHaveFocus();
    await user.keyboard('{Control>}{End}{/Control}{PageUp}{Control>}{ArrowLeft}{/Control}{ArrowLeft}');
    expect(screen.getByRole('checkbox', { name: 'Select Item 1' })).toHaveFocus();
    await user.keyboard('{ArrowUp}');
    expect(screen.getByRole('checkbox', { name: 'Select all rows on this page' })).toHaveFocus();
    await user.keyboard('{ArrowRight}');
    expect(screen.getByRole('button', { name: 'Name' })).toHaveFocus();
    await user.keyboard('{Enter}');
    await settle();
    expect(screen.getByRole('columnheader', { name: 'Name' })).toHaveAttribute('aria-sort', 'ascending');
    expect(grid().querySelectorAll('[tabindex="0"]')).toHaveLength(1);
  });

  it('W06.2: typing replaces, F2 amends, Enter goes down, Tab to the next cell, Escape drops the input', async () => {
    const { user } = await renderGrid();
    await user.click(cell('Item 1', QUANTITY));
    await user.keyboard('25{Enter}');
    expect(cell('Item 1', QUANTITY)).toHaveTextContent('25');
    expect(cell('Item 2', QUANTITY)).toHaveFocus();
    await user.keyboard('{F2}');
    expect(screen.getByRole('textbox', { name: 'Quantity, Item 2' })).toHaveValue('2');
    await user.keyboard('5{Tab}');
    expect(cell('Item 2', QUANTITY)).toHaveTextContent('25');
    expect(cell('Item 2', CATEGORY)).toHaveFocus();
    await user.keyboard('{Shift>}{Tab}{/Shift}9{Escape}');
    expect(cell('Item 2', QUANTITY)).toHaveTextContent('25');
    expect(cell('Item 2', QUANTITY)).toHaveFocus();
    await user.keyboard('7{Shift>}{Enter}{/Shift}');
    expect(cell('Item 1', QUANTITY)).toHaveFocus();
    await user.keyboard('{Enter}{Shift>}{Enter}{/Shift}{Delete}');
    expect(cell('Item 1', QUANTITY)).toHaveTextContent('');
    expect(demoTable.edits?.changeCount.value).toBe(2);
  });

  it('W06.2: a click goes to a cell, a second one edits it; leaving the editor keeps the input', async () => {
    const { user } = await renderGrid();
    await user.click(cell('Item 1', 1));
    expect(screen.queryByRole('textbox', { name: 'Name, Item 1' })).toBeNull();
    await user.click(cell('Item 1', 1));
    await user.type(screen.getByRole('textbox', { name: 'Name, Item 1' }), ' b');
    await user.click(cell('Item 3', QUANTITY));
    expect(cell('Item 3', QUANTITY)).toHaveFocus();
    expect(row('Item 1 b')).toBeInTheDocument();
    await user.click(cell('Item 3', ACTIVE));
    await user.click(cell('Item 3', ACTIVE));
    expect(cell('Item 3', ACTIVE)).toHaveTextContent('No');
  });

  it('Q-UX-1, W06.2: Tab leaves the table after Escape and behind the last cell, never caught inside', async () => {
    const { user } = await renderGrid([demoRow(1)]);
    await user.click(cell('Item 1', QUANTITY));
    await user.keyboard('{Escape}{Tab}');
    expect(grid()).not.toContainElement(document.activeElement as HTMLElement);
    await user.click(cell('Item 1', ACTIVE));
    await user.keyboard('{Tab}');
    expect(grid()).not.toContainElement(document.activeElement as HTMLElement);
  });

  it('W06.1: a choice narrows while typing, takes the marked option, and keeps a text no option has as an error', async () => {
    const { user } = await renderGrid();
    await user.click(cell('Item 1', CATEGORY));
    await user.keyboard('d');
    const field = screen.getByRole('combobox', { name: 'Category, Item 1' });
    const options = within(screen.getByRole('listbox')).getAllByRole('option');
    expect(options.map(({ textContent }) => textContent)).toEqual(['Drinks', 'Dairy', 'Bread']);
    expect(options[0]).toHaveClass('cell-editor__option--marked');
    expect(field).toHaveAttribute('aria-activedescendant', options[0]?.id);
    expect(Number(screen.getByRole('listbox').style.zIndex)).toBe(LAYER.popups);
    await user.keyboard('a{Enter}');
    expect(cell('Item 1', CATEGORY)).toHaveTextContent('Dairy');
    await user.keyboard('{F2}{ArrowDown}{Enter}');
    expect(cell('Item 2', CATEGORY)).toHaveTextContent('Drinks');
    await user.keyboard('Fish');
    expect(screen.getByText('No matching entry')).toBeVisible();
    await user.keyboard('{Enter}{ArrowUp}');
    expect(cell('Item 3', CATEGORY)).toHaveAttribute('aria-invalid', 'true');
    expect(described(cell('Item 3', CATEGORY))).toContain('“Fish” is not among the choices.');
    await user.keyboard('{F2}{Enter}{ArrowUp}'); // opened and left: nothing changes
    expect(cell('Item 3', CATEGORY)).toHaveTextContent('Fish');
    await user.keyboard('{F2}');
    await user.click(screen.getByRole('option', { name: 'Bread' }));
    expect(cell('Item 3', CATEGORY)).toHaveFocus();
    expect(demoTable.edits?.stateOf(demoRow(3)).changes.size).toBe(0);
    await user.keyboard('{Delete}');
    expect(cell('Item 3', CATEGORY)).toHaveTextContent('');
  });

  it('W06.1, FM-K-4: several choices by Space; a letter finds an option', async () => {
    const { user } = await renderGrid();
    await user.click(cell('Item 1', TAGS));
    await user.keyboard(' ');
    const list = screen.getByRole('listbox', { name: 'Categories, Item 1' });
    expect(list).toHaveFocus();
    await user.keyboard(' o {Tab}');
    expect(cell('Item 1', TAGS)).toHaveTextContent('Vegan, Organic');
    await user.click(cell('Item 1', TAGS));
    await user.keyboard('{F2}{End}{Home}{ArrowDown}{ArrowUp}');
    await user.click(screen.getByRole('option', { name: 'Vegan' }));
    await user.keyboard('{Enter}');
    expect(cell('Item 1', TAGS)).toHaveTextContent('Organic');
    expect(cell('Item 2', TAGS)).toHaveFocus();
  });

  it('W06.2: Space switches yes and no; Ctrl+Z takes back and goes to the cell', async () => {
    const { user } = await renderGrid();
    await user.click(cell('Item 1', ACTIVE));
    await user.keyboard(' x');
    expect(cell('Item 1', ACTIVE)).toHaveTextContent('No');
    expect(described(cell('Item 1', ACTIVE))).toContain('Changed, before: Yes');
    await user.keyboard('{ArrowDown}{ArrowDown}{Control>}z{/Control}');
    expect(cell('Item 1', ACTIVE)).toHaveTextContent('Yes');
    expect(cell('Item 1', ACTIVE)).toHaveFocus();
    expect(note()).toContain('Undone cells: 1');
  });

  it('W06.1, D35: a cell another one blocks is read-only, says why, and Tab passes it', async () => {
    const { user } = await renderGrid([demoRow(1, { active: false, quantity: '' }), demoRow(2)]);
    await user.click(cell('Item 1', 1));
    await user.keyboard('{Tab}');
    expect(cell('Item 1', CATEGORY)).toHaveFocus();
    await user.keyboard('{ArrowLeft}5');
    expect(screen.queryByRole('textbox', { name: 'Quantity, Item 1' })).toBeNull();
    expect(cell('Item 1', QUANTITY)).toHaveAttribute('aria-readonly', 'true');
    expect(described(cell('Item 1', QUANTITY))).toBe('Active');
  });

  it('W06.2: a text of several lines breaks with Alt+Enter; its column was hidden', async () => {
    const { user } = await renderGrid();
    await user.click(screen.getByRole('button', { name: 'Columns' }));
    await user.click(screen.getByRole('checkbox', { name: 'Note' }));
    await user.click(cell('Item 1', 6));
    await user.keyboard('a{Alt>}{Enter}{/Alt}b{Enter}');
    expect(demoTable.edits?.stateOf(demoRow(1)).valueOf('note')).toBe('a\nb');
  });

  it('W06.2: a range is pasted from the active cell on as one step; what does not fit is counted', async () => {
    const { user } = await renderGrid([demoRow(1), demoRow(2, { active: false, quantity: '' })],
      { user: testUser({ language: 'de' }), storedLanguage: 'de' });
    await user.click(cell('Item 1', QUANTITY));
    await paste('1.234,5\tdrinks\tVegan; Organic\tnein\tzu viel\r\n7\tBread\r\n8\r\n');
    expect(cell('Item 1', CATEGORY)).toHaveTextContent('Drinks');
    expect(cell('Item 1', TAGS)).toHaveTextContent('Vegan, Organic');
    expect(cell('Item 1', ACTIVE)).toHaveTextContent('Nein');
    expect(cell('Item 2', QUANTITY)).toHaveTextContent('');
    expect(note()).toContain('Eingefügte Zellen: 4; außerhalb der Tabelle: 2; nicht änderbar: 2');
    await user.keyboard('{Control>}z{/Control}');
    expect(demoTable.edits?.changeCount.value).toBe(0);
  });

  it('W06.2: Ctrl+C copies the cell as it is edited', async () => {
    const { user } = await renderGrid([demoRow(1, { quantity: '1234.5' })]);
    await user.click(cell('Item 1', QUANTITY));
    const setData = vi.fn();
    await fireEvent.copy(cell('Item 1', QUANTITY), { clipboardData: { setData } });
    expect(setData).toHaveBeenCalledWith('text/plain', '1234.5');
    await user.keyboard('{ArrowUp}');
    await fireEvent.copy(document.activeElement as Element, { clipboardData: { setData } });
    expect(setData).toHaveBeenCalledTimes(1);
  });

  it('W06.3: rows are selected one by one, as a range, by Shift+Space or all; leaving the page drops them', async () => {
    const { user } = await renderGrid();
    const selected = () => screen.getAllByRole('row', { selected: true }).map((entry) =>
      within(entry).getByRole('rowheader').textContent.trim());
    await user.click(screen.getByRole('checkbox', { name: 'Select Item 1' }));
    await user.keyboard('{Shift>}');
    await user.click(screen.getByRole('checkbox', { name: 'Select Item 3' }));
    await user.keyboard('{/Shift}');
    expect(selected()).toEqual(['Item 1', 'Item 2', 'Item 3']);
    await user.click(cell('Item 2', QUANTITY));
    await user.keyboard('{Shift>} {/Shift}');
    expect(selected()).toEqual(['Item 1', 'Item 3']);
    await user.click(screen.getByRole('checkbox', { name: 'Select all rows on this page' }));
    expect(selected()).toHaveLength(5);
    await user.click(screen.getByRole('button', { name: 'Next page' }));
    await settle();
    expect(screen.queryAllByRole('row', { selected: true })).toEqual([]);
    expect(screen.getByText('Selected on this page: 0')).toBeVisible();
    await user.click(screen.getByRole('button', { name: 'Previous page' }));
    await settle();
    expect(screen.queryAllByRole('row', { selected: true }), 'nor do they come back').toEqual([]);
  });

  it('W06.3: a field is set for the selection as one step; a row that cannot take it is counted', async () => {
    const { user } = await renderGrid();
    const bar = within(screen.getByRole('form', { name: 'Set a field for the selection' }));
    const set = async (field: string, action: () => Promise<void>) => {
      await user.selectOptions(bar.getByLabelText('Field'), field);
      await action();
      await user.click(bar.getByRole('button', { name: 'Apply to selection' }));
    };
    expect(bar.getByRole('button', { name: 'Apply to selection' })).toBeDisabled();
    expect(within(bar.getByLabelText('Field')).queryByRole('option', { name: 'Name' })).toBeNull();
    await user.click(screen.getByRole('checkbox', { name: 'Select all rows on this page' }));
    await set('Category', () => user.selectOptions(bar.getByLabelText('New value'), 'Drinks'));
    expect(note()).toContain('“Category” set in rows: 4; not possible in: 1');
    expect(cell('Item 3', CATEGORY)).toHaveTextContent('Bread');
    await set('Active', () => user.selectOptions(bar.getByLabelText('New value'), 'No'));
    await set('Quantity', () => user.type(bar.getByLabelText('New value'), '3'));
    expect(note()).toContain('“Quantity” set in rows: 0; not possible in: 5');
    await set('Note', () => user.type(bar.getByLabelText('New value'), 'x'));
    expect(demoTable.edits?.stateOf(demoRow(2)).valueOf('note')).toBe('x');
    expect(demoTable.edits?.canUndo.value).toBe(true);
  });

  it('W06.3, FM-K-4: tags are added to and removed from those a row has, or replace them', async () => {
    const { user } = await renderGrid([demoRow(1, { tags: ['7'] }), demoRow(2, { tags: ['8'] })]);
    const bar = within(screen.getByRole('form', { name: 'Set a field for the selection' }));
    await user.click(screen.getByRole('checkbox', { name: 'Select all rows on this page' }));
    await user.selectOptions(bar.getByLabelText('Field'), 'Categories');
    const apply = () => user.click(bar.getByRole('button', { name: 'Apply to selection' }));
    await user.click(bar.getByText('0 chosen'));
    await user.click(bar.getByLabelText('Organic'));
    await apply();
    expect([cell('Item 1', TAGS), cell('Item 2', TAGS)].map(({ textContent }) => textContent.trim()))
      .toEqual(['Vegan, Organic', 'Organic']);
    await user.selectOptions(bar.getByLabelText('Action'), 'Remove');
    await apply();
    expect(cell('Item 1', TAGS)).toHaveTextContent('Vegan');
    expect(cell('Item 2', TAGS)).toHaveTextContent('');
    await user.selectOptions(bar.getByLabelText('Action'), 'Replace');
    await apply();
    expect(cell('Item 1', TAGS)).toHaveTextContent('Organic');
  });

  it('W06.4: changes survive paging; the list of problems leads to a cell off the page and in a hidden column', async () => {
    const { user } = await renderGrid();
    await user.click(cell('Item 1', QUANTITY));
    await paste('-1');
    demoTable.edits?.set([{ row: demoRow(1), column: 'note', value: 'x' }]);
    demoTable.edits?.answered([{ row: 1, column: 'note', message: { code: 'X', text: 'Not this note', language: 'en' } }]);
    await user.click(screen.getByRole('button', { name: 'Next page' }));
    await settle();
    expect(screen.queryByRole('rowheader', { name: 'Item 1' })).toBeNull();
    expect(screen.getByText('Cells to check: 2')).toBeVisible();
    await user.click(screen.getByRole('button', { name: 'Item 1, Note: Not this note' }));
    expect(cell('Item 1', 6)).toHaveFocus();
    expect(described(cell('Item 1', 6))).toMatch(/^Not this note.*Changed, before: empty$/);
    expect(screen.getByText('Only the rows with open changes are shown.')).toBeVisible();
    expect(screen.queryByRole('button', { name: 'Name' }), 'not sorted here').toBeNull();
    await user.click(screen.getByRole('button', { name: 'Show all' }));
    expect(screen.getByRole('rowheader', { name: 'Item 6' })).toBeVisible();
  });

  it('W06.4: a conflict stays listed with the value of the other user, whatever writes into its cell', async () => {
    const { user } = await renderGrid();
    cell('Item 1', QUANTITY).focus();
    await paste('61');
    cell('Item 1', QUANTITY).focus();
    await paste('62');
    demoTable.edits?.rebase([demoRow(1, { version: 1, quantity: '99' })]);
    await settle();
    const listed = () => screen.queryByRole('button', { name: /^Item 1, .*Someone else has changed this value to: 99$/ });
    expect(listed()).toBeVisible();
    cell('Item 1', QUANTITY).focus();
    await user.keyboard('{Control>}z{/Control}');
    expect([cell('Item 1', QUANTITY).textContent.trim(), listed()]).toEqual(['61', expect.anything()]);
    await user.keyboard('63{Enter}');
    expect(listed()).toBeVisible();
    cell('Item 1', QUANTITY).focus();
    await paste('64');
    expect(listed()).toBeVisible();
    await user.click(screen.getByRole('checkbox', { name: 'Select Item 1' }));
    await user.selectOptions(screen.getByLabelText('Field'), screen.getAllByRole('columnheader')[QUANTITY]!.textContent.trim());
    await user.type(screen.getByLabelText('New value'), '65{Enter}');
    expect([cell('Item 1', QUANTITY).textContent.trim(), listed()]).toEqual(['65', expect.anything()]);
    await user.click(screen.getByRole('button', { name: /^Take the other value/ }));
    expect([cell('Item 1', QUANTITY).textContent.trim(), listed()]).toEqual(['99', null]);
  });

  it('W06.4, D48: what a save without an answer had sent is not said to be of someone else', async () => {
    await renderGrid();
    const { edits } = demoTable;
    edits?.set([{ row: demoRow(1), column: 'active', value: false }]);
    edits?.unanswered(edits.changed.value);
    edits?.undo();
    edits?.set([{ row: demoRow(1), column: 'quantity', value: '5' }]);
    edits?.rebase([demoRow(1, { version: 1, active: false, quantity: '' })]);
    await settle();
    expect(screen.getByRole('button', { name: 'Item 1, Quantity: Your entry can no longer apply: 5. The answer to your save was lost. “Active” is now: No. Active' })).toBeVisible();
    edits?.rebase([demoRow(1, { version: 2, active: false, quantity: '' })]); // still what was sent
    await settle();
    expect(screen.queryByText(/Someone else/)).toBeNull();
  });

  it('W06.4: another user\'s value can be taken over, the changes of a deleted row dropped', async () => {
    const { user } = await renderGrid();
    demoTable.edits?.set([{ row: demoRow(1), column: 'quantity', value: '5' }, { row: demoRow(2), column: 'quantity', value: '6' }]);
    demoTable.edits?.rebase([demoRow(1, { version: 2, quantity: '8' })]);
    demoTable.edits?.markGone([2]);
    await settle();
    expect(screen.getByRole('button', { name: 'Item 1, Quantity: Someone else has changed this value to: 8' })).toBeVisible();
    await user.click(screen.getByRole('button', { name: /^Item 2: Someone else has deleted/ }));
    expect(cell('Item 2', 1)).toHaveFocus();
    expect(described(cell('Item 2', 1))).toBe('Someone else has deleted this entry.');
    await user.click(screen.getByRole('button', { name: 'Take the other value: Item 1, Quantity' }));
    expect(cell('Item 1', QUANTITY)).toHaveTextContent('8');
    await user.click(screen.getByRole('button', { name: 'Drop its changes' }));
    expect(demoTable.edits?.changeCount.value).toBe(0);
  });

  it('W06.1, Q-UX-2: a set of columns is shown, named, remembered and deleted', async () => {
    const { user, server } = await renderGrid();
    const sets = () => screen.getByLabelText('Column set');
    const heads = () => within(grid()).getAllByRole('columnheader').slice(1).map(({ textContent }) => textContent.trim());
    await user.selectOptions(sets(), 'Edit item');
    expect(heads()).toEqual(['Name', 'Quantity']);
    await user.click(screen.getByRole('button', { name: 'Columns' }));
    await user.click(screen.getByRole('checkbox', { name: 'Note' }));
    await user.click(screen.getByRole('button', { name: 'Save as set' }));
    const dialog = within(screen.getByRole('dialog'));
    await user.type(dialog.getByRole('textbox'), 'edit ITEM');
    await user.click(dialog.getByRole('button', { name: 'Save' }));
    expect(dialog.getByText('There is already a set with this name.')).toBeVisible();
    await user.clear(dialog.getByRole('textbox'));
    await user.type(dialog.getByRole('textbox'), 'Mine');
    await user.click(dialog.getByRole('button', { name: 'Save' }));
    await settle();
    expect(screen.queryByRole('dialog')).toBeNull();
    expect(within(sets()).getByRole('option', { name: 'Mine', selected: true })).toBeInTheDocument();
    expect(sets(), 'the button has gone').toHaveFocus();
    await flushViewSaves();
    expect(server.views.get(VIEW)?.content).toMatchObject({ columnSets: [{ name: 'Mine', columns: ['name', 'quantity', 'note'] }] });
    await user.click(screen.getByRole('button', { name: 'Delete set' }));
    await settle();
    expect(within(sets()).queryByRole('option', { name: 'Mine' })).toBeNull();
    expect(document.body).not.toHaveFocus();
    await flushViewSaves();
    expect(server.views.get(VIEW)?.content).not.toHaveProperty('columnSets');
  });

  it('W06.1, Q-UX-2: a remembered set is offered again without columns that are gone; one that finds no room is refused', async () => {
    const large = Array.from({ length: 70 }, (_, index) => ({ name: `${index} ${'x'.repeat(30)}`, columns: ['name', 'gone'] }));
    const { user } = await renderGrid(undefined, { before: (server) => {
      server.views.set(VIEW, { version: 1, content: { columnSets: [...large, { name: 'Bad' }, 7] } });
    } });
    expect(screen.queryByRole('option', { name: 'Bad' })).toBeNull();
    await user.selectOptions(screen.getByLabelText('Column set'), `0 ${'x'.repeat(30)}`);
    expect(within(grid()).getAllByRole('columnheader')).toHaveLength(2);
    await user.click(screen.getByRole('button', { name: 'Columns' }));
    await user.click(screen.getByRole('checkbox', { name: 'Note' }));
    await user.click(screen.getByRole('button', { name: 'Save as set' }));
    await user.type(within(screen.getByRole('dialog')).getByRole('textbox'), 'y'.repeat(40));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Save' }));
    expect(await pageHas(() => screen.queryByText('There is no room for another set. Please delete one first.') ?? undefined)).toBeVisible();
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Cancel' }));
    await settle();
    expect(screen.queryByRole('dialog')).toBeNull();
  });
});

describe('the table without rows (W06.1, W00.6)', () => {
  it('W00.6, W06.1: says why where its region stands, however wide the columns are, by the same means as a list', async () => {
    const { user } = await renderGrid();
    const region = () => grid().closest('[data-focus-home]') as HTMLElement;
    expect(region()).not.toHaveClass('list-state-region');
    await user.type(screen.getByRole('searchbox'), 'zz');
    const text = await pageHas(() => screen.queryByText(/^No entries match/) ?? undefined);
    expect(text.closest('.list-state')).not.toBeNull();
    expect(region()).toHaveClass('list-state-region');
    expect(region()).toContainElement(text);
  });
});

describe('a hand scan in the editable table (W06.3, W04.4, D88)', () => {
  const CODE = '4001234567893';
  const NOT_USED = 'The scanned code was not used: nothing is scanned here at the moment.';
  type User = Awaited<ReturnType<typeof renderGrid>>['user'];
  async function scan(user: User, code = CODE): Promise<void> {
    speed.likeScanner();
    await user.keyboard(`${code}{Enter}`);
    speed.likePerson();
    await settle();
    await pageHas(() => screen.queryByText(NOT_USED) ?? undefined);
  }
  const changesOf = (id: number) => Object.fromEntries(demoTable.edits?.stateOf(demoRows.value.find((one) => one.id === id) ?? demoRow(id)).changes ?? []);
  const editor = () => document.querySelector<HTMLInputElement>('.grid__cell--editing :is(input, ul)') as HTMLInputElement;

  it('W06.3: into an open editor of a text or number: it keeps what was typed, goes on, and the scan is said not to be used', async () => {
    const { user } = await renderGrid();
    await user.click(cell('Item 1', QUANTITY));
    await user.keyboard('12');
    await scan(user);
    expect(editor()).toHaveValue('12');
    expect(editor()).toHaveFocus();
    await user.keyboard('3{Enter}');
    expect(changesOf(1)).toEqual({ quantity: '123' });
  });

  it.each([['Name', 1], ['Quantity', QUANTITY], ['Category', CATEGORY], ['Tags', TAGS], ['Active', ACTIVE]])(
    'W06.3: onto a cell without an editor (%s): nothing is entered, and the cell keeps the focus', async (_column, column) => {
      const { user } = await renderGrid();
      await user.click(cell('Item 2', column));
      await scan(user, 'vd 12345');
      expect(editor()).toBeNull();
      expect(changesOf(2)).toEqual({});
      expect(cell('Item 2', column)).toHaveFocus();
      expect(cell('Item 3', column)).not.toHaveFocus();
    });

  it('W06.3: into an open choice: text, marked option and what counts as touched are as before', async () => {
    const { user } = await renderGrid();
    await user.click(cell('Item 1', CATEGORY));
    await user.keyboard('{F2}');
    await scan(user, 'dairy 7');
    expect(editor()).toHaveValue('Bread');
    expect(within(screen.getByRole('listbox')).getAllByRole('option').length).toBeGreaterThan(2); // not narrowed
    await user.keyboard('{Enter}');
    expect(changesOf(1)).toEqual({});
    await user.click(cell('Item 2', CATEGORY));
    await user.keyboard('{F2}{ArrowDown}');
    const marked = () => within(screen.getByRole('listbox')).getByRole('option', { selected: true }).textContent;
    const before = marked();
    await scan(user, 'dairy 7');
    expect(marked()).toBe(before);
    await user.keyboard('{Enter}');
    expect(cell('Item 2', CATEGORY)).toHaveTextContent(before);
  });

  it('W06.3: into an open choice whose value is no longer offered: Enter afterwards keeps the value, as without the scan', async () => {
    const { user } = await renderGrid([demoRow(3, { category: '2' }), demoRow(4)]); // "Drinks" is not offered to this row
    await user.click(cell('Item 3', CATEGORY));
    await user.keyboard('{F2}');
    await scan(user);
    await user.keyboard('{Enter}');
    expect(changesOf(3)).toEqual({});
  });

  it('W06.3: into an open choice of several: neither what is chosen nor the marked option changes', async () => {
    const { user } = await renderGrid();
    await user.click(cell('Item 1', TAGS));
    await user.keyboard('{F2} '); // the first one is chosen
    const marked = editor().getAttribute('aria-activedescendant');
    await scan(user, 'organic 12');
    expect(editor().getAttribute('aria-activedescendant')).toBe(marked);
    await user.keyboard('{Enter}');
    expect(changesOf(1)).toEqual({ tags: ['7'] });
  });

  it('W06.3: a code whose second character is a space, onto a closed choice of several: what the space chose is taken back too', async () => {
    const { user } = await renderGrid();
    await user.click(cell('Item 2', TAGS));
    await scan(user, 'o 12345');
    expect(editor()).toBeNull();
    expect(changesOf(2)).toEqual({});
    expect(cell('Item 2', TAGS)).toHaveFocus();
  });

  it('W06.3, W06.1: two letters 40 ms apart that find a choice, then the space: it is chosen', async () => {
    const { user } = await renderGrid();
    await user.click(cell('Item 1', TAGS));
    await speed.withGaps(user, [['o', 0], ['r', 40], [' ', 200], ['{Enter}', 200]]);
    expect(changesOf(1)).toEqual({ tags: ['8'] }); // "Organic"
    expect(editor()).toBeNull();
  });

  it('W06.3, W06.1: two letters 40 ms apart that find a choice, then Enter: the editor closes', async () => {
    const { user } = await renderGrid();
    await user.click(cell('Item 1', TAGS));
    await speed.withGaps(user, [['o', 0], ['r', 40], ['{Enter}', 200]]);
    expect(editor()).toBeNull();
    expect(cell('Item 2', TAGS)).toHaveFocus();
  });

  it('W06.3, W06.2: two digits and Enter 40 ms apart, then Enter: two rows down', async () => {
    const { user } = await renderGrid();
    await user.click(cell('Item 1', QUANTITY));
    await speed.withGaps(user, [['1', 0], ['2', 40], ['{Enter}', 40], ['{Enter}', 200]]);
    expect(changesOf(1)).toEqual({ quantity: '12' });
    expect(cell('Item 3', QUANTITY)).toHaveFocus();
  });

  it.each<[string, readonly number[], boolean]>([
    ['all gaps 45 ms: a scan', [45, 45, 45, 45, 45, 45, 45], true],
    ['uneven gaps, some longer than 50 ms: typed', [30, 60, 40, 80, 35, 50, 70], false],
    ['Enter 60 ms after characters 40 ms apart: typed', [40, 40, 40, 40, 40, 40, 60], false],
  ])('W06.3, W04.4: seven characters and Enter in a cell opened by typing, %s', async (_name, gaps, isScan) => {
    const { user } = await renderGrid();
    await user.click(cell('Item 2', 1));
    await speed.withGaps(user, [['B', 0], ...['u', 't', 't', 'e', 'r', 's', '{Enter}'].map((key, index) => [key, gaps[index] as number] as const)]);
    await settle();
    expect(changesOf(2)).toEqual(isScan ? {} : { name: 'Butters' });
    expect(editor()).toBeNull();
    expect(screen.queryAllByText(NOT_USED)).toHaveLength(isScan ? 1 : 0);
  });

  it('W06.3: a person who types fast is no scanner: what they typed is entered', async () => {
    const { user } = await renderGrid();
    await user.click(cell('Item 1', QUANTITY));
    await user.keyboard('7');
    speed.likeScanner();
    await user.keyboard('5'); // two keys at once
    speed.goOnLikePerson();
    await user.keyboard('2500{Enter}');
    expect(changesOf(1)).toEqual({ quantity: '752500' });
    expect(screen.queryByText(NOT_USED)).toBeNull();
  });
});
