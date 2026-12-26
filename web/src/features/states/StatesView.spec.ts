import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { Permission } from '@/api';
import { flushViewSaves } from '@/shared/list';
import { renderApp, settle, type AppOptions } from '@/test/app';
import { onPage, pageBecomes, titleShown } from '@/test/events';
import { testUser, withPermissions } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import {
  answerDeletion, chooseAction, closeMenu, expectReady, lastQuery, openMenu, plain, replace, rowsOf, sent, type User,
} from '@/test/pageActions';
import { household as products, installProductsServer } from '@/test/products/productsServer';
import { ACTIONS_PATH, household, installStatesServer, STATES_PATH, type StatesState } from '@/test/states/statesServer';
import { installTransitionsServer } from '@/test/states/transitionsServer';

const READER: Permission[] = ['MASTERDATA_READ'];
const WRITER: Permission[] = ['MASTERDATA_READ', 'MASTERDATA_WRITE'];
const CONFLICT = /^Someone else has changed these entries in the meantime/;
const UNAVAILABLE = 'The chosen state has been deactivated or deleted. Please choose another one or none.';

interface PageOptions extends AppOptions {
  permissions?: Permission[];
}

async function renderPage(path = '/states', options: PageOptions = {}) {
  const state = household();
  const app = await renderApp(path, {
    ...options, user: options.user ?? withPermissions(...(options.permissions ?? WRITER)),
    before: (server) => {
      installStatesServer(server, state);
      installTransitionsServer(server, state, installProductsServer(server, products()), []);
      options.before?.(server);
    },
  });
  await onPage(() => screen.queryByRole('link', { name: 'cooked' }));
  await onPage(() => screen.queryByRole('link', { name: 'Cook' }));
  return { ...app, state, user: userEvent.setup({ delay: null }) };
}

type Kind = 'State' | 'Action';

async function renderChosen(kind: Kind, id: number, name: string, options: PageOptions = {}) {
  const app = await renderPage(`/states?${kind.toLowerCase()}=${id}`, options);
  await onPage(() => screen.queryByRole('heading', { name: `${kind} “${name}”` }));
  return app;
}

const stateTable = () => screen.getByRole('table', { name: 'States' });
const actionTable = () => screen.getByRole('table', { name: 'Actions' });
const tableOf = (kind: Kind) => (kind === 'State' ? stateTable() : actionTable());
const panel = (title: string) => within(screen.getByRole('region', { name: title }));
const section = (name: 'States' | 'Actions') => within(screen.getByRole('group', { name }));
const names = (table: HTMLElement) => within(table).queryAllByRole('rowheader').map((cell) => plain(cell.textContent));
const rowOf = (table: HTMLElement, name: string) => rowsOf(table).find(([first]) => first === name);
/** The colour behind a state's name in a table. */
const colorOf = (table: HTMLElement, name: string) => within(table).getAllByText(name)
  .map((element) => element.style.backgroundColor).find((color) => color !== '');
const proposal = (title: string) => panel(title).getByRole('combobox', { name: 'Proposed state' });
const choices = (field: HTMLElement) => within(field).getAllByRole('option').map((option) => option.textContent.trim());

async function focusStays(): Promise<void> {
  await settle();
  expect(document.body).not.toHaveFocus();
}

async function openDialog(user: User, name: 'New state' | 'New action') {
  await user.click(screen.getByRole('button', { name }));
  return within(await onPage(() => screen.queryByRole('dialog', { name })));
}

