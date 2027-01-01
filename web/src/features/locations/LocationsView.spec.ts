import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { Permission } from '@/api';
import { renderApp, settle, type AppOptions } from '@/test/app';
import { onPage, pageBecomes, titleShown } from '@/test/events';
import { problemResponse, testUser, withPermissions, type FakeServer } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import {
  CONTAINER_TYPES_PATH, household, installLocationsServer, LOCATIONS_PATH,
} from '@/test/locations/locationsServer';
import {
  answerDeletion, chooseAction, closeMenu, expectBusyWithFocus, expectReady, holdAnswers, lastQuery, openMenu, plain, replace, rowsOf,
  sent, type User,
} from '@/test/pageActions';
import { simulateKeys } from '@/test/products/scannerKeys';

/** The keys here are those of a person: as fast as a test sends them they would be a scan (W04.4). */
const speed = simulateKeys();
beforeEach(() => speed.likePerson());

const READER: Permission[] = ['MASTERDATA_READ'];
const WRITER: Permission[] = ['MASTERDATA_READ', 'MASTERDATA_WRITE'];
const IN_USE = 'The location is in use and cannot be deleted. Deactivate it instead.';
const CONFLICT = /^Someone else has changed these entries in the meantime/;

interface PageOptions extends AppOptions {
  permissions?: Permission[];
  /** Another address than the one of the chosen record. */
  path?: string;
}

async function renderPage(path = '/locations', options: PageOptions = {}) {
  const state = household();
  const app = await renderApp(path, {
    ...options, user: options.user ?? withPermissions(...(options.permissions ?? WRITER)),
    before: (server) => {
      installLocationsServer(server, state);
      options.before?.(server);
    },
  });
  await onPage(() => screen.queryByRole('link', { name: 'Fridge' }));
  await onPage(() => screen.queryByRole('link', { name: 'Screw jar' }));
  return { ...app, state, user: userEvent.setup({ delay: null }) };
}

async function renderChosen(kind: 'Location' | 'Container type', id: number, name: string, options: PageOptions = {}) {
  const parameter = kind === 'Location' ? 'location' : 'containerType';
  const app = await renderPage(options.path ?? `/locations?${parameter}=${id}`, options);
  await onPage(() => screen.queryByRole('heading', { name: `${kind} “${name}”` }));
  return app;
}

const locationTable = () => screen.getByRole('table', { name: 'Locations' });
const containerTable = () => screen.getByRole('table', { name: 'Container types' });
const panel = (title: string) => within(screen.getByRole('region', { name: title }));
const section = (name: string) => within(screen.getByRole('group', { name }));
const names = (table: HTMLElement) => within(table).queryAllByRole('rowheader').map((cell) => plain(cell.textContent));
const orderList = (name: string) => screen.getByRole('list', { name });
/** The names in the order list, read from the handles. */
const orderOf = (list: HTMLElement) => within(list).getAllByRole('button', { name: /^Move “[^”]*”$/ })
  .map((handle) => (handle.getAttribute('aria-label') ?? handle.textContent).trim().slice('Move “'.length, -1));

async function openOrder(user: User, part: 'Locations' | 'Container types') {
  const head = screen.getAllByRole('button', { name: 'Change order' })[part === 'Locations' ? 0 : 1]!;
  await user.click(head);
  return onPage(() => screen.queryByRole('list', { name: `${part} in their order` }));
}

const readyToMove = (name: string) => pageBecomes(() => expect(screen.getByRole('button', { name }))
  .not.toHaveAttribute('aria-disabled'));

