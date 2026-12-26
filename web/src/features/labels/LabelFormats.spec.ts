import { screen, within } from '@testing-library/vue';
import { describe, expect, it, vi } from 'vitest';
import { settle } from '@/test/app';
import { onPage, pageBecomes } from '@/test/events';
import { fakeTab, READER, renderLabels, scan, WRITER, type LabelPageOptions } from '@/test/labels/labelPages';
import { FORMATS_PATH } from '@/test/labels/labelsServer';
import { problem } from '@/test/masterData/masterDataServer';
import { answerDeletion, chooseAction, openMenu, replace, rowsOf, sent } from '@/test/pageActions';

const table = () => screen.getByRole('table', { name: 'Label formats' });
const panel = (name: string) => within(screen.getByRole('region', { name: `Label format “${name}”` }));
const DEFAULT_LABEL = 'Default label format';

async function renderFormats(path = '/labels/formats', options: LabelPageOptions = {}) {
  const app = await renderLabels(path, options);
  await onPage(() => screen.queryByRole('link', { name: 'Four big ones' }));
  return app;
}

describe('maintaining label formats (W27.5, FM-QR-5)', () => {
  it('W27.5: every format with sheet, labels and size; below the page of the labels', async () => {
    await renderFormats();
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Manage label formats');
    expect(rowsOf(table())).toEqual([
      ['A4 · 24 labels', '210 × 297 mm', '24', '70 × 37 mm', 'Yes'],
      ['A4 · 65 labels', '210 × 297 mm', '65', '38.1 × 21.2 mm', 'Yes'],
      ['Four big ones', '100 × 100 mm', '4', '50 × 50 mm', 'Yes'],
      ['Old sheets', '100 × 100 mm', '1', '100 × 50 mm', 'No'],
    ].map((row) => (row[0] === 'Old sheets' ? ['Old sheets', '210 × 297 mm', '1', '100 × 50 mm', 'No'] : row)));
    expect(screen.getByRole('link', { name: 'Back to the print list' })).toHaveAttribute('href', '/labels');
  });

  it('W27.5: searched by name and by active', async () => {
    const { user } = await renderFormats();
    await user.type(screen.getByRole('searchbox', { name: 'Search name' }), 'a4');
    await pageBecomes(() => expect(rowsOf(table())).toHaveLength(2));
    await user.clear(screen.getByRole('searchbox', { name: 'Search name' }));
    await user.selectOptions(screen.getByRole('combobox', { name: 'Active' }), 'Inactive only');
    await pageBecomes(() => expect(rowsOf(table()).map(([name]) => name)).toEqual(['Old sheets']));
  });

  it('W27.5: every field is saved with the version', async () => {
    const { user, server } = await renderFormats('/labels/formats?format=2');
    await screen.findByRole('heading', { name: 'Label format “A4 · 65 labels”' });
    const fields = panel('A4 · 65 labels');
    for (const [name, value] of [['Name', 'Mine'], ['Width of the sheet', '211'], ['Height of the sheet', '298'],
      ['Left margin', '4.5'], ['Top margin', '9'], ['Columns', '4'], ['Rows', '11'], ['Gap between columns (mm)', '2'],
      ['Gap between rows (mm)', '0.5'], ['Label width (mm)', '40.25'], ['Label height (mm)', '23.75'],
      ['Code size (mm)', '15'], ['Font size (pt)', '6.5']] as const) {
      await replace(user, fields.getByRole('textbox', { name }), value);
    }
    await user.selectOptions(fields.getByRole('combobox', { name: 'Arrangement' }), 'Text below the code');
    await user.selectOptions(fields.getByRole('combobox', { name: 'Lines of text' }), '1');
    await user.click(fields.getByRole('checkbox', { name: 'Print a frame around each label' }));
    await user.click(fields.getByRole('checkbox', { name: 'Active' }));
    await user.click(fields.getByRole('button', { name: 'Save' }));
    await screen.findByRole('heading', { name: 'Label format “Mine”' });
    expect(await sent(server.requestsTo('PUT', `${FORMATS_PATH}/2`)[0])).toEqual({ name: 'Mine', pageWidth: 211,
      pageHeight: 298, marginLeft: 4.5, marginTop: 9, columns: 4, rows: 11, gapHorizontal: 2, gapVertical: 0.5,
      labelWidth: 40.25, labelHeight: 23.75, qrSize: 15, fontSize: 6.5, layout: 'TEXT_BELOW', textLines: 1,
      showBorder: true, active: false, version: 0 });
    await vi.waitFor(() => expect(rowsOf(table())[1]?.[0]).toBe('Mine'));
  });

  it.each([
    ['Columns', '4', 'The columns need 280 mm, but the sheet is only 210 mm wide.'],
    ['Rows', '9', 'The rows need 333.5 mm, but the sheet is only 297 mm high.'],
    ['Label width (mm)', '25', 'The code with its white margin and the text need 27.62 mm, but the label is only 25 mm wide.'],
    ['Label height (mm)', '30', 'The code with its white margin and the text need 33.55 mm, but the label is only 30 mm high.'],
    ['Gap between columns (mm)', '211', 'The value must be at most 210.'],
    ['Gap between rows (mm)', '298', 'The value must be at most 297.'],
  ])('W27.5, FM-QR-6: "%s" = %s is refused by the server at its field', async (field, value, message) => {
    const { user } = await renderFormats('/labels/formats?format=1');
    await screen.findByRole('heading', { name: 'Label format “A4 · 24 labels”' });
    const fields = panel('A4 · 24 labels');
    await replace(user, fields.getByRole('textbox', { name: field }), value);
    await user.click(fields.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(fields.getByRole('textbox', { name: field })).toHaveAccessibleDescription(message));
  });

  it('W27.5, FM-QR-6: beside the code, the room for the text counts, too', async () => {
    const { user } = await renderFormats('/labels/formats?format=2');
    await screen.findByRole('heading', { name: 'Label format “A4 · 65 labels”' });
    const fields = panel('A4 · 65 labels');
    await replace(user, fields.getByRole('textbox', { name: 'Label width (mm)' }), '31');
    await user.click(fields.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(fields.getByRole('textbox', { name: 'Label width (mm)' })).toHaveAccessibleDescription(
      'The code with its white margin and the text need 31.34 mm, but the label is only 31 mm wide.'));
  });

  it('W27.5, W04.4: a scan into the form of a format saves and changes nothing and is said; nor does Enter save',
    async () => {
      const { user, server } = await renderFormats('/labels/formats?format=1');
      await screen.findByRole('heading', { name: 'Label format “A4 · 24 labels”' });
      const fields = panel('A4 · 24 labels');
      const name = fields.getByRole('textbox', { name: 'Name' });
      await user.click(name);
      await scan(user, '4001234567893');
      expect(await screen.findByText(/^The scanned code “4001234567893” was not used\. Scanning works on the page/))
        .toBeInTheDocument();
      expect(name).toHaveValue('A4 · 24 labels');
      await user.type(name, '!{Enter}');
      screen.getByRole('button', { name: 'New format' }).focus();
      await scan(user, '40012345');
      await screen.findByText(/^The scanned code “40012345” was not used/);
      await settle();
      expect(screen.queryByRole('dialog')).toBeNull();
      expect(server.requestsTo('PUT', `${FORMATS_PATH}/1`)).toHaveLength(0);
      await user.click(fields.getByRole('button', { name: 'Save' }));
      await screen.findByRole('heading', { name: 'Label format “A4 · 24 labels!”' });
    });

  it('W27.5, W04.4: a scan in the dialog of a new format creates nothing and is said there', async () => {
    const { user, server } = await renderFormats();
    await user.click(screen.getByRole('button', { name: 'New format' }));
    const dialog = within(await screen.findByRole('dialog', { name: 'New format' }));
    const name = dialog.getByRole('textbox', { name: 'Name' });
    await user.type(name, 'Mine{Enter}');
    await scan(user, '4001234567893');
    await dialog.findByText(/^The scanned code “4001234567893” was not used/);
    await settle();
    expect(name).toHaveValue('Mine');
    expect(screen.getAllByText(/^The scanned code/)).toHaveLength(1); // not on the page behind it, too
    expect(server.requestsTo('POST', FORMATS_PATH)).toHaveLength(0);
  });

  it('W27.5, FM-QR-6: a code below 12 mm or a side of 0 is not sent', async () => {
    const { user, server } = await renderFormats('/labels/formats?format=1');
    await screen.findByRole('heading', { name: 'Label format “A4 · 24 labels”' });
    const fields = panel('A4 · 24 labels');
    await replace(user, fields.getByRole('textbox', { name: 'Code size (mm)' }), '11');
    await replace(user, fields.getByRole('textbox', { name: 'Label width (mm)' }), '0');
    await user.click(fields.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(fields.getByRole('textbox', { name: 'Code size (mm)' })).toHaveAccessibleDescription(/12/));
    expect(fields.getByRole('textbox', { name: 'Label width (mm)' }))
      .toHaveAccessibleDescription('The side of a label must be greater than 0.');
    expect(server.requestsTo('PUT', `${FORMATS_PATH}/1`)).toHaveLength(0);
  });

  it('W27.5: a new format is created in a dialog; a taken name is said at the field', async () => {
    const { user, server, router } = await renderFormats();
    await user.click(screen.getByRole('button', { name: 'New format' }));
    const dialog = within(await screen.findByRole('dialog', { name: 'New format' }));
    for (const [name, value] of [['Name', 'four BIG ones'], ['Columns', '2'], ['Rows', '5'], ['Label width (mm)', '100'],
      ['Label height (mm)', '50']] as const) {
      await replace(user, dialog.getByRole('textbox', { name }), value);
    }
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    await vi.waitFor(() => expect(dialog.getByRole('textbox', { name: 'Name' }))
      .toHaveAccessibleDescription(/This name is already used/));
    await replace(user, dialog.getByRole('textbox', { name: 'Name' }), 'Ten');
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    await screen.findByRole('heading', { name: 'Label format “Ten”' });
    expect(router.currentRoute.value.query).toEqual({ format: '100' });
    expect(await sent(server.requestsTo('POST', FORMATS_PATH).at(-1))).toEqual({ name: 'Ten', pageWidth: 210,
      pageHeight: 297, marginTop: 0, marginLeft: 0, columns: 2, rows: 5, gapHorizontal: 0, gapVertical: 0,
      labelWidth: 100, labelHeight: 50, qrSize: 20, textLines: 2, fontSize: 7, layout: 'TEXT_BELOW', showBorder: false,
      active: true });
  });

  it('W27.5: a copy starts with all values of its format', async () => {
    const { user, state } = await renderFormats();
    await chooseAction(user, table(), 'A4 · 65 labels', 'Copy');
    const dialog = within(await screen.findByRole('dialog', { name: 'New format from “A4 · 65 labels”' }));
    expect(dialog.getByRole('textbox', { name: 'Name' })).toHaveValue('A4 · 65 labels (copy)');
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    await screen.findByRole('heading', { name: 'Label format “A4 · 65 labels (copy)”' });
    expect(state.formats.at(-1)).toEqual({ ...state.formats[1], id: 100, system: false, name: 'A4 · 65 labels (copy)' });
  });

  it('W27.5: deactivated and deleted from the menu, the shipped ones too', async () => {
    const { user, state } = await renderFormats();
    await chooseAction(user, table(), 'Four big ones', 'Deactivate');
    await vi.waitFor(() => expect(rowsOf(table())[2]?.at(-1)).toBe('No'));
    await chooseAction(user, table(), 'A4 · 24 labels', 'Delete');
    await answerDeletion(user, 'A4 · 24 labels');
    await vi.waitFor(() => expect(rowsOf(table())).toHaveLength(3));
    expect(state.formats.map(({ id }) => id)).toEqual([2, 3, 4]);
  });

  it('W27.5, W00.7: a format changed elsewhere is not overwritten', async () => {
    const { user, state } = await renderFormats('/labels/formats?format=3');
    await screen.findByRole('heading', { name: 'Label format “Four big ones”' });
    state.formats[2]!.version = 4;
    await replace(user, panel('Four big ones').getByRole('textbox', { name: 'Left margin' }), '1');
    await user.click(panel('Four big ones').getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(/^Someone else has changed this entry in the meantime/)).toBeInTheDocument();
  });

  it('W27.4, W27.5: the test page of a format from the menu and beside the form; what is refused is said', async () => {
    const { tab } = fakeTab();
    const { user, server, state } = await renderFormats('/labels/formats?format=4');
    await screen.findByRole('heading', { name: 'Label format “Old sheets”' });
    await user.click(panel('Old sheets').getByRole('button', { name: 'Test print (frames only)' }));
    await vi.waitFor(() => expect(tab.location.replace).toHaveBeenCalledTimes(1));
    await chooseAction(user, table(), 'A4 · 24 labels', 'Test print (frames only)');
    await vi.waitFor(() => expect(tab.location.replace).toHaveBeenCalledTimes(2));
    expect(server.requestsTo('GET', `${FORMATS_PATH}/1/test-page`)).toHaveLength(1);
    state.formats.splice(2, 1);
    await chooseAction(user, table(), 'Four big ones', 'Test print (frames only)');
    expect(await screen.findByRole('alert')).toBeInTheDocument();
    expect(tab.close).toHaveBeenCalled();
  });

  it('W27.5: readers see every measure as text and print the test page, nothing else', async () => {
    const { user } = await renderFormats('/labels/formats?format=2', { permissions: READER });
    await screen.findByRole('heading', { name: 'Label format “A4 · 65 labels”' });
    expect(screen.getByText('You can view the label formats. Changing them needs the permission “Edit master data”.'))
      .toBeInTheDocument();
    expect(panel('A4 · 65 labels').getAllByRole('definition').map(({ textContent }) => textContent)).toEqual([
      '210 × 297 mm', 'left 4.75 mm, top 10.7 mm', '5 × 13 = 65 labels', 'horizontal 2.5 mm, vertical 0 mm',
      '38.1 × 21.2 mm', '14 mm', 'lines: 3 · 7 pt · Text beside the code', 'No', 'Yes']);
    expect(screen.queryByRole('button', { name: 'New format' })).toBeNull();
    const menu = await openMenu(user, within(table()).getAllByRole('button', { name: /^Actions for/ })[0]!);
    expect(within(menu).getAllByRole('menuitem').map(({ textContent }) => textContent?.trim()))
      .toEqual(['Test print (frames only)']);
  });
});

