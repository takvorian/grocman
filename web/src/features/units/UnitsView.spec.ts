import { fireEvent, screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import type { Permission } from '@/api';
import { renderApp, settle, type AppOptions } from '@/test/app';
import { jsonResponse, problemResponse, testUser, withPermissions, type FakeServer } from '@/test/fakeServer';
import {
  CONVERSIONS_PATH, installUnitsServer, invalid, shippedUnits, UNITS_PATH, type UnitsState,
} from '@/test/units/unitsServer';

type User = ReturnType<typeof userEvent.setup>;

const READER: Permission[] = ['MASTERDATA_READ'];
const WRITER: Permission[] = ['MASTERDATA_READ', 'MASTERDATA_WRITE'];

const UNITS_FAILED = 'The units to choose from could not be loaded.';

interface UnitsOptions extends AppOptions {
  state?: UnitsState;
  permissions?: Permission[];
}

async function renderUnits(path = '/units', options: UnitsOptions = {}) {
  const state = options.state ?? shippedUnits();
  const app = await renderApp(path, {
    ...options, user: options.user ?? withPermissions(...(options.permissions ?? WRITER)),
    before: (server) => {
      installUnitsServer(server, state);
      options.before?.(server);
    },
  });
  await screen.findByRole('link', { name: 'Kilogram' });
  return { ...app, state, user: userEvent.setup({ delay: null }) };
}

async function renderUnit(id: number, name: string, options: UnitsOptions = {}) {
  const app = await renderUnits(`/units?unit=${id}`, options);
  await screen.findByRole('heading', { name: `Unit “${name}”` });
  return app;
}

/** Text as read: a value and its unit are joined by a no-break space. */
function plain(text: string | null | undefined): string {
  return (text ?? '').replaceAll('\u00a0', ' ').trim();
}

/** The rows of a table, each as the texts of its cells (without the action menu). */
function rowsOf(table: HTMLElement): string[][] {
  return within(table).getAllByRole('row').slice(1).map((row) => [...row.querySelectorAll('th, td')]
    .filter((cell) => !cell.classList.contains('data-table__actions')).map((cell) => plain(cell.textContent)));
}

const unitTable = () => screen.getByRole('table', { name: 'Units' });
const unitConversions = () => screen.getByRole('table', { name: 'Conversions of the unit' });
const globalConversions = () => screen.getByRole('table', { name: 'Global conversions (all units)' });
const panel = (name: string) => within(screen.getByRole('region', { name: `Unit “${name}”` }));

function unitNames(): string[] {
  return within(unitTable()).queryAllByRole('rowheader').map((cell) => plain(cell.textContent));
}

/** "from", "to" of each conversion shown. */
function equations(table: HTMLElement): string[] {
  return rowsOf(table).map(([from, to]) => `${from} ${to}`);
}

function sent(request: Request | undefined): Promise<unknown> {
  return request === undefined ? Promise.resolve(undefined) : request.clone().json();
}

function lastQuery(server: Awaited<ReturnType<typeof renderUnits>>['server'], path: string): Record<string, string> {
  return Object.fromEntries(new URL(server.requestsTo('GET', path).at(-1)?.url ?? '').searchParams);
}

/** A row's action, chosen from its menu; `name` is what the menu says it is for. */
async function chooseAction(user: User, within_: HTMLElement, name: string, action: string): Promise<void> {
  await user.click(within(within_).getByRole('button', {
    name: (accessibleName) => plain(accessibleName) === `Actions for ${name}` }));
  await user.click(within(await screen.findByRole('menuitem', { name: action })).getByText(action));
}

async function answerDeletion(user: User, name: string): Promise<void> {
  const question = await screen.findByRole('alertdialog', { name: (title) => plain(title) === `Delete “${name}”?` });
  await user.click(within(question).getByRole('button', { name: 'Delete' }));
}

async function openNewUnit(user: User) {
  await user.click(screen.getByRole('button', { name: 'New unit' }));
  return within(await screen.findByRole('dialog', { name: 'New unit' }));
}

async function openNewConversion(user: User, button = 'New conversion') {
  await user.click(screen.getByRole('button', { name: button }));
  const dialog = within(await screen.findByRole('dialog', { name: 'New global conversion' }));
  await vi.waitFor(() => expect(dialog.queryByRole('option', { name: 'Loading units' })).toBeNull());
  return dialog;
}

/** Holds the answers of `GET`/`POST … path` until `open()`; `only` picks the requests held. */
function holdAnswers(method: string, path: string, only: (request: Request) => boolean = () => true) {
  let open: () => void = () => undefined;
  const gate = new Promise<void>((resolve) => {
    open = resolve;
  });
  return {
    open: () => open(),
    before: (server: FakeServer) => {
      const answer = server.handlerFor(method, path);
      server.on(method, path, async (request) => {
        if (only(request)) {
          await gate;
        }
        return answer(request);
      });
    },
  };
}

/** The request for all units to choose from (the list asks for smaller pages). */
const asksForChoices = (request: Request) => new URL(request.url).searchParams.get('size') === '500';

async function replace(user: User, field: HTMLElement, text: string): Promise<void> {
  await user.clear(field);
  await user.type(field, text);
}

/**
 * The "edit" actions of the global conversions as functions, taken from the menus beforehand: they run also while a
 * dialog makes the page behind it inert (two choices closer together than the page can follow).
 */
async function editEntries(user: User): Promise<Record<string, () => void>> {
  const entries: Record<string, () => void> = {};
  await vi.waitFor(() => expect(equations(globalConversions())).toHaveLength(2));
  for (const button of within(globalConversions()).getAllByRole('button', { name: /^Actions for/ })) {
    entries[plain(button.getAttribute('aria-label')).replace('Actions for ', '')] = () => {
      button.click();
      void vi.waitFor(() => {
        const menu = document.getElementById(button.getAttribute('aria-controls') ?? '');
        const label = [...(menu?.querySelectorAll('span') ?? [])].find((span) => span.textContent === 'Edit');
        expect(label).toBeDefined();
        label?.click();
      });
    };
  }
  await user.keyboard('{Escape}');
  return entries;
}

function optionsOf(select: HTMLElement): string[] {
  return within(select).getAllByRole('option').map((option) => option.textContent.trim());
}

describe('units (W07.1)', () => {
  it('W07.1: name, plural, abbreviation, kind, decimal places and active, in the order of the server', async () => {
    await renderUnits();
    expect(screen.getByRole('heading', { level: 1, name: 'Units' })).toBeInTheDocument();
    expect(within(unitTable()).getAllByRole('columnheader').map((head) => plain(head.textContent)))
      .toEqual(['Name', 'Plural', 'Abbreviation', 'Kind', 'Decimal places', 'Active', 'Actions']);
    expect(rowsOf(unitTable()).slice(0, 2)).toEqual([
      ['Gram', 'Grams', 'g', 'Weight', '0', 'Yes'],
      ['Kilogram', 'Kilograms', 'kg', 'Weight', '3', 'Yes'],
    ]);
    expect(rowsOf(unitTable())[5]).toEqual(['Pinch', 'Pinches', 'pn', 'Kitchen measure', '0', 'No']);
    expect(screen.getByText('Choose a unit to see and edit it and its conversions.')).toBeInTheDocument();
  });

  it('W07.1, W00.3: the page in German', async () => {
    await renderApp('/units?unit=4', {
      user: testUser({ permissions: WRITER, language: 'de' }),
      before: (server) => {
        installUnitsServer(server, shippedUnits());
      },
    });
    expect(await screen.findByRole('heading', { name: 'Umrechnungen mit „Package“' })).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1, name: 'Mengeneinheiten' })).toBeInTheDocument();
    const table = screen.getByRole('table', { name: 'Umrechnungen der Einheit' });
    await vi.waitFor(() => expect(rowsOf(table)).toEqual([
      ['1 Package', '= 500 g', 'Barcode', '–'], ['1 Package', '= 0,25 kg', 'Lebensmittel', '–'],
    ]));
    expect(screen.getByRole('textbox', { name: 'Kürzel' })).toHaveValue('pkg');
  });

  it('W07.1: search, kind and active narrow the list on the server', async () => {
    const { user, server } = await renderUnits();
    await user.type(screen.getByRole('searchbox', { name: 'Search name or abbreviation' }), 'creme');
    await vi.waitFor(() => expect(unitNames()).toEqual(['Crème pot']));
    expect(lastQuery(server, UNITS_PATH)).toMatchObject({ q: 'creme' });
    await user.click(screen.getByRole('button', { name: 'Reset filters' }));
    await vi.waitFor(() => expect(unitNames()).toHaveLength(7));
    await user.selectOptions(screen.getByRole('combobox', { name: 'Kind' }), 'Kitchen measure');
    await vi.waitFor(() => expect(unitNames()).toEqual(['Tablespoon', 'Pinch']));
    await user.selectOptions(screen.getByRole('combobox', { name: 'Active' }), 'Active only');
    await vi.waitFor(() => expect(unitNames()).toEqual(['Tablespoon']));
    expect(lastQuery(server, UNITS_PATH)).toMatchObject({ kind: 'KITCHEN', active: 'true' });
  });

  it('W07.1, W00.6: the column heads the server can sort by sort the list; the plural is none of them', async () => {
    const { user } = await renderUnits();
    for (const [head, first] of [['Name', 'Crème pot'], ['Abbreviation', 'Gram'], ['Kind', 'Tablespoon'],
      ['Decimal places', 'Gram'], ['Active', 'Pinch']] as const) {
      await user.click(within(unitTable()).getByRole('button', { name: head }));
      await vi.waitFor(() => {
        expect(within(unitTable()).getByRole('columnheader', { name: head })).toHaveAttribute('aria-sort', 'ascending');
        expect(unitTable()).toHaveAttribute('aria-busy', 'false');
        expect(unitNames()[0]).toBe(first);
      });
    }
    expect(within(unitTable()).queryByRole('button', { name: 'Plural' })).toBeNull();
  });

  it('W07.1: the chosen unit is in the address, marked in the list and edited beside it', async () => {
    const { user, router } = await renderUnits();
    await user.click(screen.getByRole('link', { name: 'Package' }));
    await screen.findByRole('heading', { name: 'Unit “Package”' });
    expect(router.currentRoute.value.query).toEqual({ unit: '4' });
    const link = screen.getByRole('link', { name: 'Package' });
    expect(link).toHaveAttribute('aria-current', 'true');
    expect(link.closest('tr')).toHaveClass('data-table__row--selected');
    expect(screen.getByRole('link', { name: 'Gram' }).closest('tr')).not.toHaveClass('data-table__row--selected');
    const fields = panel('Package');
    expect(fields.getByRole('textbox', { name: 'Name' })).toHaveValue('Package');
    expect(fields.getByRole('textbox', { name: 'Plural' })).toHaveValue('Packages');
    expect(fields.getByRole('textbox', { name: 'Abbreviation' })).toHaveValue('pkg');
    expect(fields.getByRole('combobox', { name: 'Kind' })).toHaveDisplayValue('Package');
    expect(fields.getByRole('combobox', { name: 'Decimal places' })).toHaveDisplayValue('1');
    expect(fields.getByRole('textbox', { name: 'Description' })).toHaveValue('Content differs per product');
    expect(fields.getByRole('checkbox', { name: 'Active' })).toBeChecked();
  });

  it('W07.1: saving sends every property with the version; list and conversions follow', async () => {
    const { user, server } = await renderUnit(4, 'Package');
    const fields = panel('Package');
    await replace(user, fields.getByRole('textbox', { name: 'Name' }), ' Pack ');
    await replace(user, fields.getByRole('textbox', { name: 'Plural' }), 'Packs');
    await replace(user, fields.getByRole('textbox', { name: 'Abbreviation' }), 'pk');
    await user.selectOptions(fields.getByRole('combobox', { name: 'Kind' }), 'Count');
    await user.selectOptions(fields.getByRole('combobox', { name: 'Decimal places' }), '2');
    await user.clear(fields.getByRole('textbox', { name: 'Description' }));
    await user.click(fields.getByRole('checkbox', { name: 'Active' }));
    await user.click(fields.getByRole('button', { name: 'Save' }));
    await screen.findByRole('heading', { name: 'Unit “Pack”' });
    expect(await sent(server.requestsTo('PUT', `${UNITS_PATH}/4`)[0])).toEqual({
      name: 'Pack', namePlural: 'Packs', abbreviation: 'pk', kind: 'COUNT', decimals: 2, active: false, version: 0,
    });
    await vi.waitFor(() => expect(rowsOf(unitTable())).toContainEqual(['Pack', 'Packs', 'pk', 'Count', '2', 'No']));
    await vi.waitFor(() => expect(equations(unitConversions())).toEqual(['1 Pack = 500 g', '1 Pack = 0.25 kg']));
  });

  it('W07.1, D31 b: a taken name and a taken abbreviation are shown at their fields', async () => {
    const { user } = await renderUnit(4, 'Package');
    const fields = panel('Package');
    const name = fields.getByRole('textbox', { name: 'Name' });
    const abbreviation = fields.getByRole('textbox', { name: 'Abbreviation' });
    await replace(user, name, 'gram');
    await replace(user, abbreviation, 'KG');
    await user.click(fields.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(name).toHaveAccessibleDescription(/This name is already used/));
    expect(name).toHaveFocus();
    await replace(user, name, 'Pack');
    await user.click(fields.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(abbreviation)
      .toHaveAccessibleDescription('Another unit already has this abbreviation.'));
    expect(name).not.toHaveAccessibleDescription(/already used/);
  });

  it('W07.1, D31 h: an abbreviation of digits only is refused when leaving the field, and by the server', async () => {
    const { user, server } = await renderUnit(4, 'Package', { before: (fake) => {
      fake.on('PUT', `${UNITS_PATH}/4`, () => invalid({ field: 'abbreviation', code: 'ABBREVIATION_NUMERIC' }));
    } });
    const fields = panel('Package');
    const abbreviation = fields.getByRole('textbox', { name: 'Abbreviation' });
    await replace(user, abbreviation, '\uff11\uff12'); // full-width digits are digits for the server too
    await user.tab();
    await vi.waitFor(() => expect(abbreviation)
      .toHaveAccessibleDescription('An abbreviation must not consist of digits only.'));
    await user.click(fields.getByRole('button', { name: 'Save' }));
    await settle();
    expect(server.requestsTo('PUT', `${UNITS_PATH}/4`)).toHaveLength(0);
    await replace(user, abbreviation, '12x');
    await user.click(fields.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(abbreviation).toHaveAccessibleDescription(/a number names a unit by its id/));
  });

  it('W07.1, W00.7: required fields and lengths are checked before saving', async () => {
    const { user, server } = await renderUnit(4, 'Package');
    const fields = panel('Package');
    await user.clear(fields.getByRole('textbox', { name: 'Plural' }));
    await user.clear(fields.getByRole('textbox', { name: 'Name' }));
    await user.click(fields.getByRole('textbox', { name: 'Name' }));
    await user.paste('x'.repeat(101));
    await user.click(fields.getByRole('textbox', { name: 'Abbreviation' }));
    await user.paste('x'.repeat(21));
    await user.click(fields.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(fields.getByRole('textbox', { name: 'Name' })).toHaveFocus());
    expect(fields.getByRole('textbox', { name: 'Name' })).toHaveAccessibleDescription(/At most 100 characters/);
    expect(fields.getByRole('textbox', { name: 'Plural' })).toHaveAccessibleDescription('Please fill in this field.');
    expect(fields.getByRole('textbox', { name: 'Abbreviation' })).toHaveAccessibleDescription(/At most 20 characters/);
    expect(server.requestsTo('PUT', `${UNITS_PATH}/4`)).toHaveLength(0);
  });

  it('W07.1, W00.7: a unit changed by someone else is not overwritten; "reload" shows the current one', async () => {
    const { user, state } = await renderUnit(4, 'Package');
    Object.assign(state.units[3]!, { name: 'Box', version: 3 });
    const fields = panel('Package');
    await user.type(fields.getByRole('textbox', { name: 'Plural' }), 'x');
    await user.click(fields.getByRole('button', { name: 'Save' }));
    expect(await fields.findByText(/Someone else has changed this entry/)).toBeInTheDocument();
    await user.click(fields.getByRole('button', { name: 'Reload' }));
    await screen.findByRole('heading', { name: 'Unit “Box”' });
    expect(panel('Box').getByRole('textbox', { name: 'Plural' })).toHaveValue('Packages');
    expect(state.units[3]).toMatchObject({ name: 'Box', version: 3 });
  });

  it('W07.1, W00.7: another unit with unsaved changes asks first; "cancel" takes the changes back', async () => {
    const { user, router } = await renderUnit(4, 'Package');
    const plural = panel('Package').getByRole('textbox', { name: 'Plural' });
    await user.type(plural, 'x');
    await user.click(screen.getByRole('link', { name: 'Gram' }));
    const question = await screen.findByRole('alertdialog', { name: 'Discard changes?' });
    await user.click(within(question).getByRole('button', { name: 'Keep editing' }));
    await vi.waitFor(() => expect(screen.queryByRole('alertdialog')).toBeNull());
    expect(router.currentRoute.value.query).toEqual({ unit: '4' });
    expect(plural).toHaveValue('Packagesx');
    await user.click(panel('Package').getByRole('button', { name: 'Cancel' }));
    expect(plural).toHaveValue('Packages');
    await user.click(screen.getByRole('link', { name: 'Gram' }));
    await screen.findByRole('heading', { name: 'Unit “Gram”' });
    expect(screen.queryByRole('alertdialog')).toBeNull();
  });

  it('W07.1: a new unit is created in a dialog and chosen afterwards', async () => {
    const { user, server, router } = await renderUnits();
    const dialog = await openNewUnit(user);
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    await vi.waitFor(() => expect(dialog.getByRole('combobox', { name: 'Kind' }))
      .toHaveAccessibleDescription('Please fill in this field.'));
    await user.type(dialog.getByRole('textbox', { name: 'Name' }), 'Tube');
    await user.type(dialog.getByRole('textbox', { name: 'Plural' }), 'Tubes');
    await user.type(dialog.getByRole('textbox', { name: 'Abbreviation' }), 'tb');
    await user.selectOptions(dialog.getByRole('combobox', { name: 'Kind' }), 'Package');
    await user.type(dialog.getByRole('textbox', { name: 'Description' }), 'Paste');
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    await screen.findByRole('heading', { name: 'Unit “Tube”' });
    expect(await sent(server.requestsTo('POST', UNITS_PATH)[0])).toEqual({ name: 'Tube', namePlural: 'Tubes',
      abbreviation: 'tb', kind: 'PACKAGE', decimals: 0, description: 'Paste', active: true });
    expect(router.currentRoute.value.query).toEqual({ unit: '100' });
    expect(await screen.findByRole('link', { name: 'Tube' })).toBeInTheDocument();
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    expect(panel('Tube').getByText('The unit is not used yet.')).toBeInTheDocument();
  });

  /** Fills the dialog of a new unit "Tube" and sends it. */
  async function createTube(user: User): Promise<void> {
    const dialog = await openNewUnit(user);
    await user.type(dialog.getByRole('textbox', { name: 'Name' }), 'Tube');
    await user.type(dialog.getByRole('textbox', { name: 'Plural' }), 'Tubes');
    await user.type(dialog.getByRole('textbox', { name: 'Abbreviation' }), 'tb');
    await user.selectOptions(dialog.getByRole('combobox', { name: 'Kind' }), 'Package');
    await user.click(dialog.getByRole('button', { name: 'Create' }));
  }

  it('G1, W07.1, W00.7: another unit chosen while a new one is saved wins; the new one is listed all the same',
    async () => {
      const save = holdAnswers('POST', UNITS_PATH);
      const { user, server, router } = await renderUnit(4, 'Package', { before: save.before });
      await createTube(user);
      await vi.waitFor(() => expect(server.requestsTo('POST', UNITS_PATH)).toHaveLength(1));
      const leaving = router.push('/units?unit=1');
      await settle();
      expect(router.currentRoute.value.query).toEqual({ unit: '4' }); // waits for the save
      save.open();
      await leaving;
      await screen.findByRole('heading', { name: 'Unit “Gram”' });
      expect(await screen.findByRole('link', { name: 'Tube' })).toBeInTheDocument();
      expect(router.currentRoute.value.query).toEqual({ unit: '1' });
    });

  it('G1, W07.1, W00.7: a link to another page clicked while a new unit is saved wins', async () => {
    const save = holdAnswers('POST', UNITS_PATH);
    const { user, server, router } = await renderUnits('/units', { before: save.before });
    await createTube(user);
    await vi.waitFor(() => expect(server.requestsTo('POST', UNITS_PATH)).toHaveLength(1));
    const leaving = router.push('/');
    await settle();
    save.open();
    await leaving;
    await settle();
    expect(router.currentRoute.value.fullPath).toBe('/');
  });

  it('N1, W07.1, W00.7: the dialog of a new unit stays open while it is saved', async () => {
    const save = holdAnswers('POST', UNITS_PATH);
    const { user, server } = await renderUnits('/units', { before: save.before });
    await createTube(user);
    await vi.waitFor(() => expect(server.requestsTo('POST', UNITS_PATH)).toHaveLength(1));
    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    await settle();
    expect(screen.queryByRole('alertdialog')).toBeNull();
    expect(screen.getByRole('dialog', { name: 'New unit' })).toBeInTheDocument();
    save.open();
    await screen.findByRole('heading', { name: 'Unit “Tube”' });
    expect(screen.queryByRole('dialog')).toBeNull();
  });

  it('H7, W07.1: after creating, the list starts at its first page', async () => {
    const state = shippedUnits();
    for (let id = 1000; id < 1030; id += 1) {
      state.units.push({ id, version: 0, name: `Unit ${id}`, namePlural: `Units ${id}`, abbreviation: `u${id}`,
        kind: 'COUNT', decimals: 0, active: true });
    }
    const { user, server } = await renderUnits('/units', { state });
    await user.click(screen.getAllByRole('button', { name: 'Next page' })[0]!);
    await vi.waitFor(() => expect(unitNames()[0]).toBe('Unit 1018'));
    await createTube(user);
    await screen.findByRole('heading', { name: 'Unit “Tube”' });
    await vi.waitFor(() => expect(unitNames()[0]).toBe('Gram'));
    expect(lastQuery(server, UNITS_PATH)).toMatchObject({ page: '0' });
  });

  it('H7, W07.1: a new unit the filter hides is shown in the panel', async () => {
    const { user } = await renderUnits();
    await user.selectOptions(screen.getByRole('combobox', { name: 'Kind' }), 'Weight');
    await vi.waitFor(() => expect(unitNames()).toEqual(['Gram', 'Kilogram']));
    await createTube(user);
    await screen.findByRole('heading', { name: 'Unit “Tube”' });
    expect(unitNames()).toEqual(['Gram', 'Kilogram']);
  });

  it('H2, Q-UX-1: choosing a unit puts the focus on its heading, also for the one already shown', async () => {
    const { user } = await renderUnits();
    await user.click(screen.getByRole('link', { name: 'Package' }));
    const heading = await screen.findByRole('heading', { name: 'Unit “Package”' });
    await vi.waitFor(() => expect(heading).toHaveFocus());
    await user.click(screen.getByRole('link', { name: 'Package' }));
    await vi.waitFor(() => expect(heading).toHaveFocus());
    await createTube(user);
    await vi.waitFor(() => expect(screen.getByRole('heading', { name: 'Unit “Tube”' })).toHaveFocus());
  });

  it('H2, Q-UX-1: the unit the page is opened with does not take the focus', async () => {
    await renderUnit(4, 'Package');
    await vi.waitFor(() => expect(equations(unitConversions())).toHaveLength(2));
    expect(screen.getByRole('heading', { name: 'Unit “Package”' })).not.toHaveFocus();
  });

  it('H1, Q-UX-1: the list beside the panel is compact and wraps long names within a fixed width', async () => {
    await renderUnits();
    expect(unitTable()).toHaveClass('data-table__table--compact');
    const [name, plural, abbreviation] = [...unitTable().querySelectorAll('tbody tr:first-child .data-table__content--limited')];
    expect([name, plural, abbreviation].map((content) => (content as HTMLElement).style.cssText)).toEqual([
      'min-width: 5.5rem; max-width: 14rem;', 'min-width: 5.5rem; max-width: 14rem;',
      'min-width: 4rem; max-width: 8rem;',
    ]);
  });

  /** Someone else renames the tablespoon, then a deleted conversion makes the page read the unit again. */
  async function changeElsewhereAndRefresh(user: User, state: UnitsState): Promise<void> {
    Object.assign(state.units[4]!, { name: 'Big spoon', namePlural: 'Big spoons', version: 4 });
    await chooseAction(user, unitConversions(), '1 Tablespoon = 15 ml', 'Delete');
    await answerDeletion(user, '1 Tablespoon = 15 ml');
    expect(await screen.findByText('The unit is not used yet.')).toBeInTheDocument(); // the answer is shown
  }

  it('H4, N6, W07.1: a form without input follows what someone else changed when the page refreshes', async () => {
    const { user, state } = await renderUnit(5, 'Tablespoon');
    await changeElsewhereAndRefresh(user, state);
    const fields = panel('Big spoon');
    expect(fields.getByRole('textbox', { name: 'Name' })).toHaveValue('Big spoon');
    await replace(user, fields.getByRole('textbox', { name: 'Plural' }), 'Spoons');
    await user.click(fields.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(state.units[4]).toMatchObject({ name: 'Big spoon', namePlural: 'Spoons',
      version: 5 }));
  });

  it('N6, W07.1, W00.7: a form with input keeps values and version at a refresh; saving is answered with the conflict',
    async () => {
      const { user, server, state } = await renderUnit(5, 'Tablespoon');
      await user.type(panel('Tablespoon').getByRole('textbox', { name: 'Plural' }), 'x');
      await changeElsewhereAndRefresh(user, state);
      const fields = panel('Tablespoon');
      expect(fields.getByRole('textbox', { name: 'Name' })).toHaveValue('Tablespoon');
      expect(fields.getByRole('textbox', { name: 'Plural' })).toHaveValue('Tablespoonsx');
      await user.click(fields.getByRole('button', { name: 'Save' }));
      await user.click(await fields.findByRole('button', { name: 'Reload' }));
      expect(await sent(server.requestsTo('PUT', `${UNITS_PATH}/5`)[0])).toMatchObject({ version: 0 });
      expect(state.units[4]).toMatchObject({ namePlural: 'Big spoons', version: 4 });
      await screen.findByRole('heading', { name: 'Unit “Big spoon”' });
      expect(panel('Big spoon').getByRole('textbox', { name: 'Plural' })).toHaveValue('Big spoons');
    });

  it('H4, W07.1: an answer overtaken by a save does not bring the old state back', async () => {
    let old: ((response: Response) => void) | undefined;
    const { user, server, state } = await renderUnit(5, 'Tablespoon');
    await vi.waitFor(() => expect(equations(unitConversions())).toHaveLength(1));
    const answer = server.handlerFor('GET', `${UNITS_PATH}/5`);
    const before = await answer(new Request('http://localhost:3000/'));
    server.on('GET', `${UNITS_PATH}/5`, (request) => (old === undefined ? new Promise<Response>((resolve) => {
      old = resolve;
    }) : answer(request)));
    await chooseAction(user, unitConversions(), '1 Tablespoon = 15 ml', 'Delete');
    await answerDeletion(user, '1 Tablespoon = 15 ml');
    await vi.waitFor(() => expect(old).toBeDefined());
    await user.type(panel('Tablespoon').getByRole('textbox', { name: 'Name' }), ' 2');
    await user.click(panel('Tablespoon').getByRole('button', { name: 'Save' }));
    await screen.findByRole('heading', { name: 'Unit “Tablespoon 2”' });
    expect(await screen.findByText('The unit is not used yet.')).toBeInTheDocument(); // the newer answer is shown
    old?.(before);
    await vi.waitFor(() => expect(before.bodyUsed).toBe(true));
    await settle();
    expect(screen.getByRole('heading', { name: 'Unit “Tablespoon 2”' })).toBeInTheDocument();
    expect(panel('Tablespoon 2').getByRole('textbox', { name: 'Name' })).toHaveValue('Tablespoon 2');
    expect(state.units[4]).toMatchObject({ name: 'Tablespoon 2', version: 1 });
  });

  it('W07.1, W00.7: the dialog shows a taken abbreviation at its field; closing it with input asks first', async () => {
    const { user } = await renderUnits();
    const dialog = await openNewUnit(user);
    await user.type(dialog.getByRole('textbox', { name: 'Name' }), 'Gallon');
    await user.type(dialog.getByRole('textbox', { name: 'Plural' }), 'Gallons');
    await user.type(dialog.getByRole('textbox', { name: 'Abbreviation' }), 'G');
    await user.selectOptions(dialog.getByRole('combobox', { name: 'Kind' }), 'Volume');
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    await vi.waitFor(() => expect(dialog.getByRole('textbox', { name: 'Abbreviation' }))
      .toHaveAccessibleDescription('Another unit already has this abbreviation.'));
    await user.click(dialog.getByRole('button', { name: 'Cancel' }));
    const question = await screen.findByRole('alertdialog', { name: 'Discard changes?' });
    await user.click(within(question).getByRole('button', { name: 'Discard changes' }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog', { name: 'New unit' })).toBeNull());
  });

  it('W07.1: a unit that does not exist, or an address that names none, says so; the rest of the page works',
    async () => {
      const { router, server } = await renderUnits('/units?unit=77');
      expect(await screen.findByText('This unit no longer exists.')).toHaveAttribute('role', 'alert');
      expect(screen.queryByRole('table', { name: 'Conversions of the unit' })).toBeNull();
      expect(globalConversions()).toBeInTheDocument();
      await router.push('/units?unit=007');
      expect(await screen.findByText('This unit no longer exists.')).toBeInTheDocument();
      expect(server.requestsTo('GET', `${UNITS_PATH}/007`)).toHaveLength(0);
    });

  it('W07.1: a unit deleted by someone else while it is edited is gone, without a question about the input',
    async () => {
      const { user, state, router } = await renderUnit(7, 'Crème pot');
      state.units.splice(6, 1);
      await user.type(panel('Crème pot').getByRole('textbox', { name: 'Plural' }), 'x');
      await user.click(panel('Crème pot').getByRole('button', { name: 'Save' }));
      expect(await screen.findByText('This unit no longer exists.')).toBeInTheDocument();
      await vi.waitFor(() => expect(unitNames()).not.toContain('Crème pot'));
      await router.push('/units?unit=1');
      await screen.findByRole('heading', { name: 'Unit “Gram”' });
      expect(screen.queryByRole('alertdialog')).toBeNull();
    });

  it('W07.1, W00.7: a unit that cannot be loaded offers "try again"', async () => {
    let fails = true;
    const { user } = await renderUnits('/units?unit=4', { before: (server) => {
      const answer = server.handlerFor('GET', `${UNITS_PATH}/4`);
      server.on('GET', `${UNITS_PATH}/4`, (request) => (fails ? problemResponse(500, 'INTERNAL_ERROR', 'Failed.')
        : answer(request)));
    } });
    expect(await screen.findByText('This entry could not be loaded. Please try again.')).toBeInTheDocument();
    fails = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('heading', { name: 'Unit “Package”' })).toBeInTheDocument();
  });
});