describe('the page of states and actions (W09.1)', () => {
  it('W09.1, FM-ST-1: states with colour, uses and active; actions with symbol and proposed state in its colour',
    async () => {
      const { server } = await renderPage();
      expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Actions & states');
      expect(within(stateTable()).getAllByRole('columnheader').map((head) => plain(head.textContent)))
        .toEqual(['Name', 'Colour', 'Uses', 'Active', 'Actions']);
      expect(rowsOf(stateTable())).toEqual([
        ['cooked', 'cooked', '6', 'Yes'], ['dried', 'dried', '0', 'No'], ['pickled', 'pickled', '1', 'No'],
        ['sliced', 'sliced', '0', 'Yes'], ['thawed', 'thawed', '1', 'Yes'],
      ]);
      expect(colorOf(stateTable(), 'cooked')).toBe('rgb(122, 62, 142)');
      expect(within(actionTable()).getAllByRole('columnheader').map((head) => plain(head.textContent)))
        .toEqual(['Name', 'Proposed state', 'Uses', 'Active', 'Actions']);
      await vi.waitFor(() => expect(rowOf(actionTable(), 'Pickle')?.[1]).toBe('pickled (inactive)')); // states loaded
      expect(rowsOf(actionTable())).toEqual([
        ['Bless', '–', '0', 'No'], ['Cook', 'cooked', '2', 'Yes'], ['Pickle', 'pickled (inactive)', '0', 'Yes'],
        ['Thaw', 'thawed', '0', 'Yes'],
      ]);
      const inactive = within(actionTable()).getByTitle('pickled (inactive)'); // a name cut off can be read there
      expect(within(inactive).getByText('pickled')).toHaveClass('ui-color-marker');
      expect(within(inactive).getByText('(inactive)').closest('.ui-color-marker')).toBeNull(); // never cut off with it
      await vi.waitFor(() => expect(colorOf(actionTable(), 'cooked')).toBe('rgb(122, 62, 142)'));
      const symbols = [...actionTable().querySelectorAll('[data-icon^="action"]')];
      expect(symbols.map((icon) => icon.getAttribute('data-icon')))
        .toEqual(['actionOther', 'actionCook', 'actionPickle', 'actionThaw']);
      expect(symbols[1]?.parentElement).toHaveAttribute('title', 'Cook');
      expect(within(actionTable()).getAllByRole('img').map((symbol) => symbol.getAttribute('aria-label')))
        .toEqual(['Other', 'Cook', 'Pickle', 'Thaw']);
      expect(lastQuery(server, ACTIONS_PATH)).toMatchObject({ sort: 'name,asc' });
    });

  it('W09.1, W00.6: the label of the symbol is a column on demand; each list remembers its own view', async () => {
    const { user, server } = await renderPage();
    await user.click(section('Actions').getByRole('button', { name: 'Columns' }));
    await user.click(await screen.findByRole('checkbox', { name: 'Symbol' }));
    expect(rowOf(actionTable(), 'Bless')?.[1]).toBe('Other');
    const head = (name: string) => within(within(actionTable()).getByRole('columnheader', { name }));
    expect(head('Symbol').queryByRole('button')).toBeNull(); // sorted by the codes it would look unordered
    expect(head('Name').getByRole('button')).toBeInTheDocument();
    await user.keyboard('{Escape}');
    await user.selectOptions(section('States').getByRole('combobox', { name: 'Active' }), 'Active only');
    await flushViewSaves(); // now, not after the pause that follows the last change
    expect([...server.views.keys()].sort()).toEqual(['states.actions', 'states.states']);
  });

  it.each([
    ['States', stateTable, STATES_PATH, 'THÀW', 'thawed', ['dried', 'pickled']],
    ['Actions', actionTable, ACTIONS_PATH, 'pick', 'Pickle', ['Bless']],
  ] as const)('W09.1: search and active narrow the %s on the server', async (name, table, path, text, found, inactive) => {
    const { user, server } = await renderPage();
    const search = section(name).getByRole('searchbox', { name: 'Search name' });
    await user.type(search, text);
    await pageBecomes(() => expect(names(table())).toEqual([found]));
    await user.clear(search);
    await user.selectOptions(section(name).getByRole('combobox', { name: 'Active' }), 'Inactive only');
    await pageBecomes(() => expect(names(table())).toEqual(inactive));
    expect(lastQuery(server, path)).toMatchObject({ active: 'false' });
  });

  it('W09.1, W00.3: the page in German', async () => {
    await renderPage('/states?action=1', { user: { ...withPermissions(...WRITER), language: 'de' }, storedLanguage: 'de' });
    expect(await titleShown('Aktionen & Zustände')).toBeInTheDocument();
    expect(rowsOf(screen.getByRole('table', { name: 'Zustände' }))[0]).toEqual(['cooked', 'cooked', '6', 'Ja']);
    expect(await screen.findByRole('heading', { name: 'Aktion „Cook“' })).toBeInTheDocument();
    expect(screen.getByRole('radio', { name: 'Kochen' })).toBeChecked();
    expect(screen.getByRole('combobox', { name: 'Vorgeschlagener Zustand' })).toHaveDisplayValue('cooked');
  });

  it('W09.1, Q-SEC-7: without the permission to change, everything is shown and nothing can be changed', async () => {
    const { user } = await renderChosen('Action', 3, 'Pickle', { permissions: READER });
    expect(screen.getByText(/Changing them needs the permission “Edit master data”/)).toBeInTheDocument();
    await vi.waitFor(() => expect(panel('Action “Pickle”').getAllByRole('definition').map((entry) => plain(entry.textContent)))
      .toEqual(['Pickle', 'Pickle', 'pickled (inactive)', 'Yes']));
    expect(screen.getByText('Choose a state to see its details.')).toBeInTheDocument();
    await user.click(screen.getByRole('link', { name: 'Bless' }));
    await screen.findByRole('heading', { name: 'Action “Bless”' });
    expect(panel('Action “Bless”').getAllByRole('definition').map((entry) => plain(entry.textContent)))
      .toEqual(['Bless', 'Other', 'None', 'No']);
    await user.click(screen.getByRole('link', { name: 'cooked' }));
    await screen.findByRole('heading', { name: 'State “cooked”' });
    expect(panel('State “cooked”').getAllByRole('definition').map((entry) => plain(entry.textContent)))
      .toEqual(['cooked', 'cooked', 'Yes']);
    expect(panel('State “cooked”').getByText(/^Stock entries: 3\. Actions that propose it: 1\. State changes of products: 2\./))
      .toBeInTheDocument();
    for (const name of [/^New /, /^Actions for/, 'Save']) {
      expect(screen.queryByRole('button', { name })).toBeNull();
    }
    expect(screen.queryByRole('radio', { name: 'Cook' })).toBeNull();
    expect(within(stateTable()).queryByRole('columnheader', { name: 'Actions' })).toBeNull();
    expect(screen.getAllByText(/can only be deactivated, not deleted\.$/)).toHaveLength(2); // as on W08
  });

  it('W09, W00.2: without the permission to read, the address shows "no access" and nothing is requested', async () => {
    const { server } = await renderApp('/states', { user: testUser({ permissions: ['STOCK_READ'] }),
      before: (fake) => void installStatesServer(fake, household()) });
    expect(await titleShown(/access/i)).toBeInTheDocument();
    expect(server.requestsTo('GET', STATES_PATH)).toHaveLength(0);
  });
});