describe('the settings tab "Labels" (W23.1, W27.5)', () => {
  const ADMIN: LabelPageOptions = { permissions: [...WRITER, 'SETTINGS_ADMIN'] };
  const choice = () => onPage(() => screen.queryByRole('combobox', { name: DEFAULT_LABEL }));
  const optionsOf = (field: HTMLElement) => within(field).getAllByRole('option').map(({ textContent }) => textContent?.trim());

  it('W23.1, W04.4: a scan does not change the default format', async () => {
    const { user } = await renderFormats('/settings/labels', ADMIN);
    const field = await choice();
    field.focus();
    await scan(user, '4001234567893');
    await screen.findByText(/^The scanned code “4001234567893” was not used/);
    expect(field).toHaveDisplayValue('None (the first active format)');
  });

  it('W23.1, W27.5: the default format is a choice of the active formats and is saved as its id', async () => {
    const { user, settings } = await renderFormats('/settings/labels', ADMIN);
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Labels');
    const field = await choice();
    expect(optionsOf(field)).toEqual(['None (the first active format)', 'A4 · 24 labels', 'A4 · 65 labels', 'Four big ones']);
    expect(field).toHaveDisplayValue('None (the first active format)');
    await user.selectOptions(field, 'Four big ones');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await vi.waitFor(async () => expect(await settings.putBodies())
      .toEqual([{ settings: [{ key: 'labels.defaultFormatId', value: 3 }] }]));
  });

  it('W27.5: a format created here can be chosen at once; an inactive or deleted default stays named', async () => {
    const { user } = await renderFormats('/settings/labels', { ...ADMIN, defaultFormat: 3 });
    expect(await choice()).toHaveDisplayValue('Four big ones');
    await chooseAction(user, table(), 'Four big ones', 'Deactivate');
    await vi.waitFor(async () => expect(await choice()).toHaveDisplayValue('Four big ones (inactive)'));
    await chooseAction(user, table(), 'Four big ones', 'Delete');
    await answerDeletion(user, 'Four big ones');
    await vi.waitFor(async () => expect(await choice()).toHaveDisplayValue('A format that no longer exists'));
    await chooseAction(user, table(), 'A4 · 65 labels', 'Copy');
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Create' }));
    await vi.waitFor(async () => expect(optionsOf(await choice())).toContain('A4 · 65 labels (copy)'));
  });

  it('W23.1: a setting the user may not change is shown by name, and its default too', async () => {
    await renderFormats('/settings/labels', { ...ADMIN, defaultFormat: 2,
      arrange: (_state, server) => server.lockedSettings.add('labels.defaultFormatId') });
    expect(await screen.findByText(/Default: None \(the first active format\)/)).toBeInTheDocument();
    expect(screen.queryByRole('combobox', { name: DEFAULT_LABEL })).toBeNull();
    expect(within(screen.getByRole('group', { name: 'Printing' })).getByText('A4 · 65 labels')).toBeInTheDocument();
  });

  it('W23.1: formats that cannot be read are said and can be tried again', async () => {
    const { user, server } = await renderLabels('/settings/labels', { ...ADMIN,
      before: (fake) => fake.on('GET', FORMATS_PATH, () => problem(500, 'INTERNAL_ERROR')) });
    const message = await screen.findByText('The label formats to choose from could not be loaded.');
    expect(message).toBeInTheDocument();
    server.on('GET', FORMATS_PATH, () => new Response('{"content":[],"page":0,"size":100,"totalElements":0}',
      { headers: { 'Content-Type': 'application/json' } }));
    await user.click(screen.getAllByRole('button', { name: 'Try again' })[0]!);
    expect(optionsOf(await choice())).toEqual(['None (the first active format)']);
  });

  it('W23.1: without the permission for master data the tab says what is missing', async () => {
    const { server } = await renderLabels('/settings/labels', { permissions: ['SETTINGS_ADMIN'] });
    expect(await screen.findByText(/need the permission “View master data”\.$/)).toBeInTheDocument();
    expect(server.requestsTo('GET', FORMATS_PATH)).toHaveLength(0);
  });
});