describe('locations (W08.1)', () => {
  it('W08.1: type, description, stock entries, "consume location for n products" and active, in the user\'s order',
    async () => {
      const { server } = await renderPage();
      expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Locations & containers');
      expect(within(locationTable()).getAllByRole('columnheader').map((head) => plain(head.textContent))).toEqual([
        'Name', 'Type', 'Description', 'Stock entries', 'Consume location for products', 'Active', 'Actions']);
      expect(rowsOf(locationTable())).toEqual([
        ['Fridge', 'Cooling', 'Kitchen', '24', '31', 'Yes'],
        ['Freezer', 'Freezer', '–', '18', '0', 'Yes'],
        ['Pantry', 'Normal', 'Tins, vegetables', '0', '0', 'Yes'],
        ['Café shelf', 'Normal', '–', '0', '0', 'No'],
      ]);
      expect(lastQuery(server, LOCATIONS_PATH)).toMatchObject({ sort: 'sortOrder,asc' });
    });

  it('W08.1, W08.4, W00.6: the position is a column on demand; the lists are sorted by it in any case', async () => {
    const { user } = await renderPage();
    for (const [name, table] of [['Locations', locationTable], ['Container types', containerTable]] as const) {
      await user.click(section(name).getByRole('button', { name: 'Columns' }));
      const choice = await screen.findByRole('checkbox', { name: 'No.' });
      expect(choice).not.toBeChecked();
      await user.click(choice);
      expect(rowsOf(table()).map((row) => row[1])).toEqual(['1', '2', '3', '4']);
      await user.keyboard('{Escape}');
    }
  });

  it('W08.1, W00.3: the page in German', async () => {
    await renderPage('/locations', { user: { ...withPermissions(...WRITER), language: 'de' }, storedLanguage: 'de' });
    const table = await screen.findByRole('table', { name: 'Lagerorte' });
    expect(rowsOf(table)[0]).toEqual(['Fridge', 'Kühlung', 'Kitchen', '24', '31', 'Ja']);
    expect(rowsOf(screen.getByRole('table', { name: 'Behälterarten' }))[1]?.slice(0, 2)).toEqual(['Screw jar', '240,5']);
    expect(within(screen.getByRole('table', { name: 'Behälterarten' })).getByRole('columnheader', { name: 'Verwendungen' }))
      .toBeInTheDocument();
  });

  it('W08.1: search, type and active narrow the list on the server', async () => {
    const { user, server } = await renderPage();
    const list = section('Locations');
    await user.type(list.getByRole('searchbox', { name: 'Search name' }), 'cafe');
    await pageBecomes(() => expect(names(locationTable())).toEqual(['Café shelf']));
    await user.clear(list.getByRole('searchbox', { name: 'Search name' }));
    await user.selectOptions(list.getByRole('combobox', { name: 'Type' }), 'Normal');
    await user.selectOptions(list.getByRole('combobox', { name: 'Active' }), 'Active only');
    await pageBecomes(() => expect(names(locationTable())).toEqual(['Pantry']));
    expect(lastQuery(server, LOCATIONS_PATH)).toMatchObject({ type: 'NORMAL', active: 'true' });
  });

  it('W08.1: a new location is created in a dialog, stands at the end and is chosen', async () => {
    const { user, server, router } = await renderPage();
    await user.click(screen.getByRole('button', { name: 'New location' }));
    const dialog = within(await screen.findByRole('dialog', { name: 'New location' }));
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    await vi.waitFor(() => expect(dialog.getByRole('textbox', { name: 'Name' }))
      .toHaveAccessibleDescription('Please fill in this field.'));
    await user.type(dialog.getByRole('textbox', { name: 'Name' }), 'fridge');
    await user.selectOptions(dialog.getByRole('combobox', { name: 'Type' }), 'Cooling');
    expect(dialog.queryByText(/^Cooling: stock here/)).toBeNull(); // nothing changes for a new location
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    await vi.waitFor(() => expect(dialog.getByRole('textbox', { name: 'Name' }))
      .toHaveAccessibleDescription(/This name is already used/));
    await replace(user, dialog.getByRole('textbox', { name: 'Name' }), 'Cellar');
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    const heading = await screen.findByRole('heading', { name: 'Location “Cellar”' });
    expect(await sent(server.requestsTo('POST', LOCATIONS_PATH).at(-1)))
      .toEqual({ name: 'Cellar', type: 'COOLING', active: true });
    expect(router.currentRoute.value.query).toEqual({ location: '100' });
    await vi.waitFor(() => expect(names(locationTable()).at(-1)).toBe('Cellar'));
    await vi.waitFor(() => expect(heading).toHaveFocus());
  });

  it('W08.1: saving sends every property with the version; the list follows and the focus stays', async () => {
    const { user, server } = await renderChosen('Location', 3, 'Pantry');
    const fields = panel('Location “Pantry”');
    await replace(user, fields.getByRole('textbox', { name: 'Name' }), ' Larder ');
    await user.clear(fields.getByRole('textbox', { name: 'Description' }));
    await user.click(fields.getByRole('button', { name: 'Save' }));
    await screen.findByRole('heading', { name: 'Location “Larder”' });
    expect(await sent(server.requestsTo('PUT', `${LOCATIONS_PATH}/3`)[0]))
      .toEqual({ name: 'Larder', type: 'NORMAL', active: true, version: 0 });
    await vi.waitFor(() => expect(names(locationTable())).toContain('Larder'));
    await settle();
    expect(panel('Location “Larder”').getByRole('button', { name: 'Save' })).toHaveFocus();
  });

  it('W08.1, W00.7: too long texts and a taken name are shown at their fields', async () => {
    const { user, server } = await renderChosen('Location', 3, 'Pantry');
    const fields = panel('Location “Pantry”');
    const name = fields.getByRole('textbox', { name: 'Name' });
    await user.click(name);
    await user.paste('x'.repeat(101));
    await user.click(fields.getByRole('textbox', { name: 'Description' }));
    await user.paste('x'.repeat(501));
    await user.click(fields.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(name).toHaveAccessibleDescription(/At most 100 characters/));
    expect(fields.getByRole('textbox', { name: 'Description' })).toHaveAccessibleDescription(/At most 500 characters/);
    expect(server.requestsTo('PUT', `${LOCATIONS_PATH}/3`)).toHaveLength(0);
    await user.click(fields.getByRole('button', { name: 'Cancel' }));
    await replace(user, name, 'FRIDGE');
    await user.click(fields.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(name).toHaveAccessibleDescription(/This name is already used/));
    expect(name).toHaveFocus();
  });

  it('W08.1, W00.7: a location changed by someone else is not overwritten; "reload" shows the current one', async () => {
    const { user, state } = await renderChosen('Location', 3, 'Pantry');
    Object.assign(state.locations[2]!, { name: 'Store room', version: 3 });
    await user.type(panel('Location “Pantry”').getByRole('textbox', { name: 'Name' }), 'x');
    await user.click(panel('Location “Pantry”').getByRole('button', { name: 'Save' }));
    await user.click(await panel('Location “Pantry”').findByRole('button', { name: 'Reload' }));
    await screen.findByRole('heading', { name: 'Location “Store room”' });
    expect(state.locations[2]).toMatchObject({ name: 'Store room', version: 3 });
  });

  it('W08.1: a location that does not exist says so', async () => {
    await renderPage('/locations?location=999');
    expect(await screen.findByText('This location no longer exists.')).toBeInTheDocument();
  });

  it('W08.1, Q-SEC-7: without the permission to change, everything is shown and nothing can be changed', async () => {
    await renderChosen('Location', 1, 'Fridge', { permissions: READER });
    expect(screen.getByText(/Changing them needs the permission “Edit master data”/)).toBeInTheDocument();
    const facts = panel('Location “Fridge”');
    expect(facts.getAllByRole('definition').map((entry) => entry.textContent))
      .toEqual(['Fridge', 'Cooling', 'Kitchen', 'Yes']);
    expect(facts.getByText(/^Stock entries: 24\. Consume location for products: 31\./)).toBeInTheDocument();
    for (const name of [/^New /, 'Change order', /^Actions for/, 'Save']) {
      expect(screen.queryByRole('button', { name })).toBeNull();
    }
    expect(facts.queryByRole('textbox')).toBeNull();
    expect(screen.getByText('Choose a container type to see its details.')).toBeInTheDocument();
    expect(within(locationTable()).queryByRole('columnheader', { name: 'Actions' })).toBeNull();
    expect(within(containerTable()).queryByRole('columnheader', { name: 'Actions' })).toBeNull();
  });

  it('W08, W00.2: without the permission to read, the address shows "no access" and nothing is requested', async () => {
    const { server } = await renderApp('/locations', { user: testUser({ permissions: ['STOCK_READ'] }),
      before: (fake) => void installLocationsServer(fake, household()) });
    expect(await titleShown(/access/i)).toBeInTheDocument();
    expect(server.requestsTo('GET', LOCATIONS_PATH)).toHaveLength(0);
  });
});