describe('creating and editing states (W09.1)', () => {
  it('W09.1: a new state with its colour is created in a dialog and chosen; a taken name is shown at its field',
    async () => {
      const { user, server, router } = await renderPage();
      const dialog = await openDialog(user, 'New state');
      const name = dialog.getByRole('textbox', { name: 'Name' });
      await user.click(dialog.getByRole('button', { name: 'Create' }));
      await vi.waitFor(() => expect(name).toHaveAccessibleDescription('Please fill in this field.'));
      await user.type(name, 'COOKED');
      await replace(user, dialog.getByRole('textbox', { name: 'Colour' }), '#12');
      await user.click(dialog.getByRole('button', { name: 'Create' }));
      await vi.waitFor(() => expect(dialog.getByRole('textbox', { name: 'Colour' }))
        .toHaveAccessibleDescription(/Please enter a colour/));
      await replace(user, dialog.getByRole('textbox', { name: 'Colour' }), '#2e8b57');
      await user.click(dialog.getByRole('button', { name: 'Create' }));
      await vi.waitFor(() => expect(name).toHaveAccessibleDescription(/This name is already used/));
      expect(name).toHaveFocus();
      await replace(user, name, 'soaked');
      expect(dialog.getByText('soaked')).toHaveStyle({ backgroundColor: '#2e8b57' }); // the preview
      await user.click(dialog.getByRole('button', { name: 'Create' }));
      const heading = await screen.findByRole('heading', { name: 'State “soaked”' });
      expect(await sent(server.requestsTo('POST', STATES_PATH).at(-1)))
        .toEqual({ name: 'soaked', color: '#2e8b57', active: true });
      expect(router.currentRoute.value.query).toEqual({ state: '100' });
      await vi.waitFor(() => expect(names(stateTable())).toContain('soaked'));
      await vi.waitFor(() => expect(heading).toHaveFocus());
    });

  it('W09.1: saving sends every property with the version; the list follows and the focus stays', async () => {
    const { user, server } = await renderChosen('State', 2, 'thawed');
    const fields = panel('State “thawed”');
    await replace(user, fields.getByRole('textbox', { name: 'Name' }), ' defrosted ');
    await user.click(fields.getByRole('button', { name: 'Save' }));
    await screen.findByRole('heading', { name: 'State “defrosted”' });
    expect(await sent(server.requestsTo('PUT', `${STATES_PATH}/2`)[0]))
      .toEqual({ name: 'defrosted', color: '#2E86C1', active: true, version: 0 });
    await vi.waitFor(() => expect(names(stateTable())).toContain('defrosted'));
    await settle();
    expect(panel('State “defrosted”').getByRole('button', { name: 'Save' })).toHaveFocus();
  });

  it.each([
    ['State', 3, 'sliced', 'COOKED'],
    ['Action', 2, 'Thaw', 'cook'],
  ] as const)('W09.1, W00.7: %s: a too long and a taken name are shown at the field', async (kind, id, own, taken) => {
    const { user, server } = await renderChosen(kind, id, own);
    const fields = panel(`${kind} “${own}”`);
    const name = fields.getByRole('textbox', { name: 'Name' });
    await user.click(name);
    await user.paste('x'.repeat(101));
    await user.click(fields.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(name).toHaveAccessibleDescription(/At most 100 characters/));
    expect(server.requestsTo('PUT', `${kind === 'State' ? STATES_PATH : ACTIONS_PATH}/${id}`)).toHaveLength(0);
    await replace(user, name, taken);
    await user.click(fields.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(name).toHaveAccessibleDescription(/This name is already used/));
    expect(name).toHaveFocus();
  });

  it.each([
    ['State', 3, 'sliced'],
    ['Action', 2, 'Thaw'],
  ] as const)('W09.1, W00.7: a changed %s is not overwritten; "reload" shows the current one', async (kind, id, own) => {
    const { user, state } = await renderChosen(kind, id, own);
    const record = (kind === 'State' ? state.states : state.actions).find((entry) => entry.id === id)!;
    Object.assign(record, { name: 'Other', version: 3 });
    await user.type(panel(`${kind} “${own}”`).getByRole('textbox', { name: 'Name' }), 'x');
    await user.click(panel(`${kind} “${own}”`).getByRole('button', { name: 'Save' }));
    await user.click(await panel(`${kind} “${own}”`).findByRole('button', { name: 'Reload' }));
    await screen.findByRole('heading', { name: `${kind} “Other”` });
    expect(record).toMatchObject({ name: 'Other', version: 3 });
    await focusStays();
  });
});

