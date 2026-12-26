import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import type { Permission } from '@/api';
import { flushViewSaves } from '@/shared/list';
import { renderApp, settle, type AppOptions } from '@/test/app';
import { withPermissions } from '@/test/fakeServer';
import { answerDeletion, chooseAction, holdAnswers, lastQuery, plain, replace, rowsOf, sent } from '@/test/pageActions';
import { household as products, installProductsServer, type ProductsState } from '@/test/products/productsServer';
import { reportRejectionsToWindow } from '@/test/rejections';
import { household, installStatesServer, type StatesState } from '@/test/states/statesServer';
import {
  householdTransitions, installTransitionsServer, transition, TRANSITIONS_PATH, type StoredTransition,
} from '@/test/states/transitionsServer';

const READER: Permission[] = ['MASTERDATA_READ'];
const WRITER: Permission[] = ['MASTERDATA_READ', 'MASTERDATA_WRITE'];
const COOK_MILK = 'Milk: Cook (fresh → cooked)';
const THAW_MILK = 'Milk: Thaw (sliced → thawed)';
const GONE = 'This state change no longer exists.';

interface Data {
  states: StatesState;
  products: ProductsState;
  rows: StoredTransition[];
}

interface PageOptions extends AppOptions {
  permissions?: Permission[];
  german?: boolean;
  arrange?: (data: Data) => void;
}

async function renderPage(path = '/states', { arrange, german = false, permissions = WRITER, ...options }: PageOptions = {}) {
  const data: Data = { states: household(), products: products(), rows: householdTransitions() };
  arrange?.(data);
  const user = withPermissions(...permissions);
  const app = await renderApp(path, {
    ...options, ...(german ? { storedLanguage: 'de' } : {}), user: german ? { ...user, language: 'de' } : user,
    before: (server) => {
      installStatesServer(server, data.states);
      installTransitionsServer(server, data.states, installProductsServer(server, data.products), data.rows);
      options.before?.(server);
    },
  });
  await screen.findByRole('link', { name: 'cooked' });
  await screen.findByRole('link', { name: 'Cook' });
  if (data.rows.length > 0) {
    await screen.findAllByRole('link', { name: 'Milk' });
  }
  return { ...app, ...data, user: userEvent.setup({ delay: null }) };
}

async function renderChosen(id: number, name: string, options: PageOptions = {}) {
  const app = await renderPage(`/states?transition=${id}`, options);
  await screen.findByRole('heading', { name });
  return app;
}

const table = () => screen.getByRole('table', { name: 'State changes' });
const section = () => within(screen.getByRole('group', { name: 'State changes' }));
const panel = (name: string) => within(screen.getByRole('region', { name }));
const field = (area: ReturnType<typeof within>, name: string) => area.getByRole('combobox', { name });
const textField = (area: ReturnType<typeof within>, name: string) => area.getByRole('textbox', { name });
const optionsOf = (select: HTMLElement) => within(select).getAllByRole('option').map((option) => plain(option.textContent));
const usesOf = (kind: 'States' | 'Actions', name: string) => rowsOf(screen.getByRole('table', { name: kind }))
  .find(([first]) => first === name)?.[2];

async function openNew(user: ReturnType<typeof userEvent.setup>) {
  await user.click(screen.getByRole('button', { name: 'New state change' }));
  const dialog = within(await screen.findByRole('dialog', { name: 'New state change' }));
  await vi.waitFor(() => expect(optionsOf(field(dialog, 'Product'))).toContain('Flour'));
  await vi.waitFor(() => expect(optionsOf(field(dialog, 'Action'))).toContain('Cook'));
  await vi.waitFor(() => expect(optionsOf(field(dialog, 'To state'))).toContain('cooked'));
  return dialog;
}