describe('deleting a unit (W07.4)', () => {
  it('W07.4: only an unused unit can be deleted; the chosen one leaves the page without a choice', async () => {
    const { user, server, router } = await renderUnit(7, 'Crème pot');
    expect(within(unitTable()).queryByRole('button', { name: 'Actions for Gram' })).toBeNull();
    expect(screen.getByText(/^Units in use .* can be deactivated but not deleted\.$/)).toBeInTheDocument();
    await chooseAction(user, unitTable(), 'Crème pot', 'Delete');
    await answerDeletion(user, 'Crème pot');
    await vi.waitFor(() => expect(unitNames()).not.toContain('Crème pot'));
    expect(server.requestsTo('DELETE', `${UNITS_PATH}/7`)[0]?.headers.get('If-Match')).toBe('"0"');
    await vi.waitFor(() => expect(router.currentRoute.value.query).toEqual({}));
    expect(await screen.findByText('Choose a unit to see and edit it and its conversions.')).toBeInTheDocument();
  });

  it('F2, W07.4, W00.7: deleting the chosen unit with unsaved input neither asks about it nor reads it again',
    async () => {
      const { user, server, router } = await renderUnit(7, 'Crème pot');
      await user.type(panel('Crème pot').getByRole('textbox', { name: 'Plural' }), 'x');
      const reads = server.requestsTo('GET', `${UNITS_PATH}/7`).length;
      await chooseAction(user, unitTable(), 'Crème pot', 'Delete');
      await answerDeletion(user, 'Crème pot');
      await vi.waitFor(() => expect(unitNames()).not.toContain('Crème pot'));
      expect(await screen.findByText('Choose a unit to see and edit it and its conversions.')).toBeInTheDocument();
      expect(router.currentRoute.value.query).toEqual({});
      await settle();
      expect(screen.queryByRole('alertdialog')).toBeNull();
      expect(server.requestsTo('GET', `${UNITS_PATH}/7`)).toHaveLength(reads);
    });

  it('W07.4: a unit that came into use meanwhile stays, with the server\'s reason', async () => {
    const { user, state } = await renderUnit(4, 'Package');
    state.otherUses.set(7, 2);
    await chooseAction(user, unitTable(), 'Crème pot', 'Delete');
    await answerDeletion(user, 'Crème pot');
    expect(await screen.findByText('The unit is in use and cannot be deleted. Deactivate it instead.'))
      .toBeInTheDocument();
    // the list now knows the use, so the action is gone
    await vi.waitFor(() => expect(within(unitTable()).queryByRole('button', { name: 'Actions for Crème pot' }))
      .toBeNull());
    expect(unitNames()).toContain('Crème pot');
    await user.click(screen.getByRole('button', { name: 'Close message' }));
    expect(screen.queryByText(/Deactivate it instead/)).toBeNull();
  });

  it('W07.4: the uses of the unit are shown and follow the conversions; input in the form stays', async () => {
    const { user } = await renderUnit(5, 'Tablespoon');
    const fields = panel('Tablespoon');
    expect(fields.getByText('Uses: 1. The unit can be deactivated but not deleted.')).toBeInTheDocument();
    await user.type(fields.getByRole('textbox', { name: 'Plural' }), 'x');
    await vi.waitFor(() => expect(equations(unitConversions())).toEqual(['1 Tablespoon = 15 ml']));
    await chooseAction(user, unitConversions(), '1 Tablespoon = 15 ml', 'Delete');
    await answerDeletion(user, '1 Tablespoon = 15 ml');
    expect(await fields.findByText('The unit is not used yet.')).toBeInTheDocument();
    expect(fields.getByRole('textbox', { name: 'Plural' })).toHaveValue('Tablespoonsx');
    expect(await within(unitTable()).findByRole('button', { name: 'Actions for Tablespoon' })).toBeInTheDocument();
  });
});