/** What someone else does with the state "sliced": how the choice names it then, and its row in the list. */
const CHANGED_BY_OTHERS: [string, string, string[] | undefined, (state: StatesState) => void][] = [
  ['deactivated', 'sliced (inactive)', ['sliced', 'sliced', '0', 'No'], (state) => {
    state.states[2]!.active = false;
  }],
  ['deleted', 'sliced (deleted)', undefined, (state) => {
    state.states.splice(2, 1);
  }],
];

describe('creating and editing actions (W09.1)', () => {
  it('W09.1, Q-UX-1: a new action by keyboard only: name, symbol with the arrow keys, proposed state', async () => {
    const { user, server, router } = await renderPage();
    const dialog = await openDialog(user, 'New action');
    const symbols = within(dialog.getByRole('radiogroup', { name: 'Symbol' })).getAllByRole('radio');
    expect(symbols).toHaveLength(20);
    expect(symbols.every((symbol) => (symbol.getAttribute('aria-label') ?? '') !== '')).toBe(true);
    dialog.getByRole('textbox', { name: 'Name' }).focus();
    await user.keyboard('Slice');
    await user.tab();
    expect(dialog.getByRole('radio', { name: 'Other' })).toHaveFocus();
    await user.keyboard('{ArrowUp}{ArrowUp}{ArrowDown}'); // open, dry, open
    expect(dialog.getByRole('radio', { name: 'Open' })).toBeChecked();
    await user.tab();
    const states = dialog.getByRole('combobox', { name: 'Proposed state' });
    expect(states).toHaveFocus();
    expect(choices(states)).toEqual(['None', 'cooked', 'sliced', 'thawed']); // no inactive one
    await user.selectOptions(states, 'sliced');
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    const heading = await screen.findByRole('heading', { name: 'Action “Slice”' });
    expect(await sent(server.requestsTo('POST', ACTIONS_PATH)[0]))
      .toEqual({ name: 'Slice', icon: 'OPEN', defaultStateId: 3, active: true });
    expect(router.currentRoute.value.query).toEqual({ action: '100' });
    await vi.waitFor(() => expect(heading).toHaveFocus());
    await vi.waitFor(() => expect(rowOf(actionTable(), 'Slice')).toEqual(['Slice', 'sliced', '0', 'Yes']));
    // the state is used now: its count follows, so it is no longer offered for deletion
    await vi.waitFor(() => expect(rowOf(stateTable(), 'sliced')?.[2]).toBe('1'));
  });

  it('W09.1: symbol and proposed state are changed and cleared; without a state the property is left out', async () => {
    const { user, server, state } = await renderChosen('Action', 2, 'Thaw');
    await user.click(panel('Action “Thaw”').getByRole('radio', { name: 'Soak' }));
    await user.selectOptions(proposal('Action “Thaw”'), 'None');
    await user.click(panel('Action “Thaw”').getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(rowOf(actionTable(), 'Thaw')?.[1]).toBe('–'));
    expect(await sent(server.requestsTo('PUT', `${ACTIONS_PATH}/2`)[0]))
      .toEqual({ name: 'Thaw', icon: 'SOAK', active: true, version: 0 });
    expect(state.actions[1]).toMatchObject({ icon: 'SOAK', version: 1 });
    await vi.waitFor(() => expect(rowOf(stateTable(), 'thawed')?.[2]).toBe('0'));
    await focusStays();
  });

  it('W09.1: an inactive proposed state stays on offer where it is, and only there', async () => {
    const { user, state } = await renderChosen('Action', 3, 'Pickle');
    await vi.waitFor(() => expect(choices(proposal('Action “Pickle”')))
      .toEqual(['None', 'cooked', 'pickled (inactive)', 'sliced', 'thawed']));
    expect(proposal('Action “Pickle”')).toHaveDisplayValue('pickled (inactive)');
    await replace(user, panel('Action “Pickle”').getByRole('textbox', { name: 'Name' }), 'Preserve');
    await user.click(panel('Action “Pickle”').getByRole('button', { name: 'Save' }));
    await screen.findByRole('heading', { name: 'Action “Preserve”' });
    expect(state.actions[2]).toMatchObject({ defaultStateId: 4 });
    await user.selectOptions(proposal('Action “Preserve”'), 'cooked');
    await user.click(panel('Action “Preserve”').getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(choices(proposal('Action “Preserve”')))
      .toEqual(['None', 'cooked', 'sliced', 'thawed']));
  });

  it.each(CHANGED_BY_OTHERS)('W09.1: a state someone else %s meanwhile is refused at the field of the dialog; the choice and '
    + 'the list of the states are read again, the input stays', async (_what, shown, row, change) => {
    const { user, state } = await renderPage();
    const dialog = await openDialog(user, 'New action');
    const inDialog = () => dialog.getByRole('combobox', { name: 'Proposed state' });
    await vi.waitFor(() => expect(choices(inDialog())).toContain('sliced'));
    await user.type(dialog.getByRole('textbox', { name: 'Name' }), 'Slice');
    await user.selectOptions(inDialog(), 'sliced');
    change(state);
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    await vi.waitFor(() => expect(inDialog()).toHaveAccessibleDescription(UNAVAILABLE));
    expect(inDialog()).toHaveDisplayValue(shown);
    expect(inDialog()).toHaveFocus();
    expect(dialog.getByRole('textbox', { name: 'Name' })).toHaveValue('Slice');
    await vi.waitFor(() => expect(rowOf(stateTable(), 'sliced')).toEqual(row));
    await user.selectOptions(inDialog(), 'None');
    expect(choices(inDialog())).toEqual(['None', 'cooked', 'thawed']); // once another one is chosen it is gone
  });

  it.each(CHANGED_BY_OTHERS)('W09.1: a state someone else %s meanwhile is refused the same way at the field of the panel', async (_what, shown, row, change) => {
    const { user, server, state } = await renderChosen('Action', 2, 'Thaw');
    await vi.waitFor(() => expect(choices(proposal('Action “Thaw”'))).toContain('sliced'));
    await user.type(panel('Action “Thaw”').getByRole('textbox', { name: 'Name' }), '!');
    await user.selectOptions(proposal('Action “Thaw”'), 'sliced');
    change(state);
    await user.click(panel('Action “Thaw”').getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(proposal('Action “Thaw”')).toHaveAccessibleDescription(UNAVAILABLE));
    expect(proposal('Action “Thaw”')).toHaveDisplayValue(shown);
    expect(proposal('Action “Thaw”')).toHaveFocus();
    expect(panel('Action “Thaw”').getByRole('textbox', { name: 'Name' })).toHaveValue('Thaw!');
    await vi.waitFor(() => expect(rowOf(stateTable(), 'sliced')).toEqual(row));
    await user.click(panel('Action “Thaw”').getByRole('button', { name: 'Save' }));
    await settle();
    expect(server.requestsTo('PUT', `${ACTIONS_PATH}/2`)).toHaveLength(1); // not sent again with that state
  });

  it('W09.1: the form offers a state that someone else added since the page was opened', async () => {
    const { user, state } = await renderChosen('Action', 1, 'Cook');
    await vi.waitFor(() => expect(choices(proposal('Action “Cook”'))).toContain('sliced'));
    state.states.push({ ...state.states[0]!, id: 50, name: 'baked' });
    const dialog = await openDialog(user, 'New action');
    await vi.waitFor(() => expect(choices(dialog.getByRole('combobox', { name: 'Proposed state' }))).toContain('baked'));
  });

  it('W09.1, W00.7: when the states cannot be loaded, the form says so; "try again" leads to the field', async () => {
    let fails = true;
    const { user } = await renderChosen('Action', 1, 'Cook', { before: (server) => {
      const answer = server.handlerFor('GET', STATES_PATH);
      server.on('GET', STATES_PATH, (request) => (fails && new URL(request.url).searchParams.get('size') === '500'
        ? Promise.reject(new TypeError('offline')) : answer(request)));
    } });
    expect(await screen.findByText('The states to choose from could not be loaded.')).toBeInTheDocument();
    expect(proposal('Action “Cook”')).toHaveDisplayValue('cooked');
    expect(rowOf(actionTable(), 'Cook')?.[1]).toBe('cooked'); // named, without its colour
    fails = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    await vi.waitFor(() => expect(proposal('Action “Cook”')).toHaveFocus());
  });
});