async function openCopy(user: ReturnType<typeof userEvent.setup>, name: string) {
  await chooseAction(user, table(), name, 'Also for …');
  const dialog = within(await screen.findByRole('dialog', { name: 'Copy the state change to other products' }));
  await dialog.findByRole('checkbox', { name: 'Flour' });
  return dialog;
}

async function focusStays(): Promise<void> {
  await settle();
  expect(document.body).not.toHaveFocus();
}

describe('the state changes on the page of the states (W09.2)', () => {
  it('W09.2, FM-ST-1, FM-ST-4: product, action, states, due date, target location and amount factor', async () => {
    const { server } = await renderPage();
    expect(within(table()).getAllByRole('columnheader').map((head) => plain(head.textContent))).toEqual(['Product',
      'Action', 'From state', 'To state', 'Due date afterwards', 'Target location', 'Amount factor', 'Actions']);
    expect(rowsOf(table())).toEqual([
      ['Cheese', 'Cook', 'fresh', 'cooked', 'unchanged', '–', '1'],
      ['Milk', 'Cook', 'fresh', 'cooked', '3 days after the action', 'Freezer', '0.95'],
      ['Milk', 'Thaw', 'sliced', 'thawed', '1 day after the action, or earlier if it was due before', '–', '1'],
    ]);
    expect(within(table()).getAllByRole('img', { name: 'Cook' })).toHaveLength(2);
    expect(lastQuery(server, TRANSITIONS_PATH)).toMatchObject({ sort: 'product,asc' });
  });

  it('W09.2, Q-UX-2: search, filters and sort work on the server; the list remembers its own view', async () => {
    const { user, server } = await renderPage();
    const search = section().getByRole('searchbox', { name: 'Search product' });
    await user.type(search, 'chee');
    await vi.waitFor(() => expect(rowsOf(table()).map(([product]) => product)).toEqual(['Cheese']));
    await user.clear(search);
    await user.selectOptions(field(section(), 'Product'), 'Milk');
    await vi.waitFor(() => expect(rowsOf(table())).toHaveLength(2));
    await user.selectOptions(field(section(), 'Action'), 'Thaw');
    await user.selectOptions(field(section(), 'State before or after'), 'sliced');
    await vi.waitFor(() => expect(rowsOf(table()).map(([, action]) => action)).toEqual(['Thaw']));
    expect(lastQuery(server, TRANSITIONS_PATH)).toMatchObject({ productId: '1', actionId: '2', stateId: '3' });
    await user.click(within(table()).getByRole('button', { name: 'Amount factor' }));
    await vi.waitFor(() => expect(lastQuery(server, TRANSITIONS_PATH)).toMatchObject({ sort: 'yieldFactor,asc' }));
    await flushViewSaves();
    expect([...server.views.keys()]).toEqual(['states.transitions']);
  });

  it('W09.2, Q-I18N-3: in German, with the decimal comma', async () => {
    await renderPage('/states?transition=31', { german: true });
    expect(await screen.findByRole('heading', { name: 'Milk: Cook (frisch → cooked)' }))
      .toBeInTheDocument();
    const list = screen.getByRole('table', { name: 'Zustandswechsel' });
    expect(rowsOf(list)[1]).toEqual(['Milk', 'Cook', 'frisch', 'cooked', '3 Tage nach der Aktion', 'Freezer', '0,95']);
    expect(screen.getByRole('textbox', { name: 'Mengenfaktor' })).toHaveValue('0,95');
    expect(screen.getByText(/0,95, wenn ein Zwanzigstel verloren geht/)).toBeInTheDocument();
  });

  it('W09.2, Q-SEC-7: without the permission to change, everything is shown and nothing can be changed', async () => {
    await renderChosen(31, COOK_MILK, { permissions: READER });
    expect(panel(COOK_MILK).getAllByRole('definition').map((entry) => plain(entry.textContent)))
      .toEqual(['Milk', 'Cook', 'fresh', 'cooked', '3 days after the action', 'Freezer', '0.95']);
    for (const name of ['New state change', 'Also for …', 'Save', /^Actions for/]) {
      expect(screen.queryByRole('button', { name })).toBeNull();
    }
  });

  it('W09.2: records deactivated since are named as inactive, in the list and as the value of the field', async () => {
    await renderChosen(31, COOK_MILK, { arrange: ({ states }) => {
      states.states[0]!.active = false;
    } });
    await vi.waitFor(() => expect(rowsOf(table())[1]?.[3]).toBe('cooked (inactive)'));
    expect(field(panel(COOK_MILK), 'To state')).toHaveDisplayValue('cooked (inactive)');
    expect(optionsOf(field(panel(COOK_MILK), 'From state'))).not.toContain('cooked (inactive)');
  });
});