describe('the type of a location (W08.2)', () => {
  const COOLING = /^Cooling: stock here counts as leftovers/;
  const FREEZER = /^Freezer: when stock is moved in or out/;
  const DATES = 'The due dates of the stock already here stay as they are.';

  it('W08.2, FM-L-1: a change to or from cooling or freezer explains what follows, also after a language switch',
    async () => {
      const { user, server } = await renderChosen('Location', 1, 'Fridge');
      const type = panel('Location “Fridge”').getByRole('combobox', { name: 'Type' });
      expect(screen.queryByText(DATES)).toBeNull();
      await user.selectOptions(type, 'Normal');
      expect(screen.getByText(COOLING)).toBeInTheDocument();
      expect(screen.queryByText(FREEZER)).toBeNull();
      expect(screen.getByText(DATES).closest('[role="status"]')).not.toBeNull();
      await user.selectOptions(type, 'Freezer');
      expect(screen.getByText(COOLING)).toBeInTheDocument();
      expect(screen.getByText(FREEZER)).toBeInTheDocument();
      await switchLanguage(server, user, 'Deutsch');
      expect(await screen.findByText(/^Gefrier: Beim Ein- und Auslagern/)).toBeInTheDocument();
      await user.selectOptions(type, 'Kühlung');
      expect(screen.queryByText(/^Gefrier: Beim/)).toBeNull();
    });

  it('W08.2: the new type is saved like any other property; the hint goes', async () => {
    const { user, state } = await renderChosen('Location', 3, 'Pantry');
    await user.selectOptions(panel('Location “Pantry”').getByRole('combobox', { name: 'Type' }), 'Freezer');
    expect(screen.queryByText(COOLING)).toBeNull();
    await user.click(panel('Location “Pantry”').getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(rowsOf(locationTable())[2]?.[1]).toBe('Freezer'));
    expect(state.locations[2]?.type).toBe('FREEZER');
    expect(screen.queryByText(DATES)).toBeNull();
  });
});