describe('the actions follow the states of the page (W09.1)', () => {
  it('W09.1: a renamed and recoloured state shows in the list of the actions', async () => {
    const { user } = await renderChosen('State', 1, 'cooked');
    await replace(user, panel('State “cooked”').getByRole('textbox', { name: 'Name' }), 'boiled');
    await replace(user, panel('State “cooked”').getByRole('textbox', { name: 'Colour' }), '#C0392B');
    await user.click(panel('State “cooked”').getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(rowOf(actionTable(), 'Cook')?.[1]).toBe('boiled'));
    await vi.waitFor(() => expect(colorOf(actionTable(), 'boiled')).toBe('rgb(192, 57, 43)'));
  });

  it('W09.1: a state someone else renamed has its new name in the list of the actions once the states are read again',
    async () => {
      const { user, server, state } = await renderPage();
      await vi.waitFor(() => expect(colorOf(actionTable(), 'thawed')).toBe('rgb(46, 134, 193)'));
      const reads = server.requestsTo('GET', ACTIONS_PATH).length;
      Object.assign(state.states[1]!, { name: 'defrosted', color: '#C0392B', active: false, version: 1 });
      await openDialog(user, 'New action'); // its choices are read when it opens
      await vi.waitFor(() => expect(within(screen.getByRole('table', { name: 'Actions', hidden: true }))
        .getByTitle('defrosted (inactive)')).toBeInTheDocument());
      expect(server.requestsTo('GET', ACTIONS_PATH)).toHaveLength(reads);
    });

  it('W09.1: a new choice that is deactivated or deleted on the page stays named and says so', async () => {
    const { user, server } = await renderChosen('Action', 2, 'Thaw');
    await vi.waitFor(() => expect(choices(proposal('Action “Thaw”'))).toContain('sliced'));
    await user.selectOptions(proposal('Action “Thaw”'), 'sliced');
    await chooseAction(user, stateTable(), 'sliced', 'Deactivate');
    await vi.waitFor(() => expect(proposal('Action “Thaw”')).toHaveAccessibleDescription(UNAVAILABLE));
    expect(proposal('Action “Thaw”')).toHaveDisplayValue('sliced (inactive)');
    await user.click(panel('Action “Thaw”').getByRole('button', { name: 'Save' }));
    await settle();
    expect(server.requestsTo('PUT', `${ACTIONS_PATH}/2`)).toHaveLength(0);
    expect(proposal('Action “Thaw”')).toHaveFocus();
    await chooseAction(user, stateTable(), 'sliced', 'Activate');
    await vi.waitFor(() => expect(proposal('Action “Thaw”')).not.toHaveAccessibleDescription(UNAVAILABLE));
    expect(proposal('Action “Thaw”')).toHaveDisplayValue('sliced');
    await chooseAction(user, stateTable(), 'sliced', 'Delete');
    await answerDeletion(user, 'sliced');
    await vi.waitFor(() => expect(proposal('Action “Thaw”')).toHaveAccessibleDescription(UNAVAILABLE));
    expect(proposal('Action “Thaw”')).toHaveDisplayValue('sliced (deleted)');
    await user.selectOptions(proposal('Action “Thaw”'), 'None');
    expect(choices(proposal('Action “Thaw”'))).toEqual(['None', 'cooked', 'thawed']); // not to be chosen again
    await vi.waitFor(() => expect(proposal('Action “Thaw”')).not.toHaveAccessibleDescription(UNAVAILABLE));
    await focusStays();
  });

  it('W09.1: the state an action already has is only marked inactive when it is deactivated', async () => {
    const { user, server } = await renderChosen('Action', 2, 'Thaw');
    await chooseAction(user, stateTable(), 'thawed', 'Deactivate');
    await vi.waitFor(() => expect(proposal('Action “Thaw”')).toHaveDisplayValue('thawed (inactive)'));
    expect(proposal('Action “Thaw”')).not.toHaveAccessibleDescription(UNAVAILABLE);
    await vi.waitFor(() => expect(rowOf(actionTable(), 'Thaw')?.[1]).toBe('thawed (inactive)'));
    await settle();
    expect(server.requestsTo('GET', `${ACTIONS_PATH}/2`)).toHaveLength(1); // the action itself has not changed
  });

  it('W09.1: a state created on the page is on offer for the next action', async () => {
    const { user } = await renderPage();
    const dialog = await openDialog(user, 'New state');
    await user.type(dialog.getByRole('textbox', { name: 'Name' }), 'baked');
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    await screen.findByRole('heading', { name: 'State “baked”' });
    const action = await openDialog(user, 'New action');
    await vi.waitFor(() => expect(choices(action.getByRole('combobox', { name: 'Proposed state' })))
      .toEqual(['None', 'baked', 'cooked', 'sliced', 'thawed']));
  });
});