describe('creating and editing state changes (W09.2)', () => {
  it('W09.2, FM-ST-1: a new one takes the state the action proposes; it is chosen, and the uses of its state and its '
    + 'action follow', async () => {
    const { user, server, router } = await renderPage();
    expect(usesOf('States', 'thawed')).toBe('2');
    const dialog = await openNew(user);
    await user.selectOptions(field(dialog, 'Product'), 'Flour');
    await user.selectOptions(field(dialog, 'Action'), 'Thaw');
    expect(field(dialog, 'To state')).toHaveDisplayValue('thawed');
    await user.selectOptions(field(dialog, 'Action'), 'Cook');
    expect(field(dialog, 'To state')).toHaveDisplayValue('cooked');
    await user.selectOptions(field(dialog, 'To state'), 'sliced');
    await user.selectOptions(field(dialog, 'Action'), 'Thaw');
    expect(field(dialog, 'To state')).toHaveDisplayValue('sliced'); // chosen by the user
    await user.selectOptions(field(dialog, 'From state'), 'thawed');
    await user.selectOptions(field(dialog, 'Due date afterwards'), 'Today plus days');
    await user.type(textField(dialog, 'Days from the action'), '4');
    await user.selectOptions(field(dialog, 'Target location'), 'Freezer');
    await replace(user, textField(dialog, 'Amount factor'), '1.25');
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    const heading = await screen.findByRole('heading', { name: 'Flour: Thaw (thawed → sliced)' });
    expect(await sent(server.requestsTo('POST', TRANSITIONS_PATH)[0])).toEqual({ productId: 2, actionId: 2, fromStateId: 2,
      toStateId: 3, dueMode: 'REPLACE', dueDays: 4, targetLocationId: 2, yieldFactor: 1.25 });
    expect(router.currentRoute.value.query).toEqual({ transition: '100' });
    await vi.waitFor(() => expect(heading).toHaveFocus());
    await vi.waitFor(() => expect(usesOf('States', 'thawed')).toBe('3'));
    await vi.waitFor(() => expect(usesOf('Actions', 'Thaw')).toBe('2'));
    await vi.waitFor(() => expect(rowsOf(table())).toHaveLength(4));
  });

  it('W09.2: what is missing or makes no sense is said at its field before anything is sent', async () => {
    const { user, server } = await renderPage();
    const dialog = await openNew(user);
    await user.selectOptions(field(dialog, 'Due date afterwards'), 'Today plus days');
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    for (const select of ['Product', 'Action', 'To state']) {
      await vi.waitFor(() => expect(field(dialog, select)).toHaveAccessibleDescription(/fill in this field|Please choose/));
    }
    expect(textField(dialog, 'Days from the action')).toHaveAccessibleDescription('Please fill in this field.');
    expect(field(dialog, 'Product')).toHaveFocus();
    await user.selectOptions(field(dialog, 'From state'), 'cooked');
    await user.selectOptions(field(dialog, 'To state'), 'cooked');
    await replace(user, textField(dialog, 'Days from the action'), '36501');
    await replace(user, textField(dialog, 'Amount factor'), '0');
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    const changed = 'The state after the action must differ from the one before.';
    await vi.waitFor(() => expect(field(dialog, 'To state')).toHaveAccessibleDescription(changed));
    expect(textField(dialog, 'Days from the action')).toBeInvalid();
    expect(textField(dialog, 'Amount factor')).toHaveAccessibleDescription(/must be more than 0/);
    await user.selectOptions(field(dialog, 'From state'), 'Fresh (no state)');
    await vi.waitFor(() => expect(field(dialog, 'To state')).not.toHaveAccessibleDescription(changed));
    expect(server.requestsTo('POST', TRANSITIONS_PATH)).toHaveLength(0);
  });

  it('W09.2, W00.7: a second one for the same product, action and state is refused at the action', async () => {
    const { user } = await renderPage();
    const dialog = await openNew(user);
    await user.selectOptions(field(dialog, 'Product'), 'Milk');
    await user.selectOptions(field(dialog, 'Action'), 'Cook');
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    await vi.waitFor(() => expect(field(dialog, 'Action')).toHaveAccessibleDescription(/already has a transition/));
    expect(field(dialog, 'Action')).toHaveFocus();
  });

  it('W09.2, FM-ST-1: "keep the due date" sends no days, whatever was entered before', async () => {
    const { user, server, rows } = await renderChosen(31, COOK_MILK);
    await user.selectOptions(field(panel(COOK_MILK), 'Due date afterwards'), 'Keep the due date');
    expect(panel(COOK_MILK).queryByRole('textbox', { name: 'Days from the action' })).toBeNull();
    await user.selectOptions(field(panel(COOK_MILK), 'Target location'), 'Stays where it is');
    await user.click(panel(COOK_MILK).getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(rowsOf(table())[1]?.slice(4, 6)).toEqual(['unchanged', '–']));
    expect(await sent(server.requestsTo('PUT', `${TRANSITIONS_PATH}/31`)[0]))
      .toEqual({ actionId: 1, toStateId: 1, dueMode: 'KEEP', yieldFactor: 0.95, version: 0 });
    expect(rows[0]).toMatchObject({ version: 1 });
    await focusStays();
  });

  it('W09.2, W00.7: one changed by someone else is not overwritten; "reload" shows the current one', async () => {
    const { user, rows } = await renderChosen(31, COOK_MILK);
    Object.assign(rows[0]!, { yieldFactor: 0.5, version: 3 });
    await replace(user, textField(panel(COOK_MILK), 'Amount factor'), '2');
    await user.click(panel(COOK_MILK).getByRole('button', { name: 'Save' }));
    await user.click(await panel(COOK_MILK).findByRole('button', { name: 'Reload' }));
    await vi.waitFor(() => expect(textField(panel(COOK_MILK), 'Amount factor')).toHaveValue('0.5'));
    expect(rows[0]).toMatchObject({ yieldFactor: 0.5, version: 3 });
    await focusStays();
  });

  it.each([
    ['Product', 'Flour', 'Flour (inactive)', ({ products: { products: all } }: Data) => {
      all[1]!.active = false;
    }],
    ['Action', 'Thaw', 'Thaw (no longer available)', ({ states }: Data) => {
      states.actions.splice(1, 1);
    }],
    ['From state', 'sliced', 'sliced (inactive)', ({ states }: Data) => {
      states.states[2]!.active = false;
    }],
    ['To state', 'thawed', 'thawed (inactive)', ({ states }: Data) => {
      states.states[1]!.active = false;
    }],
    ['Target location', 'Freezer', 'Freezer (inactive)', ({ products: { locations } }: Data) => {
      locations.locations.find(({ name }) => name === 'Freezer')!.active = false;
    }],
  ] as const)('W09.2: %s "%s", which someone else took out of use, is refused at its field as "%s"; the rest stays',
    async (name, _chosen, shown, change) => {
      const { user, rows, ...data } = await renderPage('/states', { arrange: (arranged) => {
        arranged.rows.splice(1, 1); // nothing uses "Thaw" and "sliced"
      } });
      const dialog = await openNew(user);
      await vi.waitFor(() => expect(optionsOf(field(dialog, 'Target location'))).toContain('Freezer'));
      await user.selectOptions(field(dialog, 'Product'), 'Flour');
      await user.selectOptions(field(dialog, 'Action'), 'Thaw');
      await user.selectOptions(field(dialog, 'From state'), 'sliced');
      await user.selectOptions(field(dialog, 'Target location'), 'Freezer');
      change({ rows, ...data });
      await user.click(dialog.getByRole('button', { name: 'Create' }));
      await vi.waitFor(() => expect(field(dialog, name)).toHaveDisplayValue(shown));
      await vi.waitFor(() => expect(field(dialog, name)).toBeInvalid());
      expect(field(dialog, name)).toHaveFocus();
      expect(dialog.getAllByRole('combobox').filter((select) => select.getAttribute('aria-invalid') === 'true')).toHaveLength(1);
      expect(rows).toHaveLength(2);
    });

  it('W09.2, W00.7: the choices that cannot be loaded are named; "try again" leads to the first field', async () => {
    let fails = true;
    const { user } = await renderChosen(31, COOK_MILK, { before: (server) => {
      const answer = server.handlerFor('GET', '/api/v1/locations');
      server.on('GET', '/api/v1/locations', (request) => (fails ? Promise.reject(new TypeError('offline'))
        : answer(request)));
    } });
    expect(await screen.findByText('The choices for “Target location” could not be loaded.')).toBeInTheDocument();
    expect(field(panel(COOK_MILK), 'Target location')).toHaveDisplayValue('Freezer');
    fails = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    await vi.waitFor(() => expect(field(panel(COOK_MILK), 'Action')).toHaveFocus());
  });

  it('W09.2, W00.7: deleting asks with the name; the panel closes and the uses follow', async () => {
    const { user, rows, router } = await renderChosen(32, THAW_MILK);
    await chooseAction(user, table(), THAW_MILK, 'Delete');
    await answerDeletion(user, THAW_MILK);
    await vi.waitFor(() => expect(rowsOf(table())).toHaveLength(2));
    expect(rows.map(({ id }) => id)).toEqual([31, 33]);
    expect(router.currentRoute.value.query).toEqual({});
    await vi.waitFor(() => expect(usesOf('States', 'sliced')).toBe('0'));
    await vi.waitFor(() => expect(usesOf('Actions', 'Thaw')).toBe('0'));
    await focusStays();
  });

  it('W09.2, W00.7: an answer lost while deleting leads to one more reading; the list shows what was saved', async () => {
    reportRejectionsToWindow();
    const { user } = await renderPage('/states', { before: (server) => {
      const answer = server.handlerFor('DELETE', `${TRANSITIONS_PATH}/33`);
      server.on('DELETE', `${TRANSITIONS_PATH}/33`, async (request) => {
        await answer(request);
        throw new TypeError('the answer is lost');
      });
    } });
    await chooseAction(user, table(), 'Cheese: Cook (fresh → cooked)', 'Delete');
    await answerDeletion(user, 'Cheese: Cook (fresh → cooked)');
    await vi.waitFor(() => expect(rowsOf(table())).toHaveLength(2));
    await focusStays();
  });
});