describe('conversions (W07.2, W07.3)', () => {
  it('W07.2: the conversions of the chosen unit in either direction, with their scope and note', async () => {
    const { user, server } = await renderUnit(1, 'Gram');
    expect(screen.getByRole('heading', { name: 'Conversions with “Gram”' })).toBeInTheDocument();
    await vi.waitFor(() => expect(rowsOf(unitConversions())).toEqual([
      ['1 Kilogram', '= 1,000 g', 'Global', '–'], ['1 Package', '= 500 g', 'Barcode', '–'],
    ]));
    await user.selectOptions(screen.getByRole('combobox', { name: 'Scope' }), 'Barcode');
    await vi.waitFor(() => expect(equations(unitConversions())).toEqual(['1 Package = 500 g']));
    const query = Object.fromEntries(new URL(server.requestsTo('GET', CONVERSIONS_PATH).at(-1)!.url).searchParams);
    expect(query).toMatchObject({ unitId: '1', scope: 'BARCODE' });
    expect(equations(globalConversions())).toHaveLength(2); // the filter belongs to the list of the unit
  });

  it('W07.2, FM-U-1: conversions of a product or a barcode are shown, but only global ones are changed here',
    async () => {
      await renderUnit(1, 'Gram');
      await vi.waitFor(() => expect(equations(unitConversions())).toHaveLength(2));
      expect(within(unitConversions()).getAllByRole('button', { name: /^Actions for/ })
        .map((button) => plain(button.getAttribute('aria-label')))).toEqual(['Actions for 1 Kilogram = 1,000 g']);
    });

  it('W07.3: the global conversions of all units in a list of their own, sorted by unit or factor', async () => {
    const { user } = await renderUnits();
    await vi.waitFor(() => expect(rowsOf(globalConversions())).toEqual([
      ['1 Kilogram', '= 1,000 g', '–'], ['1 Tablespoon', '= 15 ml', 'Weight per product'],
    ]));
    await user.click(within(globalConversions()).getByRole('button', { name: 'From' }));
    await user.click(within(globalConversions()).getByRole('button', { name: 'From' }));
    await vi.waitFor(() => expect(equations(globalConversions())[0]).toBe('1 Tablespoon = 15 ml'));
    await user.click(within(globalConversions()).getByRole('button', { name: 'To' }));
    await vi.waitFor(() => expect(equations(globalConversions())[0]).toBe('1 Kilogram = 1,000 g'));
  });

  it('W07.2, FM-U-1: a new conversion starts with the chosen unit; both lists and the use count show it', async () => {
    const { user, server } = await renderUnit(7, 'Crème pot');
    const dialog = await openNewConversion(user);
    expect(dialog.getByRole('combobox', { name: 'From unit' })).toHaveDisplayValue('Crème pot (pot)');
    await user.selectOptions(dialog.getByRole('combobox', { name: 'To unit' }), 'Kilogram (kg)');
    await user.type(dialog.getByRole('textbox', { name: 'Factor' }), '0.000125');
    await user.type(dialog.getByRole('textbox', { name: 'Note' }), ' Small ');
    await user.click(dialog.getByRole('button', { name: 'Save' }));
    // six decimals are shown, not rounded to four
    await vi.waitFor(() => expect(equations(unitConversions())).toEqual(['1 Crème pot = 0.000125 kg']));
    await vi.waitFor(() => expect(equations(globalConversions())).toContain('1 Crème pot = 0.000125 kg'));
    expect(await sent(server.requestsTo('POST', CONVERSIONS_PATH)[0]))
      .toEqual({ fromUnitId: 7, toUnitId: 2, factor: 0.000125, note: 'Small' });
    expect(await panel('Crème pot').findByText(/^Uses: 1\./)).toBeInTheDocument();
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
  });

  it('W07.2: the factor is typed in the user\'s language', async () => {
    const { user, server } = await renderUnits('/units', {
      user: testUser({ permissions: WRITER, language: 'de' }) });
    await user.click(screen.getByRole('button', { name: 'Neue globale Umrechnung' }));
    const dialog = within(await screen.findByRole('dialog', { name: 'Neue globale Umrechnung' }));
    await dialog.findAllByRole('option', { name: 'Gram (g)' });
    await user.selectOptions(dialog.getByRole('combobox', { name: 'Von Einheit' }), 'Crème pot (pot)');
    await user.selectOptions(dialog.getByRole('combobox', { name: 'Nach Einheit' }), 'Gram (g)');
    await user.type(dialog.getByRole('textbox', { name: 'Faktor' }), '1.250,5');
    await user.click(dialog.getByRole('button', { name: 'Speichern' }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    expect(await sent(server.requestsTo('POST', CONVERSIONS_PATH)[0]))
      .toEqual({ fromUnitId: 7, toUnitId: 1, factor: 1250.5 });
  });

  it('W07.2: factors that are missing, zero, too fine or not exact, and the same unit twice are refused', async () => {
    const { user, server } = await renderUnit(4, 'Package');
    const dialog = await openNewConversion(user);
    const factor = dialog.getByRole('textbox', { name: 'Factor' });
    const toUnit = dialog.getByRole('combobox', { name: 'To unit' });
    await user.selectOptions(toUnit, 'Package (pkg)');
    const save = dialog.getByRole('button', { name: 'Save' });
    for (const [text, message] of [
      ['', /Please fill in this field/], ['0', /must be greater than 0/], ['-2', /must be greater than 0/],
      ['1.1234567', /At most 6 decimal places/], ['1234567890123', /At most 12 digits/],
      ['123456789012.123456', /more digits than can be stored exactly/], ['abc', /Please enter a number/],
    ] as const) {
      await user.clear(factor);
      if (text !== '') {
        await user.type(factor, text);
      }
      await user.click(save);
      await vi.waitFor(() => expect(factor).toHaveAccessibleDescription(message));
    }
    expect(toUnit).toHaveAccessibleDescription('Please choose two different units.');
    // another first unit mends the pair
    await user.selectOptions(dialog.getByRole('combobox', { name: 'From unit' }), 'Crème pot (pot)');
    await vi.waitFor(() => expect(toUnit).not.toHaveAccessibleDescription());
    expect(server.requestsTo('POST', CONVERSIONS_PATH)).toHaveLength(0);
  });

  it('W07.2, FM-U-1: a second conversion of the same two units, in either direction, is refused with the reason',
    async () => {
      const { user, state } = await renderUnit(1, 'Gram');
      const dialog = await openNewConversion(user);
      await user.selectOptions(dialog.getByRole('combobox', { name: 'To unit' }), 'Kilogram (kg)');
      await user.type(dialog.getByRole('textbox', { name: 'Factor' }), '0.001');
      await user.click(dialog.getByRole('button', { name: 'Save' }));
      expect(await dialog.findByText('There already is a conversion between these two units.')).toBeInTheDocument();
      expect(state.conversions).toHaveLength(4);
    });

  it('W07.2: a unit deleted while the dialog is open is shown at its field', async () => {
    const { user, state } = await renderUnit(1, 'Gram');
    const dialog = await openNewConversion(user);
    state.units.splice(6, 1);
    await user.selectOptions(dialog.getByRole('combobox', { name: 'To unit' }), 'Crème pot (pot)');
    await user.type(dialog.getByRole('textbox', { name: 'Factor' }), '2');
    await user.click(dialog.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(dialog.getByRole('combobox', { name: 'To unit' }))
      .toHaveAccessibleDescription('This unit does not exist.'));
  });

  it('W07.2, D31 g: inactive units are offered only where the conversion already has them', async () => {
    const state = shippedUnits();
    state.conversions.push({ id: 30, version: 0, scope: 'GLOBAL', fromUnitId: 6, toUnitId: 1, factor: 0.4 });
    const { user } = await renderUnits('/units', { state });
    let dialog = await openNewConversion(user, 'New global conversion');
    expect(optionsOf(dialog.getByRole('combobox', { name: 'To unit' }))).toEqual(['Please choose', 'Crème pot (pot)',
      'Gram (g)', 'Kilogram (kg)', 'Millilitre (ml)', 'Package (pkg)', 'Tablespoon (tbsp)']);
    await user.click(dialog.getByRole('button', { name: 'Cancel' }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    await chooseAction(user, globalConversions(), '1 Pinch = 0.4 g', 'Edit');
    dialog = within(await screen.findByRole('dialog', { name: 'Edit global conversion' }));
    await dialog.findAllByRole('option', { name: 'Kilogram (kg)' });
    expect(dialog.getByRole('combobox', { name: 'From unit' })).toHaveDisplayValue('Pinch (pn)');
  });

  it('H5, W07.2: a new conversion of an inactive unit starts empty and does not offer it', async () => {
    const choices = holdAnswers('GET', UNITS_PATH, asksForChoices);
    const { user } = await renderUnit(6, 'Pinch', { before: choices.before });
    await user.click(screen.getByRole('button', { name: 'New conversion' }));
    const dialog = within(await screen.findByRole('dialog', { name: 'New global conversion' }));
    const from = dialog.getByRole('combobox', { name: 'From unit' });
    expect(from).toHaveValue('');
    expect(optionsOf(from)).toEqual(['Loading units']);
    choices.open();
    await dialog.findAllByRole('option', { name: 'Gram (g)' });
    for (const name of ['From unit', 'To unit']) {
      expect(dialog.getByRole('combobox', { name })).toHaveValue('');
      expect(optionsOf(dialog.getByRole('combobox', { name }))).not.toContain('Pinch (pn)');
    }
  });

  it('H5, W07.2: a unit deactivated by someone else meanwhile is no start of a new conversion either', async () => {
    const { user, state } = await renderUnit(4, 'Package');
    state.units[3]!.active = false;
    const dialog = await openNewConversion(user);
    expect(dialog.getByRole('combobox', { name: 'From unit' })).toHaveValue('');
    await user.click(dialog.getByRole('button', { name: 'Cancel' }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    expect(screen.queryByRole('alertdialog')).toBeNull(); // nothing was entered
  });

  it('G3, W07.2: with more units than one page holds, every unit can be chosen', async () => {
    const state = shippedUnits();
    for (let id = 1000; id < 1600; id += 1) {
      state.units.push({ id, version: 0, name: `Unit ${id}`, namePlural: `Units ${id}`, abbreviation: `u${id}`,
        kind: 'COUNT', decimals: 0, active: true });
    }
    state.units.push({ id: 2000, version: 0, name: 'Zebra', namePlural: 'Zebras', abbreviation: 'zb', kind: 'COUNT',
      decimals: 0, active: true });
    state.conversions.push({ id: 30, version: 0, scope: 'GLOBAL', fromUnitId: 2000, toUnitId: 1, factor: 2 });
    const { user } = await renderUnits('/units', { state });
    await chooseAction(user, globalConversions(), '1 Zebra = 2 g', 'Edit');
    const from = within(await screen.findByRole('dialog', { name: 'Edit global conversion' }))
      .getByLabelText<HTMLSelectElement>('From unit');
    await vi.waitFor(() => expect(from.options).toHaveLength(608)); // 607 active ones and "please choose"
    expect(from).toHaveDisplayValue('Zebra (zb)');
  });

  it('F1, W07.2: a second "edit" while the units load: the dialog shows and overwrites the same conversion',
    async () => {
      const choices = holdAnswers('GET', UNITS_PATH, asksForChoices);
      const { user, server, state } = await renderUnits('/units', { before: choices.before });
      const edits = await editEntries(user);
      edits['1 Kilogram = 1,000 g']!();
      await screen.findByRole('dialog', { name: 'Edit global conversion' });
      edits['1 Tablespoon = 15 ml']!();
      await vi.waitFor(() => expect(screen.getByRole('textbox', { name: 'Factor' })).toHaveValue('15'));
      const dialog = within(screen.getByRole('dialog', { name: 'Edit global conversion' }));
      choices.open();
      await dialog.findAllByRole('option', { name: 'Package (pkg)' });
      expect(dialog.getByRole('combobox', { name: 'From unit' })).toHaveDisplayValue('Tablespoon (tbsp)');
      await user.selectOptions(dialog.getByRole('combobox', { name: 'From unit' }), 'Package (pkg)');
      await user.click(dialog.getByRole('button', { name: 'Save' }));
      await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
      expect(server.requestsTo('PUT', `${CONVERSIONS_PATH}/21`)).toHaveLength(0);
      expect(await sent(server.requestsTo('PUT', `${CONVERSIONS_PATH}/22`)[0]))
        .toEqual({ fromUnitId: 4, toUnitId: 3, factor: 15, note: 'Weight per product', version: 0 });
      expect(state.conversions[0]).toMatchObject({ fromUnitId: 2, toUnitId: 1, factor: 1000, version: 0 });
    });

  it('F1, W07.2: "new" then "edit", and "edit" then "new", while the units load: the latest is what is saved',
    async () => {
      const choices = holdAnswers('GET', UNITS_PATH, asksForChoices);
      const { user, server } = await renderUnits('/units', { before: choices.before });
      const edits = await editEntries(user);
      const add = screen.getByRole('button', { name: 'New global conversion' });
      await fireEvent.click(add);
      await screen.findByRole('dialog', { name: 'New global conversion' });
      edits['1 Tablespoon = 15 ml']!();
      const editDialog = within(await screen.findByRole('dialog', { name: 'Edit global conversion' }));
      expect(editDialog.getByRole('textbox', { name: 'Factor' })).toHaveValue('15');
      await fireEvent.click(add);
      const dialog = within(await screen.findByRole('dialog', { name: 'New global conversion' }));
      expect(dialog.getByRole('textbox', { name: 'Factor' })).toHaveValue('');
      expect(dialog.getByRole('combobox', { name: 'From unit' })).toHaveValue('');
      choices.open();
      await dialog.findAllByRole('option', { name: 'Package (pkg)' });
      await user.selectOptions(dialog.getByRole('combobox', { name: 'From unit' }), 'Package (pkg)');
      await user.selectOptions(dialog.getByRole('combobox', { name: 'To unit' }), 'Gram (g)');
      await user.type(dialog.getByRole('textbox', { name: 'Factor' }), '3');
      await user.click(dialog.getByRole('button', { name: 'Save' }));
      await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
      expect(await sent(server.requestsTo('POST', CONVERSIONS_PATH)[0]))
        .toEqual({ fromUnitId: 4, toUnitId: 1, factor: 3 });
      expect(server.requests.filter((request) => request.method === 'PUT' && request.url.includes(CONVERSIONS_PATH)))
        .toHaveLength(0);
    });

  it('F1, W07.2: the dialog is open while the units load, so nothing behind it can be started; closing cancels',
    async () => {
      const choices = holdAnswers('GET', UNITS_PATH, asksForChoices);
      const { user, server } = await renderUnits('/units', { before: choices.before });
      await user.click(screen.getByRole('button', { name: 'New global conversion' }));
      const dialog = within(await screen.findByRole('dialog', { name: 'New global conversion' }));
      await vi.waitFor(() => expect(unitTable().closest('[inert]')).not.toBeNull());
      await user.click(dialog.getByRole('button', { name: 'Cancel' }));
      await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
      expect(server.requestsTo('GET', UNITS_PATH).find(asksForChoices)?.signal.aborted).toBe(true);
    });

  it('N1, W07.2, W00.7: a "reload" answered after its dialog was closed leaves the next dialog alone', async () => {
    const reload = holdAnswers('GET', `${CONVERSIONS_PATH}/22`);
    const { user, server, state, notices } = await renderUnits('/units', { before: reload.before });
    await chooseAction(user, globalConversions(), '1 Tablespoon = 15 ml', 'Edit');
    const edit = within(await screen.findByRole('dialog', { name: 'Edit global conversion' }));
    Object.assign(state.conversions[1]!, { factor: 14.8, version: 2 });
    await replace(user, edit.getByRole('textbox', { name: 'Factor' }), '16');
    await user.click(edit.getByRole('button', { name: 'Save' }));
    await user.click(await edit.findByRole('button', { name: 'Reload' }));
    await vi.waitFor(() => expect(server.requestsTo('GET', `${CONVERSIONS_PATH}/22`)).toHaveLength(1));
    await user.click(edit.getByRole('button', { name: 'Cancel' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: /^Discard/ }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    const dialog = await openNewConversion(user, 'New global conversion');
    await user.type(dialog.getByRole('textbox', { name: 'Factor' }), '7');
    reload.open();
    await settle();
    expect(screen.getByRole('dialog', { name: 'New global conversion' })).toBeInTheDocument();
    expect(dialog.getByRole('textbox', { name: 'Factor' })).toHaveValue('7');
    await user.selectOptions(dialog.getByRole('combobox', { name: 'From unit' }), 'Package (pkg)');
    await user.selectOptions(dialog.getByRole('combobox', { name: 'To unit' }), 'Gram (g)');
    await user.click(dialog.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    expect(await sent(server.requestsTo('POST', CONVERSIONS_PATH)[0])).toEqual({ fromUnitId: 4, toUnitId: 1, factor: 7 });
    expect(server.requestsTo('PUT', `${CONVERSIONS_PATH}/22`)).toHaveLength(1); // the refused one
    expect(notices.notices).toEqual([]);
  });

  it('N1, W07.2, W00.7: the dialog cannot be closed while it saves; the answer closes it', async () => {
    const save = holdAnswers('PUT', `${CONVERSIONS_PATH}/21`);
    const { user, server, state } = await renderUnits('/units', { before: save.before });
    await chooseAction(user, globalConversions(), '1 Kilogram = 1,000 g', 'Edit');
    const dialog = within(await screen.findByRole('dialog', { name: 'Edit global conversion' }));
    await replace(user, dialog.getByRole('textbox', { name: 'Factor' }), '1001');
    await user.click(dialog.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(server.requestsTo('PUT', `${CONVERSIONS_PATH}/21`)).toHaveLength(1));
    await user.click(dialog.getByRole('button', { name: 'Cancel' }));
    await user.click(dialog.getByRole('button', { name: 'Close dialog' }));
    await user.click(dialog.getByRole('textbox', { name: 'Factor' }));
    await user.keyboard('{Escape}');
    await settle();
    expect(screen.queryByRole('alertdialog')).toBeNull();
    expect(screen.getByRole('dialog', { name: 'Edit global conversion' })).toBeInTheDocument();
    save.open();
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    expect(state.conversions[0]).toMatchObject({ factor: 1001, version: 1 });
  });

  it.each([
    ['saved', undefined],
    ['404', () => problemResponse(404, 'NOT_FOUND', 'Not found.')],
    ['409', () => problemResponse(409, 'CONVERSION_EXISTS', 'Refused for the kilogram.')],
  ])('N1, W07.2: the answer to a save (%s) reaches only the dialog it was sent from', async (_name, refusal) => {
    const path = `${CONVERSIONS_PATH}/21`;
    const save = holdAnswers('PUT', path);
    const { user, server } = await renderUnits('/units', { before: (fake) => {
      if (refusal !== undefined) {
        fake.on('PUT', path, refusal);
      }
      save.before(fake);
    } });
    const edits = await editEntries(user);
    await chooseAction(user, globalConversions(), '1 Kilogram = 1,000 g', 'Edit');
    const first = within(await screen.findByRole('dialog', { name: 'Edit global conversion' }));
    await user.click(first.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(server.requestsTo('PUT', path)).toHaveLength(1));
    edits['1 Tablespoon = 15 ml']!();
    await vi.waitFor(() => expect(screen.getByRole('textbox', { name: 'Factor' })).toHaveValue('15'));
    await replace(user, screen.getByRole('textbox', { name: 'Factor' }), '241');
    save.open();
    await settle();
    const dialog = within(screen.getByRole('dialog', { name: 'Edit global conversion' }));
    expect(dialog.getByRole('textbox', { name: 'Factor' })).toHaveValue('241');
    expect(screen.queryByText('Refused for the kilogram.')).toBeNull();
    expect(screen.queryByText(/^This conversion no longer exists/)).toBeNull();
    await user.click(dialog.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    expect(await sent(server.requestsTo('PUT', `${CONVERSIONS_PATH}/22`)[0])).toMatchObject({ factor: 241, version: 0 });
  });

  it('W07.2: editing sends the whole conversion with its version', async () => {
    const { user, server } = await renderUnit(5, 'Tablespoon');
    await vi.waitFor(() => expect(equations(unitConversions())).toHaveLength(1));
    await chooseAction(user, unitConversions(), '1 Tablespoon = 15 ml', 'Edit');
    const dialog = within(await screen.findByRole('dialog', { name: 'Edit global conversion' }));
    expect(dialog.getByRole('textbox', { name: 'Note' })).toHaveValue('Weight per product');
    await user.clear(dialog.getByRole('textbox', { name: 'Note' }));
    await replace(user, dialog.getByRole('textbox', { name: 'Factor' }), '20');
    await user.click(dialog.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(rowsOf(unitConversions())).toEqual([['1 Tablespoon', '= 20 ml', 'Global', '–']]));
    expect(await sent(server.requestsTo('PUT', `${CONVERSIONS_PATH}/22`)[0]))
      .toEqual({ fromUnitId: 5, toUnitId: 3, factor: 20, version: 0 });
  });

  it('W07.2, W00.7: a conversion changed by someone else is reloaded into the dialog and the lists', async () => {
    const { user, state } = await renderUnits();
    await chooseAction(user, globalConversions(), '1 Tablespoon = 15 ml', 'Edit');
    const dialog = within(await screen.findByRole('dialog', { name: 'Edit global conversion' }));
    Object.assign(state.conversions[1]!, { factor: 14.8, version: 2 });
    const factor = dialog.getByRole('textbox', { name: 'Factor' });
    await replace(user, factor, '16');
    await user.click(dialog.getByRole('button', { name: 'Save' }));
    await user.click(await dialog.findByRole('button', { name: 'Reload' }));
    await vi.waitFor(() => expect(factor).toHaveValue('14.8'));
    await vi.waitFor(() => expect(equations(globalConversions())).toContain('1 Tablespoon = 14.8 ml'));
    await replace(user, factor, '16');
    await user.click(dialog.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(equations(globalConversions())).toContain('1 Tablespoon = 16 ml'));
    expect(state.conversions[1]).toMatchObject({ factor: 16, version: 3 });
  });

  it('W07.2: a conversion deleted by someone else closes the dialog and says so', async () => {
    const { user, state } = await renderUnits();
    await chooseAction(user, globalConversions(), '1 Tablespoon = 15 ml', 'Edit');
    const dialog = within(await screen.findByRole('dialog', { name: 'Edit global conversion' }));
    state.conversions.splice(1, 1);
    await replace(user, dialog.getByRole('textbox', { name: 'Factor' }), '16');
    await user.click(dialog.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(/^This conversion no longer exists/)).toBeInTheDocument();
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    await vi.waitFor(() => expect(equations(globalConversions())).toEqual(['1 Kilogram = 1,000 g']));
    await user.click(screen.getByRole('button', { name: 'Close message' }));
    expect(screen.queryByText(/^This conversion no longer exists/)).toBeNull();
  });

  it('W07.2, W00.7: closing the dialog with input asks first', async () => {
    const { user } = await renderUnits();
    const dialog = await openNewConversion(user, 'New global conversion');
    await user.type(dialog.getByRole('textbox', { name: 'Factor' }), '5');
    await user.click(dialog.getByRole('button', { name: 'Cancel' }));
    const question = await screen.findByRole('alertdialog', { name: 'Discard changes?' });
    await user.click(within(question).getByRole('button', { name: 'Discard changes' }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog', { name: 'New global conversion' })).toBeNull());
  });

  it('W07.3: a conversion changed by someone else is not deleted; the list shows the current one', async () => {
    const { user, server, state } = await renderUnits();
    await vi.waitFor(() => expect(equations(globalConversions())).toHaveLength(2));
    Object.assign(state.conversions[0]!, { factor: 999, version: 1 });
    await chooseAction(user, globalConversions(), '1 Kilogram = 1,000 g', 'Delete');
    await answerDeletion(user, '1 Kilogram = 1,000 g');
    expect(await screen.findByText(/was changed meanwhile, so it was not deleted/)).toBeInTheDocument();
    expect(server.requestsTo('DELETE', `${CONVERSIONS_PATH}/21`)[0]?.headers.get('If-Match')).toBe('"0"');
    await vi.waitFor(() => expect(equations(globalConversions())).toContain('1 Kilogram = 999 g'));
    await user.click(screen.getByRole('button', { name: 'Close message' }));
    expect(screen.queryByText(/was changed meanwhile/)).toBeNull();
  });

  it('W07.2: when the units to choose from cannot be loaded, the dialog says so and tries again', async () => {
    let fails = true;
    const { user, notices } = await renderUnits('/units', { before: (server) => {
      const answer = server.handlerFor('GET', UNITS_PATH);
      server.on('GET', UNITS_PATH, (request) => (fails && asksForChoices(request)
        ? problemResponse(500, 'INTERNAL_ERROR', 'Failed.') : answer(request)));
    } });
    await user.click(screen.getByRole('button', { name: 'New global conversion' }));
    const dialog = within(await screen.findByRole('dialog', { name: 'New global conversion' }));
    expect(await dialog.findByText(UNITS_FAILED)).toBeInTheDocument();
    fails = false;
    await user.click(dialog.getByRole('button', { name: 'Try again' }));
    expect(await dialog.findAllByRole('option', { name: 'Gram (g)' })).toHaveLength(2);
    expect(dialog.queryByText(UNITS_FAILED)).toBeNull();
    expect(notices.notices).toEqual([]);
  });

  it('N2, W07.2, W00.7: "try again" keeps the focus in the dialog: at the button, then at the first field', async () => {
    const answers: ((response: Response) => void)[] = [];
    const { user } = await renderUnits('/units', { before: (server) => {
      const answer = server.handlerFor('GET', UNITS_PATH);
      server.on('GET', UNITS_PATH, (request) => (asksForChoices(request) && answers.length < 3
        ? new Promise<Response>((resolve) => {
          answers.push(resolve);
        }) : answer(request)));
    } });
    const failed = () => problemResponse(500, 'INTERNAL_ERROR', 'Failed.');
    await user.click(screen.getByRole('button', { name: 'New global conversion' }));
    const dialog = within(await screen.findByRole('dialog', { name: 'New global conversion' }));
    await vi.waitFor(() => expect(answers).toHaveLength(1));
    answers[0]!(failed());
    const retry = await dialog.findByRole('button', { name: 'Try again' });
    await user.click(retry);
    await vi.waitFor(() => expect(answers).toHaveLength(2));
    await vi.waitFor(() => expect(dialog.queryByText(UNITS_FAILED)).toBeNull());
    expect(retry).toHaveFocus();
    answers[1]!(failed());
    await dialog.findByText(UNITS_FAILED);
    expect(retry).toHaveFocus();
    await user.keyboard('{Enter}');
    await vi.waitFor(() => expect(answers).toHaveLength(3));
    answers[2]!(jsonResponse({ content: [], page: 0, size: 500, totalElements: 0 }));
    await vi.waitFor(() => expect(dialog.queryByRole('button', { name: 'Try again' })).toBeNull());
    await vi.waitFor(() => expect(dialog.getByRole('combobox', { name: 'From unit' })).toHaveFocus());
    await user.keyboard('{Escape}');
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
  });

  it('N4, W07.2: the amount of a conversion stays on one line', async () => {
    await renderUnits();
    await vi.waitFor(() => expect(equations(globalConversions())).toHaveLength(2));
    const amounts = [...globalConversions().querySelectorAll('tbody td:nth-child(2) > div')];
    expect(amounts.map((amount) => plain(amount.textContent))).toEqual(['= 1,000 g', '= 15 ml']);
    amounts.forEach((amount) => expect(amount).toHaveClass('data-table__content--single-line'));
  });

  it('N5, G2, W07.1: leaving while a chosen unit is loaded the first time cancels it; no notice about it', async () => {
    const path = `${UNITS_PATH}/5`;
    let fail: () => void = () => undefined;
    const { user, server, router, notices } = await renderUnits();
    server.on('GET', path, () => new Promise((_resolve, reject) => {
      fail = () => reject(new TypeError('offline'));
    }));
    await user.click(screen.getByRole('link', { name: 'Tablespoon' }));
    await vi.waitFor(() => expect(server.requestsTo('GET', path)).toHaveLength(1));
    await router.push('/');
    fail();
    await settle();
    expect(server.requestsTo('GET', path)[0]?.signal.aborted).toBe(true);
    expect(notices.notices).toEqual([]);
  });

  it('W07.2: leaving while the units to choose from are loading reports nothing', async () => {
    const { user, server, router, notices } = await renderUnits();
    server.on('GET', UNITS_PATH, (request) => new Promise((_resolve, reject) => {
      request.signal.addEventListener('abort', () => reject(request.signal.reason as Error));
    }));
    await user.click(screen.getByRole('button', { name: 'New global conversion' }));
    await router.push('/');
    await settle();
    expect(server.requestsTo('GET', UNITS_PATH).at(-1)?.signal.aborted).toBe(true);
    expect(notices.notices).toEqual([]);
  });

  it('G2, W07.1, W07.2: leaving cancels the unit, the units and the conversions being read; no notice about them',
    async () => {
      const { user, server, router, notices } = await renderUnit(5, 'Tablespoon');
      await vi.waitFor(() => expect(equations(unitConversions())).toHaveLength(1));
      const before = server.requests.length;
      const failures: (() => void)[] = [];
      const paths = [UNITS_PATH, `${UNITS_PATH}/5`, CONVERSIONS_PATH];
      paths.forEach((path) => server.on('GET', path, () => new Promise((_resolve, reject) => {
        failures.push(() => reject(new TypeError('offline')));
      })));
      await user.type(panel('Tablespoon').getByRole('textbox', { name: 'Plural' }), 'x');
      await user.click(panel('Tablespoon').getByRole('button', { name: 'Save' }));
      // the list, the unit, its conversions and the global ones are read again after saving
      await vi.waitFor(() => expect(failures).toHaveLength(4));
      await router.push('/');
      failures.forEach((fail) => fail());
      await settle();
      const reads = server.requests.slice(before).filter((request) => request.method === 'GET'
        && paths.includes(new URL(request.url).pathname));
      expect(reads.map((request) => request.signal.aborted)).toEqual([true, true, true, true]);
      expect(notices.notices).toEqual([]);
    });

  it('W07.4, FM-U-3: the page names the order in which conversions are looked up', async () => {
    await renderUnits();
    expect(screen.getByText(/barcode → product → parent product → global\. They apply in both directions/))
      .toBeInTheDocument();
  });
});

describe('permissions (W07, Q-SEC-7)', () => {
  it('W07.1, W07.2: without the permission to change, everything is shown and nothing can be changed', async () => {
    await renderUnit(4, 'Package', { permissions: READER });
    await vi.waitFor(() => expect(equations(unitConversions())).toHaveLength(2));
    await vi.waitFor(() => expect(equations(globalConversions())).toHaveLength(2));
    expect(screen.getByText(/Changing them needs the permission “Edit master data”/)).toBeInTheDocument();
    expect([...document.querySelectorAll('.unit-panel__facts dd')].map((entry) => entry.textContent))
      .toEqual(['Package', 'Packages', 'pkg', 'Package', '1', 'Content differs per product', 'Yes']);
    expect(panel('Package').queryByRole('textbox')).toBeNull();
    for (const name of [/^New /, /^Actions for/, 'Save']) {
      expect(screen.queryByRole('button', { name })).toBeNull();
    }
    for (const table of [unitTable(), unitConversions(), globalConversions()]) {
      expect(within(table).queryByRole('columnheader', { name: 'Actions' })).toBeNull(); // N5: the column goes too
    }
  });

  it('W00.2: without the permission to read, the address shows "no access" and nothing is requested', async () => {
    const { server } = await renderApp('/units', { user: withPermissions('STOCK_READ'), before: (fake) => {
      installUnitsServer(fake, shippedUnits());
    } });
    expect(await screen.findByRole('heading', { level: 1, name: /access/i })).toBeInTheDocument();
    expect(server.requestsTo('GET', UNITS_PATH)).toHaveLength(0);
    expect(screen.queryByRole('link', { name: 'Units' })).toBeNull();
  });

  it('M1-W0b (C2) W07.1, Q-UX-1: after saving a unit in place the focus is on "save", never on the page', async () => {
    const { user, server } = await renderUnit(1, 'Gram');
    await user.type(panel('Gram').getByRole('textbox', { name: 'Name' }), '!');
    await user.click(panel('Gram').getByRole('button', { name: 'Save' }));
    await screen.findByRole('heading', { name: 'Unit “Gram!”' });
    expect(server.requestsTo('PUT', `${UNITS_PATH}/1`)).toHaveLength(1);
    await settle();
    expect(panel('Gram!').getByRole('button', { name: 'Save' })).toHaveFocus();
  });
});