describe('deleting and deactivating (W09.1)', () => {
  it('W09.1: the open panel of a state follows when an action that proposes it is deleted', async () => {
    const { user } = await renderChosen('State', 2, 'thawed');
    expect(panel('State “thawed”').getByText(/Actions that propose it: 1\./)).toBeInTheDocument();
    await chooseAction(user, actionTable(), 'Thaw', 'Delete');
    await answerDeletion(user, 'Thaw');
    expect(await panel('State “thawed”').findByText('The state is not used yet.')).toBeInTheDocument();
  });

  it.each([
    ['State', 3, 'sliced', STATES_PATH],
    ['Action', 2, 'Thaw', ACTIONS_PATH],
  ] as const)('W09.1: an unused %s is deleted; the chosen one leaves the page without a choice, the focus stays',
    async (kind, id, name, path) => {
      const { user, server, router } = await renderChosen(kind, id, name);
      await chooseAction(user, tableOf(kind), name, 'Delete');
      await answerDeletion(user, name);
      await vi.waitFor(() => expect(names(tableOf(kind))).not.toContain(name));
      expect(server.requestsTo('DELETE', `${path}/${id}`)[0]?.headers.get('If-Match')).toBe('"0"');
      await vi.waitFor(() => expect(router.currentRoute.value.query).toEqual({}));
      await focusStays();
    });

  it.each([
    ['State', 'cooked', `${STATES_PATH}/1`, { name: 'cooked', color: '#7A3E8E' }],
    ['Action', 'Cook', `${ACTIONS_PATH}/1`, { name: 'Cook', icon: 'COOK', defaultStateId: 1 }],
  ] as const)('W09.1: a %s in use offers no "delete", but can be deactivated and activated again', async (kind, name,
    path, body) => {
    const { user, server } = await renderPage();
    const menu = await openMenu(user, within(tableOf(kind)).getByRole('button', { name: `Actions for ${name}` }));
    expect(within(menu).getByRole('menuitem', { name: 'Deactivate' })).toBeInTheDocument();
    expect(within(menu).queryByRole('menuitem', { name: 'Delete' })).toBeNull();
    await closeMenu(user, menu);
    await chooseAction(user, tableOf(kind), name, 'Deactivate');
    await vi.waitFor(() => expect(rowOf(tableOf(kind), name)?.at(-1)).toBe('No'));
    expect(await sent(server.requestsTo('PUT', path)[0])).toEqual({ ...body, active: false, version: 0 });
    await focusStays();
    await chooseAction(user, tableOf(kind), name, 'Activate');
    await vi.waitFor(() => expect(rowOf(tableOf(kind), name)?.at(-1)).toBe('Yes'));
  });

  it.each([
    ['State', 'sliced', 'The state is in use and cannot be deleted. Deactivate it instead.'],
    ['Action', 'Thaw', 'The action is in use and cannot be deleted. Deactivate it instead.'],
  ] as const)('W09.1: a %s that came into use meanwhile stays, with the server\'s reason and "deactivate"',
    async (kind, name, reason) => {
      const { user, state } = await renderPage();
      const record = [...state.states, ...state.actions].find((entry) => entry.name === name)!;
      record.transitions = 1;
      await chooseAction(user, tableOf(kind), name, 'Delete');
      await answerDeletion(user, name);
      const message = (await screen.findByText(reason)).closest('[role="alert"]') as HTMLElement;
      const deactivate = within(message).getByRole('button', { name: 'Deactivate' });
      await vi.waitFor(() => expectReady(deactivate)); // the list is read again first
      await user.click(deactivate);
      await vi.waitFor(() => expect(record.active).toBe(false));
      await vi.waitFor(() => expect(screen.queryByText(reason)).toBeNull());
      await focusStays();
    });

  it('W09.1, Q-I18N-3: shown refusals follow a language switch, in the list and at the field', async () => {
    const { user, server, state } = await renderChosen('Action', 2, 'Thaw');
    await vi.waitFor(() => expect(choices(proposal('Action “Thaw”'))).toContain('sliced'));
    await user.selectOptions(proposal('Action “Thaw”'), 'sliced');
    await chooseAction(user, stateTable(), 'sliced', 'Deactivate');
    await vi.waitFor(() => expect(proposal('Action “Thaw”')).toHaveAccessibleDescription(UNAVAILABLE));
    state.states[0]!.version = 4;
    await chooseAction(user, stateTable(), 'cooked', 'Deactivate');
    await screen.findByText(CONFLICT);
    await switchLanguage(server, user, 'Deutsch');
    expect(await screen.findByText(/^Diese Einträge wurden inzwischen von jemand anderem geändert/)).toBeInTheDocument();
    expect(screen.getByRole('combobox', { name: 'Vorgeschlagener Zustand' }))
      .toHaveAccessibleDescription(/^Der gewählte Zustand wurde deaktiviert oder gelöscht/);
  });
});