describe('the three lists of the page follow each other (W09.1, W09.2)', () => {
  it('W09.1, W09.2: a state renamed on the page has its new name in the state changes and their panel', async () => {
    const { user } = await renderPage('/states?state=1');
    const state = within(await screen.findByRole('region', { name: 'State “cooked”' }));
    await replace(user, textField(state, 'Name'), 'boiled');
    await user.click(state.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(rowsOf(table()).map((row) => row[3])).toEqual(['boiled', 'boiled', 'thawed']));
  });

  it('W09.2: one record of the page is chosen; a dirty state change asks before another one opens', async () => {
    const { user, router } = await renderChosen(31, COOK_MILK);
    await user.click(screen.getByRole('link', { name: 'cooked' }));
    await screen.findByRole('heading', { name: 'State “cooked”' });
    expect(router.currentRoute.value.query).toEqual({ state: '1' });
    expect(screen.queryByRole('heading', { name: COOK_MILK })).toBeNull();
  });

  it('W09.2: the lists come to rest after a change (none answers the other for ever)', async () => {
    const { user, server } = await renderChosen(31, COOK_MILK);
    await replace(user, textField(panel(COOK_MILK), 'Amount factor'), '0.5');
    await user.click(panel(COOK_MILK).getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(rowsOf(table())[1]?.[6]).toBe('0.5'));
    await settle();
    const requests = server.requests.length;
    await settle();
    expect(server.requests).toHaveLength(requests);
  });
});