describe('deleting and deactivating (W08.3)', () => {
  it('W08.3: an unused location is deleted; the chosen one leaves the page without a choice, the focus stays',
    async () => {
      const { user, server, router } = await renderChosen('Location', 3, 'Pantry');
      await chooseAction(user, locationTable(), 'Pantry', 'Delete');
      await answerDeletion(user, 'Pantry');
      await vi.waitFor(() => expect(names(locationTable())).not.toContain('Pantry'));
      expect(server.requestsTo('DELETE', `${LOCATIONS_PATH}/3`)[0]?.headers.get('If-Match')).toBe('"0"');
      await vi.waitFor(() => expect(router.currentRoute.value.query).toEqual({}));
      await settle();
      expect(document.body).not.toHaveFocus();
    });

  it('W08.3: a location in use offers no "delete", but can be deactivated and activated again', async () => {
    const { user, server } = await renderPage();
    const menu = await openMenu(user, within(locationTable()).getByRole('button', { name: /Actions for Fridge/ }));
    expect(within(menu).getByRole('menuitem', { name: 'Deactivate' })).toBeInTheDocument();
    expect(within(menu).queryByRole('menuitem', { name: 'Delete' })).toBeNull();
    await closeMenu(user, menu);
    await chooseAction(user, locationTable(), 'Fridge', 'Deactivate');
    await vi.waitFor(() => expect(rowsOf(locationTable())[0]?.at(-1)).toBe('No'));
    expect(await sent(server.requestsTo('PUT', `${LOCATIONS_PATH}/1`)[0]))
      .toEqual({ name: 'Fridge', type: 'COOLING', description: 'Kitchen', active: false, version: 0 });
    await settle();
    expect(document.body).not.toHaveFocus();
    await chooseAction(user, locationTable(), 'Fridge', 'Activate');
    await vi.waitFor(() => expect(rowsOf(locationTable())[0]?.at(-1)).toBe('Yes'));
  });

  it('W08.3: a location that came into use meanwhile stays, with the server\'s reason and "deactivate"', async () => {
    const { user, state } = await renderPage();
    state.locations[2]!.usage.stockEntries = 2;
    await chooseAction(user, locationTable(), 'Pantry', 'Delete');
    await answerDeletion(user, 'Pantry');
    const message = (await screen.findByText(IN_USE)).closest('[role="alert"]') as HTMLElement;
    const deactivate = within(message).getByRole('button', { name: 'Deactivate' });
    await vi.waitFor(() => expectReady(deactivate)); // the list is read again first
    await user.click(deactivate);
    await vi.waitFor(() => expect(state.locations[2]?.active).toBe(false));
    await vi.waitFor(() => expect(screen.queryByText(IN_USE)).toBeNull());
    await vi.waitFor(() => expect(rowsOf(locationTable())[2]).toEqual(
      ['Pantry', 'Normal', 'Tins, vegetables', '2', '0', 'No']));
    await settle();
    expect(document.body).not.toHaveFocus();
  });

  describe('"Deactivate" in the message of a refused deletion (W00.7, Q-UX-1)', () => {
    /** The deletion of "Pantry" was refused, and "Deactivate" has been pressed by keyboard; its answer is held. */
    async function pressDeactivate(arrange: (server: FakeServer) => void = () => undefined) {
      const answers = holdAnswers('PUT', `${LOCATIONS_PATH}/3`);
      const page = await renderPage('/locations', { before: (server) => {
        arrange(server);
        answers.before(server);
      } });
      page.state.locations[2]!.usage.stockEntries = 2;
      await chooseAction(page.user, locationTable(), 'Pantry', 'Delete');
      await answerDeletion(page.user, 'Pantry');
      const message = (await screen.findByText(IN_USE)).closest('[role="alert"]') as HTMLElement;
      const deactivate = within(message).getByRole('button', { name: 'Deactivate' });
      await vi.waitFor(() => expectReady(deactivate));
      deactivate.focus();
      await page.user.keyboard('{Enter}');
      await vi.waitFor(() => expect(page.server.requestsTo('PUT', `${LOCATIONS_PATH}/3`)).toHaveLength(1));
      await settle();
      return { ...page, answers, message, deactivate };
    }

    it('W00.7, Q-UX-1: keeps the focus while it runs and takes no second press; then the message goes', async () => {
      const { user, server, answers, message, deactivate } = await pressDeactivate();
      expectBusyWithFocus(deactivate);
      expect(message).toHaveTextContent(IN_USE);
      await user.keyboard('{Enter}');
      answers.open();
      await vi.waitFor(() => expect(rowsOf(locationTable())[2]?.at(-1)).toBe('No'));
      await vi.waitFor(() => expect(screen.queryByText(IN_USE)).toBeNull());
      await settle();
      expect(document.activeElement).toHaveAttribute('data-focus-home');
      expect(document.activeElement).toContainElement(locationTable());
      expect(server.requestsTo('PUT', `${LOCATIONS_PATH}/3`)).toHaveLength(1);
    });

    it('W00.7, Q-I18N-3: follows a language switch while it runs', async () => {
      const { user, server, answers, message } = await pressDeactivate();
      await switchLanguage(server, user, 'Deutsch');
      expect(message).toHaveTextContent(/^Die Begründung des Servers liegt in dieser Sprache nicht vor/);
      expect(within(message).getByRole('button', { name: 'Deaktivieren' })).toHaveAttribute('aria-busy', 'true');
      await switchLanguage(server, user, 'English');
      expect(message).toHaveTextContent(IN_USE);
      answers.open();
      await vi.waitFor(() => expect(screen.queryByText(IN_USE)).toBeNull());
    });

    it('W00.7, Q-UX-1: refused as well, the reason takes the place of the message and the focus', async () => {
      const { answers, deactivate } = await pressDeactivate((server) => {
        server.on('PUT', `${LOCATIONS_PATH}/3`, () => problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed.'));
      });
      expectBusyWithFocus(deactivate);
      answers.open();
      const reason = await screen.findByText(CONFLICT);
      await vi.waitFor(() => expect(screen.queryByRole('button', { name: 'Deactivate' })).toBeNull());
      await settle();
      expect(document.activeElement).toHaveTextContent(CONFLICT);
      expect(reason.closest('[role="alert"]')).toContainElement(document.activeElement as HTMLElement);
      expect(screen.queryByText(IN_USE)).toBeNull();
    });

    it('W00.7, Q-UX-1: closed while it runs, the message does not come back, and the focus stays on the page', async () => {
      const { user, answers, message } = await pressDeactivate();
      await user.click(within(message).getByRole('button', { name: 'Close message' }));
      await settle();
      expect(screen.queryByText(IN_USE)).toBeNull();
      expect(document.body).not.toHaveFocus();
      answers.open();
      await vi.waitFor(() => expect(rowsOf(locationTable())[2]?.at(-1)).toBe('No'));
      await settle();
      expect(screen.queryByText(IN_USE)).toBeNull();
      expect(document.body).not.toHaveFocus();
    });
  });

  it('W08.3, Q-I18N-3: a shown refusal follows a language switch: own texts are translated, server texts step back',
    async () => {
      const { user, server, state } = await renderPage();
      state.locations[2]!.version = 4;
      await chooseAction(user, locationTable(), 'Pantry', 'Deactivate');
      await screen.findByText(CONFLICT);
      await switchLanguage(server, user, 'Deutsch');
      expect(await screen.findByText(/^Diese Einträge wurden inzwischen von jemand anderem geändert/)).toBeInTheDocument();
      await switchLanguage(server, user, 'English');
      state.locations[2]!.usage.stockEntries = 1;
      await chooseAction(user, locationTable(), 'Pantry', 'Delete');
      await answerDeletion(user, 'Pantry');
      await screen.findByText(IN_USE);
      await switchLanguage(server, user, 'Deutsch');
      expect(await screen.findByText(/^Die Begründung des Servers liegt in dieser Sprache nicht vor/)).toBeInTheDocument();
      expect(screen.queryByText(IN_USE)).toBeNull();
      expect(screen.getByRole('button', { name: 'Deaktivieren' })).toBeInTheDocument();
    });

  it('W08.3, W00.7: deactivating a location someone else changed says so and shows the current one', async () => {
    const { user, state } = await renderPage();
    Object.assign(state.locations[2]!, { name: 'Store room', version: 4 });
    await chooseAction(user, locationTable(), 'Pantry', 'Deactivate');
    expect(await screen.findByText(CONFLICT)).toBeInTheDocument();
    await vi.waitFor(() => expect(names(locationTable())).toContain('Store room'));
    expect(state.locations[2]?.active).toBe(true);
  });

  it('W08.3, Q-UX-1: deactivating the chosen location someone else deleted says so; the focus stays in the list',
    async () => {
      let hold = false;
      const lists = holdAnswers('GET', LOCATIONS_PATH, () => hold);
      const { user, server, state } = await renderChosen('Location', 3, 'Pantry', { before: lists.before });
      state.locations.splice(2, 1);
      hold = true;
      await chooseAction(user, locationTable(), 'Pantry', 'Deactivate');
      await screen.findByText('This location no longer exists.'); // the panel found out, too, and the list is read again
      await vi.waitFor(() => expect(server.requestsTo('GET', LOCATIONS_PATH).length).toBeGreaterThan(2));
      await settle();
      expect(within(locationTable()).getByRole('button', { name: /Actions for Pantry/ })).toBeDisabled(); // still running
      lists.open();
      await vi.waitFor(() => expect(names(locationTable())).not.toContain('Pantry'));
      await settle();
      expect(document.body).not.toHaveFocus();
      expect(within(locationTable()).getByRole('button', { name: /Actions for Freezer/ })).toBeEnabled();
    });

  it('W08.3, W00.7: deactivating the location being edited keeps the input and saves it without a conflict', async () => {
    const { user, state } = await renderChosen('Location', 3, 'Pantry');
    const name = panel('Location “Pantry”').getByRole('textbox', { name: 'Name' });
    await user.type(name, ' 2');
    await chooseAction(user, locationTable(), 'Pantry', 'Deactivate');
    await vi.waitFor(() => expect(panel('Location “Pantry”').getByRole('checkbox', { name: 'Active' })).not.toBeChecked());
    expect(name).toHaveValue('Pantry 2');
    await user.click(panel('Location “Pantry”').getByRole('button', { name: 'Save' }));
    await screen.findByRole('heading', { name: 'Location “Pantry 2”' });
    expect(state.locations[2]).toMatchObject({ name: 'Pantry 2', active: false, version: 2 });
  });
});

describe('the order of the locations (W08.1)', () => {
  const ORDER_PATH = `${LOCATIONS_PATH}/order`;

  it('W08.1, Q-UX-1: keyboard only – pick up, move, put down: the order of all is sent, the focus stays', async () => {
    const { user, server } = await renderPage();
    const list = await openOrder(user, 'Locations');
    expect(orderOf(list)).toEqual(['Fridge', 'Freezer', 'Pantry', 'Café shelf']);
    const handle = screen.getByRole('button', { name: 'Move “Pantry”' });
    handle.focus();
    await user.keyboard(' {ArrowUp}{ArrowUp} ');
    await vi.waitFor(() => expect(server.requestsTo('PUT', ORDER_PATH)).toHaveLength(1));
    expect(await sent(server.requestsTo('PUT', ORDER_PATH)[0])).toEqual({ locations: [
      { id: 3, version: 0 }, { id: 1, version: 0 }, { id: 2, version: 0 }, { id: 4, version: 0 }] });
    await readyToMove('Move “Pantry” down');
    expect(orderOf(orderList('Locations in their order'))).toEqual(['Pantry', 'Fridge', 'Freezer', 'Café shelf']);
    expect(screen.getByRole('button', { name: 'Move “Pantry”' })).toHaveFocus();
  });

  it('W08.1, Q-UX-1: with the buttons; "done" shows the table in the new order and keeps the focus', async () => {
    const { user, server } = await renderPage();
    await openOrder(user, 'Locations');
    await user.click(screen.getByRole('button', { name: 'Move “Fridge” down' }));
    await readyToMove('Move “Fridge” down');
    expect(screen.getByRole('button', { name: 'Move “Fridge” down' })).toHaveFocus();
    await user.click(screen.getByRole('button', { name: 'Move “Fridge” down' }));
    await vi.waitFor(() => expect(server.requestsTo('PUT', ORDER_PATH)).toHaveLength(2));
    await readyToMove('Move “Fridge” down');
    await user.click(screen.getByRole('button', { name: 'Done' }));
    await vi.waitFor(() => expect(names(locationTable())).toEqual(['Freezer', 'Pantry', 'Fridge', 'Café shelf']));
    expect(screen.getAllByRole('button', { name: 'Change order' })[0]).toHaveFocus();
  });

  it('W08.1: a stale version and an added location (ORDER_MISMATCH) are refused, the current order is shown', async () => {
    const { user, state } = await renderPage();
    await openOrder(user, 'Locations');
    state.locations[1]!.version = 5;
    await user.click(screen.getByRole('button', { name: 'Move “Pantry” up' }));
    expect(await screen.findByText(CONFLICT)).toBeInTheDocument();
    await readyToMove('Move “Pantry” up');
    expect(orderOf(orderList('Locations in their order'))).toEqual(['Fridge', 'Freezer', 'Pantry', 'Café shelf']);
    state.locations.push({ ...state.locations[2]!, id: 50, name: 'Attic', sortOrder: 9 });
    await user.click(screen.getByRole('button', { name: 'Move “Pantry” up' }));
    await screen.findByRole('button', { name: 'Move “Attic”' });
    expect(screen.getByText(CONFLICT)).toBeInTheDocument();
    await readyToMove('Move “Pantry” up');
    await user.click(screen.getByRole('button', { name: 'Move “Pantry” up' }));
    await vi.waitFor(() => expect(state.locations[2]?.sortOrder).toBe(2));
    await vi.waitFor(() => expect(screen.queryByText(CONFLICT)).toBeNull());
  });

  it('W08.1, W00.7: "done" after a refused order shows the table and the panel as they are now', async () => {
    const { user, state } = await renderChosen('Location', 3, 'Pantry');
    await openOrder(user, 'Locations');
    Object.assign(state.locations[2]!, { name: 'Store room', version: 4 });
    state.locations.splice(1, 1); // the freezer
    await user.click(screen.getByRole('button', { name: 'Move “Pantry” up' }));
    await screen.findByText(CONFLICT);
    await screen.findByRole('button', { name: 'Move “Store room”' });
    expect(orderOf(orderList('Locations in their order'))).toEqual(['Fridge', 'Store room', 'Café shelf']);
    expect(screen.getByRole('heading', { name: 'Location “Store room”' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Done' }));
    expect(names(locationTable())).toEqual(['Fridge', 'Store room', 'Café shelf']);
    expect(screen.getByText(CONFLICT)).toBeInTheDocument(); // still said, until the next change
  });

  it('W08.1, Q-UX-1: moving a location someone else deleted leaves the focus in the list', async () => {
    let hold = false;
    const orders = holdAnswers('GET', LOCATIONS_PATH, ({ url }) => hold && new URL(url).searchParams.get('size') === '500');
    const { user, state } = await renderPage('/locations', { before: orders.before });
    await openOrder(user, 'Locations');
    state.locations.splice(2, 1);
    hold = true; // the table answers before the order
    await user.click(screen.getByRole('button', { name: 'Move “Pantry” up' }));
    await screen.findByText(CONFLICT);
    await settle();
    orders.open();
    await vi.waitFor(() => expect(screen.queryByRole('button', { name: 'Move “Pantry”' })).toBeNull());
    await settle();
    expect(document.body).not.toHaveFocus();
  });

  it('W08.1, W00.7: a move right after saving the panel waits for the new versions instead of failing', async () => {
    let hold = false;
    const lists = holdAnswers('GET', LOCATIONS_PATH, () => hold);
    const { user, server } = await renderChosen('Location', 3, 'Pantry', { before: lists.before });
    await openOrder(user, 'Locations');
    await user.type(panel('Location “Pantry”').getByRole('textbox', { name: 'Name' }), '!');
    hold = true;
    await user.click(panel('Location “Pantry”').getByRole('button', { name: 'Save' }));
    await screen.findByRole('heading', { name: 'Location “Pantry!”' });
    const up = screen.getByRole('button', { name: 'Move “Pantry” up' });
    await vi.waitFor(() => expect(up).toHaveAttribute('aria-disabled', 'true'));
    await user.click(up);
    expect(server.requestsTo('PUT', ORDER_PATH)).toHaveLength(0);
    lists.open();
    await readyToMove('Move “Pantry!” up');
    await user.click(screen.getByRole('button', { name: 'Move “Pantry!” up' }));
    await vi.waitFor(() => expect(server.requestsTo('PUT', ORDER_PATH)).toHaveLength(1));
    await readyToMove('Move “Pantry!” up');
    expect(screen.queryByText(CONFLICT)).toBeNull();
  });

  it('W08.1, W00.7: a move is blocked while the panel saves, and possible afterwards', async () => {
    const save = holdAnswers('PUT', `${LOCATIONS_PATH}/3`);
    const { user, server } = await renderChosen('Location', 3, 'Pantry', { before: save.before });
    await openOrder(user, 'Locations');
    await user.type(panel('Location “Pantry”').getByRole('textbox', { name: 'Name' }), '!');
    await user.click(panel('Location “Pantry”').getByRole('button', { name: 'Save' }));
    const up = screen.getByRole('button', { name: 'Move “Pantry” up' });
    await vi.waitFor(() => expect(up).toHaveAttribute('aria-disabled', 'true'));
    await user.click(up);
    expect(server.requestsTo('PUT', ORDER_PATH)).toHaveLength(0);
    save.open();
    await readyToMove('Move “Pantry!” up');
    await user.click(screen.getByRole('button', { name: 'Move “Pantry!” up' }));
    await vi.waitFor(() => expect(server.requestsTo('PUT', ORDER_PATH)).toHaveLength(1));
    await readyToMove('Move “Pantry!” up');
    expect(orderOf(orderList('Locations in their order'))).toEqual(['Fridge', 'Pantry!', 'Freezer', 'Café shelf']);
    expect(screen.queryByText(CONFLICT)).toBeNull();
  });

  it('W08.3, W00.7: the row menus are blocked while the panel saves and until the table shows the new versions',
    async () => {
      let hold = false;
      const save = holdAnswers('PUT', `${LOCATIONS_PATH}/3`, () => !hold);
      const table = holdAnswers('GET', LOCATIONS_PATH, () => hold);
      const { user, state } = await renderChosen('Location', 3, 'Pantry', { before: (server) => {
        save.before(server);
        table.before(server);
      } });
      const menu = (name: RegExp) => within(locationTable()).getByRole('button', { name });
      await user.type(panel('Location “Pantry”').getByRole('textbox', { name: 'Name' }), '!');
      await user.click(panel('Location “Pantry”').getByRole('button', { name: 'Save' }));
      await vi.waitFor(() => expect(menu(/^Actions for Pantry/)).toBeDisabled());
      hold = true;
      save.open();
      await screen.findByRole('heading', { name: 'Location “Pantry!”' });
      await settle();
      expect(menu(/^Actions for Pantry$/)).toBeDisabled(); // the row still has the version before
      table.open();
      await vi.waitFor(() => expect(menu(/^Actions for Pantry!/)).toBeEnabled());
      await chooseAction(user, locationTable(), 'Pantry!', 'Deactivate');
      await vi.waitFor(() => expect(state.locations[2]).toMatchObject({ name: 'Pantry!', active: false, version: 2 }));
      await settle();
      expect(screen.queryByText(CONFLICT)).toBeNull();
    });

  it.each([
    ['a move', ORDER_PATH],
    ['"deactivate"', `${LOCATIONS_PATH}/3`],
  ])('W08.1, W08.3, W00.7: the panel\'s "save" waits for %s that runs, and is no conflict', async (change, path) => {
    let held = 0;
    const answer = holdAnswers('PUT', path, () => (held += 1) === 1); // the save itself may have the same address
    const { user, server, state } = await renderChosen('Location', 3, 'Pantry', { before: answer.before });
    await user.type(panel('Location “Pantry”').getByRole('textbox', { name: 'Name' }), '!');
    if (change === 'a move') {
      await openOrder(user, 'Locations');
      await user.click(screen.getByRole('button', { name: 'Move “Pantry” up' }));
    } else {
      await chooseAction(user, locationTable(), 'Pantry', 'Deactivate');
    }
    await vi.waitFor(() => expect(held).toBe(1));
    const saves = () => server.requestsTo('PUT', `${LOCATIONS_PATH}/3`).length;
    const before = saves();
    await user.click(panel('Location “Pantry”').getByRole('button', { name: 'Save' }));
    await settle();
    expect(saves()).toBe(before);
    answer.open();
    await screen.findByRole('heading', { name: 'Location “Pantry!”' });
    expect(state.locations[2]).toMatchObject({ name: 'Pantry!', version: 2 });
    expect(screen.queryByText(/^Someone else has changed/)).toBeNull();
  });

  it('W08.3, W00.7: "save" pressed while the location is being deleted sends nothing afterwards', async () => {
    const removal = holdAnswers('DELETE', `${LOCATIONS_PATH}/3`);
    const { user, server, notices } = await renderChosen('Location', 3, 'Pantry', { before: removal.before });
    await user.type(panel('Location “Pantry”').getByRole('textbox', { name: 'Name' }), '!');
    await chooseAction(user, locationTable(), 'Pantry', 'Delete');
    await answerDeletion(user, 'Pantry');
    await vi.waitFor(() => expect(screen.queryByRole('alertdialog')).toBeNull());
    await user.click(panel('Location “Pantry”').getByRole('button', { name: 'Save' }));
    removal.open();
    await vi.waitFor(() => expect(names(locationTable())).not.toContain('Pantry'));
    await settle();
    expect(server.requestsTo('PUT', `${LOCATIONS_PATH}/3`)).toHaveLength(0);
    expect(notices.notices).toEqual([]);
  });

  it('W08.1: "done" pressed while an order is saved still leads to the new order in the table', async () => {
    const save = holdAnswers('PUT', ORDER_PATH);
    const { user } = await renderPage('/locations', { before: save.before });
    await openOrder(user, 'Locations');
    await user.click(screen.getByRole('button', { name: 'Move “Fridge” down' }));
    await user.click(screen.getByRole('button', { name: 'Done' }));
    expect(within(locationTable()).getByRole('button', { name: /Actions for Pantry/ })).toBeDisabled();
    save.open();
    await vi.waitFor(() => expect(names(locationTable())).toEqual(['Freezer', 'Fridge', 'Pantry', 'Café shelf']));
  });

  it('W08.1, W00.7: moving the location being edited keeps the input and saves it without a conflict', async () => {
    const { user, state } = await renderChosen('Location', 3, 'Pantry');
    await user.type(panel('Location “Pantry”').getByRole('textbox', { name: 'Name' }), '!');
    await openOrder(user, 'Locations');
    await user.click(screen.getByRole('button', { name: 'Move “Pantry” up' }));
    await readyToMove('Move “Pantry” up');
    await user.click(panel('Location “Pantry”').getByRole('button', { name: 'Save' }));
    await screen.findByRole('heading', { name: 'Location “Pantry!”' });
    expect(state.locations[2]).toMatchObject({ name: 'Pantry!', version: 2, sortOrder: 2 });
    await screen.findByRole('button', { name: 'Move “Pantry!”' }); // the order follows the saved name
  });
});

describe('container types (W08.4)', () => {
  const tare = (title: string) => panel(title).getByRole('textbox', { name: 'Empty weight (g)' });

  it('W08.4, FM-CT-1: name, empty weight in grams, capacity, note, uses and active, in the user\'s order', async () => {
    await renderPage();
    expect(within(containerTable()).getAllByRole('columnheader').map((head) => plain(head.textContent))).toEqual([
      'Name', 'Empty weight (g)', 'Capacity', 'Note', 'Uses', 'Active', 'Actions']);
    expect(rowsOf(containerTable())).toEqual([
      ['Clip jar 1 l', '345', '1,000 ml', 'With a rubber ring', '12', 'Yes'],
      ['Screw jar', '240.5', '–', '–', '0', 'Yes'],
      ['Émail bowl', '1,188', '2.5 pn', '–', '0', 'Yes'],
      ['Box', '60', '–', '–', '0', 'No'],
    ]);
  });

  it('W08.4: search (ignoring accents), active and the column heads narrow and sort the list', async () => {
    const { user } = await renderPage();
    const search = section('Container types').getByRole('searchbox', { name: 'Search name' });
    await user.type(search, 'email');
    await pageBecomes(() => expect(names(containerTable())).toEqual(['Émail bowl']));
    await user.clear(search);
    await user.selectOptions(section('Container types').getByRole('combobox', { name: 'Active' }), 'Active only');
    await user.click(within(containerTable()).getByRole('button', { name: 'Empty weight (g)' }));
    await pageBecomes(() => expect(names(containerTable())).toEqual(['Screw jar', 'Clip jar 1 l', 'Émail bowl']));
  });

  it('W08.4: a new container type with its capacity; the numbers are typed in the user\'s language', async () => {
    const { user, server, router } = await renderPage();
    await user.click(screen.getByRole('button', { name: 'New container type' }));
    const dialog = within(await screen.findByRole('dialog', { name: 'New container type' }));
    const unit = dialog.getByRole('combobox', { name: 'Unit of the capacity' });
    await vi.waitFor(() => expect(within(unit).getAllByRole('option').map((option) => option.textContent.trim()))
      .toEqual(['None', 'Crème pot (pot)', 'Gram (g)', 'Kilogram (kg)', 'Millilitre (ml)', 'Package (pkg)',
        'Tablespoon (tbsp)']));
    await user.type(dialog.getByRole('textbox', { name: 'Name' }), 'Tin');
    await user.type(dialog.getByRole('textbox', { name: 'Empty weight (g)' }), '1,188.25');
    await user.type(dialog.getByRole('textbox', { name: 'Capacity' }), '0.75');
    await user.selectOptions(unit, 'Kilogram (kg)');
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    await screen.findByRole('heading', { name: 'Container type “Tin”' });
    expect(await sent(server.requestsTo('POST', CONTAINER_TYPES_PATH)[0])).toEqual({ name: 'Tin', tareWeight: 1188.25,
      capacityAmount: 0.75, capacityUnitId: 2, active: true });
    expect(router.currentRoute.value.query).toEqual({ containerType: '100' });
    await vi.waitFor(() => expect(names(containerTable()).at(-1)).toBe('Tin'));
  });

  it('W08.4: a missing or negative empty weight, half a capacity and a capacity of 0 are refused at their fields',
    async () => {
      const { user, server } = await renderChosen('Container type', 2, 'Screw jar');
      const fields = panel('Container type “Screw jar”');
      const amount = fields.getByRole('textbox', { name: 'Capacity' });
      const unit = fields.getByRole('combobox', { name: 'Unit of the capacity' });
      await user.clear(tare('Container type “Screw jar”'));
      await user.type(amount, '5');
      await user.click(fields.getByRole('button', { name: 'Save' }));
      await vi.waitFor(() => expect(tare('Container type “Screw jar”'))
        .toHaveAccessibleDescription(/Please fill in this field/));
      expect(unit).toHaveAccessibleDescription(/needs both an amount and a unit/);
      await user.type(tare('Container type “Screw jar”'), '-1');
      await user.clear(amount); // no capacity at all is fine again
      await vi.waitFor(() => expect(unit).not.toHaveAccessibleDescription(/needs both/));
      await vi.waitFor(() => expect(within(unit).getAllByRole('option').length).toBeGreaterThan(1));
      await user.selectOptions(unit, 'Gram (g)');
      await user.click(fields.getByRole('button', { name: 'Save' }));
      await vi.waitFor(() => expect(amount).toHaveAccessibleDescription(/needs both an amount and a unit/));
      expect(tare('Container type “Screw jar”')).toHaveAccessibleDescription(/0/);
      await user.type(amount, '0');
      await user.click(fields.getByRole('button', { name: 'Save' }));
      await vi.waitFor(() => expect(amount).toHaveAccessibleDescription('The capacity must be greater than 0.'));
      expect(server.requestsTo('PUT', `${CONTAINER_TYPES_PATH}/2`)).toHaveLength(0);
    });

  it('W08.4: saving sends the whole container type; its inactive capacity unit stays on offer', async () => {
    const { user, server } = await renderChosen('Container type', 3, 'Émail bowl');
    const fields = panel('Container type “Émail bowl”');
    const unit = fields.getByRole('combobox', { name: 'Unit of the capacity' });
    await vi.waitFor(() => expect(within(unit).getByRole('option', { name: 'Gram (g)' })).toBeInTheDocument());
    expect(unit).toHaveDisplayValue('Pinch (pn)');
    await replace(user, tare('Container type “Émail bowl”'), '1200');
    await user.type(fields.getByRole('textbox', { name: 'Note' }), 'Blue');
    await user.click(fields.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(rowsOf(containerTable())[2]?.slice(1, 4)).toEqual(['1,200', '2.5 pn', 'Blue']));
    expect(await sent(server.requestsTo('PUT', `${CONTAINER_TYPES_PATH}/3`)[0])).toEqual({ name: 'Émail bowl',
      tareWeight: 1200, capacityAmount: 2.5, capacityUnitId: 6, note: 'Blue', active: true, version: 0 });
  });

  it('W08.4, W00.7: when the units cannot be loaded, the form says so; "try again" leads to the field', async () => {
    let fails = true;
    const { user } = await renderChosen('Container type', 1, 'Clip jar 1 l', { before: (server) => {
      const answer = server.handlerFor('GET', '/api/v1/units');
      server.on('GET', '/api/v1/units', (request) => (fails ? Promise.reject(new TypeError('offline')) : answer(request)));
    } });
    expect(await screen.findByText('The units to choose from could not be loaded.')).toBeInTheDocument();
    const unit = panel('Container type “Clip jar 1 l”').getByRole('combobox', { name: 'Unit of the capacity' });
    expect(unit).toHaveDisplayValue('Millilitre (ml)');
    fails = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    await vi.waitFor(() => expect(unit).toHaveFocus());
  });

  it('W08.4, FM-CT-1: only an unused container type is deleted; one that came into use offers to deactivate', async () => {
    const { user, state } = await renderPage();
    await chooseAction(user, containerTable(), 'Screw jar', 'Delete');
    await answerDeletion(user, 'Screw jar');
    await vi.waitFor(() => expect(names(containerTable())).not.toContain('Screw jar'));
    const bowl = state.containerTypes.find(({ id }) => id === 3)!;
    bowl.usageCount = 1;
    await chooseAction(user, containerTable(), 'Émail bowl', 'Delete');
    await answerDeletion(user, 'Émail bowl');
    const message = (await screen.findByText('The container type is in use and cannot be deleted. Deactivate it instead.'))
      .closest('[role="alert"]') as HTMLElement;
    const deactivate = within(message).getByRole('button', { name: 'Deactivate' });
    await vi.waitFor(() => expectReady(deactivate)); // the list is read again first
    await user.click(deactivate);
    await vi.waitFor(() => expect(bowl).toMatchObject({ active: false, capacityAmount: 2.5, capacityUnitId: 6 }));
  });

  it('W08.4: the order of all container types is saved when one is dropped', async () => {
    const { user, server } = await renderPage();
    await openOrder(user, 'Container types');
    await user.click(screen.getByRole('button', { name: 'Move “Box” up' }));
    await vi.waitFor(() => expect(server.requestsTo('PUT', `${CONTAINER_TYPES_PATH}/order`)).toHaveLength(1));
    expect(await sent(server.requestsTo('PUT', `${CONTAINER_TYPES_PATH}/order`)[0])).toEqual({ containerTypes: [
      { id: 1, version: 0 }, { id: 2, version: 0 }, { id: 4, version: 0 }, { id: 3, version: 0 }] });
    await readyToMove('Move “Box” up');
    await user.click(screen.getByRole('button', { name: 'Done' }));
    await vi.waitFor(() => expect(names(containerTable())).toEqual(['Clip jar 1 l', 'Screw jar', 'Box', 'Émail bowl']));
  });

  it('W08.4, W00.7: moving the container type being edited keeps the input and saves it without a conflict', async () => {
    const { user, state } = await renderChosen('Container type', 2, 'Screw jar');
    await user.type(panel('Container type “Screw jar”').getByRole('textbox', { name: 'Name' }), '!');
    await openOrder(user, 'Container types');
    await user.click(screen.getByRole('button', { name: 'Move “Screw jar” up' }));
    await readyToMove('Move “Screw jar” down');
    await user.click(panel('Container type “Screw jar”').getByRole('button', { name: 'Save' }));
    await screen.findByRole('heading', { name: 'Container type “Screw jar!”' });
    expect(state.containerTypes[1]).toMatchObject({ name: 'Screw jar!', version: 2, sortOrder: 1 });
  });

  it('W08.4: without the permission to change, the container type is shown as text', async () => {
    await renderChosen('Container type', 1, 'Clip jar 1 l', { permissions: READER });
    const facts = panel('Container type “Clip jar 1 l”');
    expect(facts.getAllByRole('definition').map((entry) => plain(entry.textContent)))
      .toEqual(['Clip jar 1 l', '345', '1,000 ml', 'With a rubber ring', 'Yes']);
    expect(facts.getByText(/^Uses: 12\./)).toBeInTheDocument();
    expect(screen.getByText('Choose a location to see its details.')).toBeInTheDocument(); // nothing about editing
  });
});

describe('two lists on one page (W08, W00.7)', () => {
  it('W08: an empty parameter of one list leaves the record of the other', async () => {
    const { router } = await renderChosen('Container type', 1, 'Clip jar 1 l',
      { path: '/locations?location=&containerType=1' });
    await vi.waitFor(() => expect(router.currentRoute.value.query).toEqual({ containerType: '1' }));
    expect(screen.queryByText(/no longer exists/)).toBeNull();
  });

  it('W08, W00.7: one record of the page is chosen; leaving a dirty form for the other list asks once', async () => {
    const { user, router } = await renderChosen('Location', 3, 'Pantry');
    await user.type(panel('Location “Pantry”').getByRole('textbox', { name: 'Name' }), 'x');
    await user.click(screen.getByRole('link', { name: 'Screw jar' }));
    let question = await screen.findByRole('alertdialog', { name: 'Discard changes?' });
    await user.click(within(question).getByRole('button', { name: 'Keep editing' }));
    await settle();
    expect(router.currentRoute.value.query).toEqual({ location: '3' });
    await user.click(screen.getByRole('link', { name: 'Screw jar' }));
    question = await screen.findByRole('alertdialog', { name: 'Discard changes?' });
    await user.click(within(question).getByRole('button', { name: 'Discard changes' }));
    const heading = await screen.findByRole('heading', { name: 'Container type “Screw jar”' });
    await vi.waitFor(() => expect(heading).toHaveFocus());
    expect(router.currentRoute.value.query).toEqual({ containerType: '2' });
    expect(screen.queryByRole('alertdialog')).toBeNull();
    expect(screen.getByText('Choose a location to see and edit it.')).toBeInTheDocument();
  });

  it.each([
    ['W08.1', 'location', `${LOCATIONS_PATH}/1`, locationTable, 'Fridge', 'Pantry'],
    ['W08.4', 'container type', `${CONTAINER_TYPES_PATH}/1`, containerTable, 'Clip jar 1 l', 'Box'],
  ] as const)('%s, W00.7: while a %s is changed from its menu, the other menus of the list are blocked', async (_id,
    _kind, path, table, changed, other) => {
    const save = holdAnswers('PUT', path);
    const { user } = await renderPage('/locations', { before: save.before });
    await chooseAction(user, table(), changed, 'Deactivate');
    const menu = within(table()).getByRole('button', { name: new RegExp(`Actions for ${other}`) });
    await vi.waitFor(() => expect(menu).toBeDisabled());
    save.open();
    await vi.waitFor(() => expect(menu).toBeEnabled());
  });

  it('W08, W00.7: an address with a record of each list shows the location only and drops the other', async () => {
    const { router } = await renderChosen('Location', 3, 'Pantry', {
      path: '/locations?location=3&containerType=1' });
    await vi.waitFor(() => expect(router.currentRoute.value.query).toEqual({ location: '3' }));
    expect(screen.queryByRole('heading', { name: /^Container type “/ })).toBeNull();
    expect(screen.getAllByRole('button', { name: 'Save' })).toHaveLength(1);
  });
});