describe('two lists on one page (W09.1, W00.7)', () => {
  it('W09.1, W00.7: leaving a dirty form for the other list asks once; one record of the page is chosen', async () => {
    const { user, router } = await renderChosen('State', 3, 'sliced');
    await user.type(panel('State “sliced”').getByRole('textbox', { name: 'Name' }), 'x');
    await user.click(screen.getByRole('link', { name: 'Thaw' }));
    let question = await screen.findByRole('alertdialog', { name: 'Discard changes?' });
    await user.click(within(question).getByRole('button', { name: 'Keep editing' }));
    await settle();
    expect(router.currentRoute.value.query).toEqual({ state: '3' });
    await user.click(screen.getByRole('link', { name: 'Thaw' }));
    question = await screen.findByRole('alertdialog', { name: 'Discard changes?' });
    await user.click(within(question).getByRole('button', { name: 'Discard changes' }));
    const heading = await screen.findByRole('heading', { name: 'Action “Thaw”' });
    await vi.waitFor(() => expect(heading).toHaveFocus());
    expect(router.currentRoute.value.query).toEqual({ action: '2' });
    expect(screen.queryByRole('alertdialog')).toBeNull();
    expect(screen.getByText('Choose a state to see and edit it.')).toBeInTheDocument();
  });

  it('W09.1, W00.7: an address with a record of each list shows the state only and drops the other', async () => {
    const { router } = await renderPage('/states?state=3&action=1');
    await screen.findByRole('heading', { name: 'State “sliced”' });
    await vi.waitFor(() => expect(router.currentRoute.value.query).toEqual({ state: '3' }));
    expect(screen.queryByRole('heading', { name: /^Action “/ })).toBeNull();
  });

  it.each([
    ['?state=999', 'This state no longer exists.'],
    ['?state=abc', 'This state no longer exists.'],
    ['?action=999', 'This action no longer exists.'],
    ['?action=-1', 'This action no longer exists.'],
  ])('W09.1: the address %s says that there is no such record', async (query, text) => {
    await renderPage(`/states${query}`);
    expect(await screen.findByText(text)).toBeInTheDocument();
  });

  it('W09.1, W00.7: a state deleted by someone else is gone in the panel, the lists show the rest', async () => {
    const { user, state } = await renderChosen('State', 3, 'sliced');
    state.states.splice(2, 1);
    await user.type(panel('State “sliced”').getByRole('textbox', { name: 'Name' }), 'x');
    await user.click(panel('State “sliced”').getByRole('button', { name: 'Save' }));
    expect(await screen.findByText('This state no longer exists.')).toBeInTheDocument();
    await vi.waitFor(() => expect(names(stateTable())).not.toContain('sliced'));
    await focusStays();
  });

  it('W09.1, W00.7: deactivating the action being edited keeps the input and saves it without a conflict', async () => {
    const { user, state } = await renderChosen('Action', 2, 'Thaw');
    await user.type(panel('Action “Thaw”').getByRole('textbox', { name: 'Name' }), '!');
    await chooseAction(user, actionTable(), 'Thaw', 'Deactivate');
    await vi.waitFor(() => expect(panel('Action “Thaw”').getByRole('checkbox', { name: 'Active' })).not.toBeChecked());
    await user.click(panel('Action “Thaw”').getByRole('button', { name: 'Save' }));
    await screen.findByRole('heading', { name: 'Action “Thaw!”' });
    expect(state.actions[1]).toMatchObject({ name: 'Thaw!', active: false, version: 2 });
  });

  it('W09.1, W00.7: states changed while they are read for the actions are read once more', async () => {
    let hold = false;
    let open: () => void = () => undefined;
    const gate = new Promise<void>((resolve) => {
      open = resolve;
    });
    const { user } = await renderChosen('Action', 3, 'Pickle', { before: (server) => {
      const answer = server.handlerFor('GET', STATES_PATH);
      server.on('GET', STATES_PATH, async (request) => {
        const read = await answer(request); // the state before the second change
        if (hold && new URL(request.url).searchParams.get('size') === '500') {
          await gate;
        }
        return read;
      });
    } });
    await vi.waitFor(() => expect(choices(proposal('Action “Pickle”'))).toHaveLength(5));
    hold = true;
    await chooseAction(user, stateTable(), 'sliced', 'Deactivate');
    await vi.waitFor(() => expect(rowOf(stateTable(), 'sliced')?.at(-1)).toBe('No'));
    await chooseAction(user, stateTable(), 'cooked', 'Deactivate');
    await vi.waitFor(() => expect(rowOf(stateTable(), 'cooked')?.at(-1)).toBe('No'));
    open();
    await vi.waitFor(() => expect(choices(proposal('Action “Pickle”'))).toEqual(['None', 'pickled (inactive)', 'thawed']));
  });
});