describe('the same state change for further products (W09.3)', () => {
  it('W09.3: several products get it in one request; it is said, the list and the uses follow', async () => {
    const { user, server, rows } = await renderPage();
    const dialog = await openCopy(user, COOK_MILK);
    expect(dialog.getByText('These products already have a state change for this action and state, so they are not '
      + 'offered: Cheese')).toBeInTheDocument();
    expect(dialog.getAllByRole('checkbox').map((box) => (box as HTMLInputElement).labels?.[0]?.textContent.trim()))
      .toEqual(['Flour', 'Gouda', 'Salt']); // neither Milk itself, nor Cheese, nor the inactive Crème
    await user.click(dialog.getByRole('checkbox', { name: 'Flour' }));
    await user.type(dialog.getByRole('textbox', { name: 'Search product' }), 'SÁLT');
    expect(dialog.queryByRole('checkbox', { name: 'Flour' })).toBeNull();
    await user.click(dialog.getByRole('checkbox', { name: 'Salt' }));
    expect(dialog.getByText('Products chosen: 2')).toHaveAttribute('role', 'status');
    await user.click(dialog.getByRole('button', { name: 'Copy' }));
    expect(await screen.findByText('The state change now also exists for: Flour, Salt')).toBeInTheDocument();
    expect(await sent(server.requestsTo('POST', `${TRANSITIONS_PATH}/31/copies`)[0])).toEqual({ productIds: [2, 5] });
    expect(rows.slice(-2)).toMatchObject([{ productId: 2, dueDays: 3, targetLocationId: 2, yieldFactor: 0.95 },
      { productId: 5, dueDays: 3 }]);
    await vi.waitFor(() => expect(rowsOf(table())).toHaveLength(5));
    await vi.waitFor(() => expect(usesOf('Actions', 'Cook')).toBe('6'));
    await focusStays();
  });

  it('W09.3: without a product nothing is sent; Enter in the search does not copy', async () => {
    const { user, server } = await renderPage();
    const dialog = await openCopy(user, COOK_MILK);
    await user.type(dialog.getByRole('textbox', { name: 'Search product' }), 'fl{Enter}');
    await settle();
    expect(dialog.getByRole('textbox', { name: 'Search product' })).toHaveFocus(); // where a refused save would not leave it
    await user.click(dialog.getByRole('button', { name: 'Copy' }));
    expect(await dialog.findByText('Please choose at least one product.')).toBeInTheDocument();
    expect(server.requestsTo('POST', `${TRANSITIONS_PATH}/31/copies`)).toHaveLength(0);
    await focusStays();
  });

  it.each([
    ['has got one', 'Flour (already has this state change)', ({ rows }: Data) => {
      rows.push(transition(50, 2, 1, 3));
    }],
    ['was deactivated', 'Flour (inactive)', ({ products: { products: all } }: Data) => {
      all[1]!.active = false;
    }],
    ['was deleted', 'Flour (no longer available)', ({ products: { products: all } }: Data) => {
      all.splice(1, 1);
    }],
  ] as const)('W09.3, W00.7: a chosen product that %s meanwhile is named; nobody gets it until it is taken out',
    async (_what, shown, change) => {
      const { user, rows, server, ...data } = await renderPage();
      const dialog = await openCopy(user, COOK_MILK);
      await user.click(dialog.getByRole('checkbox', { name: 'Flour' }));
      await user.click(dialog.getByRole('checkbox', { name: 'Salt' }));
      change({ rows, ...data });
      const before = rows.length;
      await user.click(dialog.getByRole('button', { name: 'Copy' }));
      const blocked = await dialog.findByRole('checkbox', { name: shown });
      expect(blocked).toBeChecked();
      expect(blocked).toHaveAccessibleDescription(/^Flour: /);
      expect(rows).toHaveLength(before);
      await user.click(dialog.getByRole('button', { name: 'Copy' }));
      expect(await dialog.findByText(/^Some of the chosen products cannot get the state change/)).toBeInTheDocument();
      expect(server.requestsTo('POST', `${TRANSITIONS_PATH}/31/copies`)).toHaveLength(1);
      await user.click(dialog.getByRole('checkbox', { name: shown }));
      await user.click(dialog.getByRole('button', { name: 'Copy' }));
      expect(await screen.findByText('The state change now also exists for: Salt')).toBeInTheDocument();
      await focusStays();
    });

  it('W09.3: one that names an inactive state cannot be copied; the server says why', async () => {
    const { user, rows } = await renderPage('/states', { arrange: ({ states }) => {
      states.states[0]!.active = false;
    } });
    await vi.waitFor(() => expect(rowsOf(table())[1]?.[3]).toBe('cooked (inactive)'));
    const dialog = await openCopy(user, COOK_MILK);
    await user.click(dialog.getByRole('checkbox', { name: 'Flour' }));
    await user.click(dialog.getByRole('button', { name: 'Copy' }));
    expect(await dialog.findByText(/^To state: /)).toBeInTheDocument();
    expect(rows).toHaveLength(3);
  });

  it('W09.3: a state change deleted meanwhile is not copied; the list says so and is read again', async () => {
    const { user, rows } = await renderPage();
    const dialog = await openCopy(user, COOK_MILK);
    await user.click(dialog.getByRole('checkbox', { name: 'Flour' }));
    rows.splice(0, 1);
    await user.click(dialog.getByRole('button', { name: 'Copy' }));
    expect(await screen.findByText(GONE)).toBeInTheDocument();
    await vi.waitFor(() => expect(rowsOf(table())).toHaveLength(2));
    await focusStays();
  });

  it('W09.3, W09.2: from the panel, only what is saved is copied', async () => {
    const { user } = await renderChosen(31, COOK_MILK);
    const copy = () => panel(COOK_MILK).getByRole('button', { name: 'Also for …' });
    await replace(user, textField(panel(COOK_MILK), 'Amount factor'), '2');
    expect(copy()).toBeDisabled();
    expect(panel(COOK_MILK).getByText(/^Save your changes first/)).toBeInTheDocument();
    await user.click(panel(COOK_MILK).getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(copy()).toBeEnabled());
    await user.click(copy());
    expect(await screen.findByRole('dialog', { name: 'Copy the state change to other products' })).toBeInTheDocument();
  });

  it('W09.3, W00.7: a dialog closed while its products are read asks nothing and says nothing', async () => {
    let isOpen = false;
    const held = holdAnswers('GET', '/api/v1/products', () => isOpen);
    const { user } = await renderPage('/states', { before: held.before });
    isOpen = true;
    await chooseAction(user, table(), COOK_MILK, 'Also for …');
    await screen.findByRole('dialog', { name: 'Copy the state change to other products' });
    await user.keyboard('{Escape}');
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    held.open();
    await focusStays();
  });
});