describe('CSV export of both lists (W09.1, W00.6)', () => {
  afterEach(() => {
    vi.restoreAllMocks();
  });

  /** Presses the export of a list and answers the text of the file (without its byte order mark). */
  async function exported(user: User, name: 'States' | 'Actions'): Promise<string> {
    const file = new Promise<Blob>((resolve) => {
      Object.assign(URL, {
        createObjectURL: (blob: Blob) => {
          resolve(blob);
          return 'blob:test/1';
        },
        revokeObjectURL: () => undefined,
      });
    });
    vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => undefined);
    await user.click(section(name).getByRole('button', { name: 'Export CSV' }));
    return (await file).text();
  }

  it('W09.1, W00.6: the states with the code of their colour', async () => {
    const { user } = await renderPage();
    expect(await exported(user, 'States')).toBe('Name,Colour,Uses,Active\r\n'
      + 'cooked,#7A3E8E,6,Yes\r\ndried,#A0522D,0,No\r\npickled,#6B8E23,1,No\r\nsliced,#F3C623,0,Yes\r\n'
      + 'thawed,#2E86C1,1,Yes\r\n');
  });

  it('W09.1, W00.6: the actions with the label of their symbol and the proposed state', async () => {
    const { user } = await renderPage('/states', { before: (server) => {
      server.views.set('states.actions', { version: 0, content: { columns: { icon: true } } });
    } });
    await vi.waitFor(() => expect(rowOf(actionTable(), 'Pickle')?.[2]).toBe('pickled (inactive)')); // states loaded
    expect(await exported(user, 'Actions')).toBe('Name,Symbol,Proposed state,Uses,Active\r\n'
      + 'Bless,Other,,0,No\r\nCook,Cook,cooked,2,Yes\r\nPickle,Pickle,pickled (inactive),0,Yes\r\n'
      + 'Thaw,Thaw,thawed,0,Yes\r\n');
  });
});
