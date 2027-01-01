import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { Permission } from '@/api';
import { renderApp, settle, type AppOptions } from '@/test/app';
import { onPage, pageBecomes, titleShown } from '@/test/events';
import { testUser, withPermissions, type FakeServer } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import {
  answerDeletion, chooseAction, expectBusyWithFocus, expectReady, holdAnswers, lastQuery, plain, replace, rowsOf, sent, type User,
} from '@/test/pageActions';
import { reportRejectionsToWindow } from '@/test/rejections';
import {
  GROUP_ORDER_PATH, household, installStoresServer, PRODUCT_GROUPS_PATH, STORES_PATH,
} from '@/test/stores/storesServer';
import { enableUploads, fileOf } from '@/test/uploads';
import { LOGO_MAX_BYTES } from './limits';
import { simulateKeys } from '@/test/products/scannerKeys';

/** The keys here are those of a person: as fast as a test sends them they would be a scan (W04.4). */
const speed = simulateKeys();
beforeEach(() => speed.likePerson());

const READER: Permission[] = ['MASTERDATA_READ'];
const WRITER: Permission[] = ['MASTERDATA_READ', 'MASTERDATA_WRITE'];
const STORE_IN_USE = 'The store is in use and cannot be deleted. Deactivate it instead.';
const GROUP_IN_USE = 'The product group is in use and cannot be deleted. Deactivate it instead.';
const CONFLICT = /^Someone else has changed these entries in the meantime/;
const LOGO_CONFLICT = /^The logo was not changed: someone else has changed the store in the meantime/;

interface PageOptions extends AppOptions {
  permissions?: Permission[];
}

async function renderPage(path = '/stores', options: PageOptions = {}) {
  const state = household();
  const app = await renderApp(path, {
    ...options, user: options.user ?? withPermissions(...(options.permissions ?? WRITER)),
    before: (server) => {
      installStoresServer(server, state);
      options.before?.(server);
    },
  });
  await onPage(() => screen.queryByRole('link', { name: 'REWE' }));
  await onPage(() => screen.queryByRole('link', { name: 'Fruit' }));
  return { ...app, state, user: userEvent.setup({ delay: null }) };
}

async function renderStore(id: number, name: string, options: PageOptions = {}) {
  const app = await renderPage(`/stores?store=${id}`, options);
  await onPage(() => screen.queryByRole('heading', { name: `Store “${name}”` }));
  return app;
}

async function renderGroup(id: number, name: string, options: PageOptions = {}) {
  const app = await renderPage(`/stores?group=${id}`, options);
  await onPage(() => screen.queryByRole('heading', { name: `Product group “${name}”` }));
  return app;
}

const table = () => screen.getByRole('table', { name: 'Stores' });
const names = () => within(table()).queryAllByRole('rowheader').map((cell) => plain(cell.textContent));
const panel = (title: string) => within(screen.getByRole('region', { name: title }));
const part = (name: string) => within(screen.getByRole('group', { name }));
const nameOf = (title: string) => panel(title).getByRole('textbox', { name: 'Name' });
const save = (title: string) => panel(title).getByRole('button', { name: 'Save' });
/** The names in the order list, read from the handles. */
const orderOf = (list: HTMLElement) => within(list).getAllByRole('button', { name: /^Move “[^”]*”$/ })
  .map((handle) => (handle.getAttribute('aria-label') ?? '').slice('Move “'.length, -1));
const readyToMove = (name: string) => pageBecomes(() => expect(screen.getByRole('button', { name }))
  .not.toHaveAttribute('aria-disabled'));
const groupOrder = (of?: string) => onPage(() => screen.queryByRole('list', { name: of === undefined
  ? 'Product groups in the default order' : `Product groups in the order for “${of}”` }));
const source = () => screen.getByRole('combobox', { name: 'Order for' });
const row = (list: HTMLElement, name: string) => within(list).getByRole('link', { name }).closest('li') as HTMLElement;

async function chooseSource(user: User, name: string): Promise<HTMLElement> {
  await onPage(() => within(source()).queryByRole('option', { name }));
  await user.selectOptions(source(), name);
  return groupOrder(name);
}

const alertOf = async (text: string | RegExp) => (await onPage(() => screen.queryByText(text))).closest('[role="alert"]') as HTMLElement;

/** Q-UX-1: whatever happened, the focus is somewhere on the page. */
async function expectFocusOnPage(): Promise<void> {
  await settle();
  expect(document.body).not.toHaveFocus();
}

describe('stores (W10.1)', () => {
  it('W10.1: logo or name on the colour, description, products and active, in the user\'s order', async () => {
    const { server } = await renderPage();
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Stores & product groups');
    expect(within(table()).getAllByRole('columnheader').map((head) => plain(head.textContent)))
      .toEqual(['Name', 'Logo', 'Description', 'Products', 'Active', 'Actions']);
    expect(rowsOf(table())).toEqual([
      ['ALDI', '', 'Main street', '48', 'Yes'],
      ['REWE', 'REWE', '–', '17', 'Yes'],
      ['Market', 'Market', '–', '0', 'Yes'],
      ['Café', 'Café', '–', '0', 'No'],
    ]);
    expect(table().querySelector('img')).toHaveAttribute('src', '/api/v1/files/7');
    expect(lastQuery(server, STORES_PATH)).toMatchObject({ sort: 'sortOrder,asc' });
  });

  it('W10.1, W00.6: receipt text, colour and position are columns on demand', async () => {
    const { user } = await renderPage();
    await user.click(part('Stores').getByRole('button', { name: 'Columns' }));
    for (const name of ['No.', 'Colour', 'Receipt text']) {
      const choice = await screen.findByRole('checkbox', { name });
      expect(choice).not.toBeChecked();
      await user.click(choice);
    }
    expect(rowsOf(table())[1]).toEqual(['REWE', 'REWE', '2', '#CC071E', '–', 'REWE Markt', '17', 'Yes']);
  });

  it('W10.1, W00.3: the page in German', async () => {
    await renderPage('/stores?store=2', { user: { ...withPermissions(...WRITER), language: 'de' }, storedLanguage: 'de' });
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Einkaufsstätten & Produktgruppen');
    expect(rowsOf(await screen.findByRole('table', { name: 'Einkaufsstätten' }))[0]).toEqual(
      ['ALDI', '', 'Main street', '48', 'Ja']);
    expect(await screen.findByRole('heading', { name: 'Einkaufsstätte „REWE“' })).toBeInTheDocument();
    expect(screen.getByLabelText('Logo hochladen')).toHaveAccessibleDescription(/^PNG, JPEG oder GIF, höchstens 10 MiB\./);
    expect(screen.getByRole('combobox', { name: 'Reihenfolge für' })).toHaveDisplayValue('Standardreihenfolge');
  });

  it('W10.1: search and active narrow the list on the server', async () => {
    const { user, server } = await renderPage();
    const search = part('Stores').getByRole('searchbox', { name: 'Search name' });
    await user.type(search, 'cafe');
    await pageBecomes(() => expect(names()).toEqual(['Café']));
    await user.clear(search);
    await user.selectOptions(part('Stores').getByRole('combobox', { name: 'Active' }), 'Active only');
    await pageBecomes(() => expect(names()).toEqual(['ALDI', 'REWE', 'Market']));
    expect(lastQuery(server, STORES_PATH)).toMatchObject({ active: 'true' });
  });

  it('W10.1: a new store is created without a logo, stands at the end, is chosen and offered as an order', async () => {
    const { user, server, router } = await renderPage();
    await user.click(screen.getByRole('button', { name: 'New store' }));
    const dialog = within(await screen.findByRole('dialog', { name: 'New store' }));
    expect(dialog.getByText('You can add a logo once the store has been created.')).toBeInTheDocument();
    expect(dialog.queryByLabelText('Upload a logo')).toBeNull();
    const name = dialog.getByRole('textbox', { name: 'Name' });
    await user.type(name, 'aldi');
    await replace(user, dialog.getByRole('textbox', { name: 'Colour' }), 'red');
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    await vi.waitFor(() => expect(dialog.getByRole('textbox', { name: 'Colour' }))
      .toHaveAccessibleDescription(/Please enter a colour as #/));
    await replace(user, dialog.getByRole('textbox', { name: 'Colour' }), '#112233');
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    await vi.waitFor(() => expect(name).toHaveAccessibleDescription(/This name is already used/));
    await replace(user, name, 'Baker');
    await user.type(dialog.getByRole('textbox', { name: 'Receipt text' }), ' Baker   Smith ');
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    const heading = await screen.findByRole('heading', { name: 'Store “Baker”' });
    expect(await sent(server.requestsTo('POST', STORES_PATH).at(-1)))
      .toEqual({ name: 'Baker', color: '#112233', receiptText: 'Baker Smith', active: true });
    expect(router.currentRoute.value.query).toEqual({ store: '100' });
    await vi.waitFor(() => expect(names().at(-1)).toBe('Baker'));
    await vi.waitFor(() => expect(heading).toHaveFocus());
    expect(await within(source()).findByRole('option', { name: 'Baker' })).toBeInTheDocument();
    expect(screen.getByLabelText('Upload a logo')).toBeInTheDocument();
  });

  it('W10.1, FM-L-4: saving sends every property with the version; the list follows and the focus stays', async () => {
    const { user, server } = await renderStore(3, 'Market');
    await replace(user, nameOf('Store “Market”'), ' Farm shop ');
    await user.type(panel('Store “Market”').getByRole('textbox', { name: 'Receipt text' }), 'FARM');
    await user.click(save('Store “Market”'));
    await screen.findByRole('heading', { name: 'Store “Farm shop”' });
    expect(await sent(server.requestsTo('PUT', `${STORES_PATH}/3`)[0]))
      .toEqual({ name: 'Farm shop', color: '#2E8B57', receiptText: 'FARM', active: true, version: 0 });
    await vi.waitFor(() => expect(names()).toContain('Farm shop'));
    await settle();
    expect(save('Store “Farm shop”')).toHaveFocus();
  });

  it('W10.1, W00.7: too long texts and a taken name are shown at their fields', async () => {
    const { user, server } = await renderStore(3, 'Market');
    const fields = panel('Store “Market”');
    const receipt = fields.getByRole('textbox', { name: 'Receipt text' });
    await user.click(receipt);
    await user.paste(`${'x'.repeat(50)}     ${'y'.repeat(49)}`); // 100 characters as stored
    await user.click(fields.getByRole('textbox', { name: 'Description' }));
    await user.paste('x'.repeat(501));
    await user.click(save('Store “Market”'));
    await vi.waitFor(() => expect(fields.getByRole('textbox', { name: 'Description' }))
      .toHaveAccessibleDescription(/At most 500 characters/));
    expect(receipt).not.toHaveAccessibleDescription(/At most/);
    await user.type(receipt, 'z');
    await user.click(save('Store “Market”'));
    await vi.waitFor(() => expect(receipt).toHaveAccessibleDescription(/At most 100 characters/));
    expect(server.requestsTo('PUT', `${STORES_PATH}/3`)).toHaveLength(0);
    await user.click(fields.getByRole('button', { name: 'Cancel' }));
    await replace(user, nameOf('Store “Market”'), 'rewe');
    await user.click(save('Store “Market”'));
    await vi.waitFor(() => expect(nameOf('Store “Market”')).toHaveAccessibleDescription(/This name is already used/));
    expect(nameOf('Store “Market”')).toHaveFocus();
  });

  it('W10.1, W00.7: a store changed by someone else is not overwritten; "reload" shows the current one', async () => {
    const { user, state } = await renderStore(3, 'Market');
    Object.assign(state.stores[2]!, { name: 'Bazaar', version: 3 });
    await user.type(nameOf('Store “Market”'), 'x');
    await user.click(save('Store “Market”'));
    await user.click(await panel('Store “Market”').findByRole('button', { name: 'Reload' }));
    await screen.findByRole('heading', { name: 'Store “Bazaar”' });
    expect(state.stores[2]).toMatchObject({ name: 'Bazaar', version: 3 });
    await expectFocusOnPage();
  });

  it('W10.1: a store that does not exist says so', async () => {
    await renderPage('/stores?store=999');
    expect(await screen.findByText('This store no longer exists.')).toBeInTheDocument();
  });

  it('W10.1: an unused store is deleted; the chosen one leaves the address, the focus stays on the page', async () => {
    const { user, server, router } = await renderStore(3, 'Market');
    await chooseAction(user, table(), 'Market', 'Delete');
    await answerDeletion(user, 'Market');
    await vi.waitFor(() => expect(names()).not.toContain('Market'));
    expect(server.requestsTo('DELETE', `${STORES_PATH}/3`)[0]?.headers.get('If-Match')).toBe('"0"');
    await vi.waitFor(() => expect(router.currentRoute.value.query).toEqual({}));
    await vi.waitFor(() => expect(within(source()).queryByRole('option', { name: 'Market' })).toBeNull());
    await expectFocusOnPage();
  });

  it('W10.1: a store in use offers no "delete", but is deactivated and activated again, its texts and logo kept',
    async () => {
      const { user, server, state } = await renderPage();
      await user.click(within(table()).getByRole('button', { name: /Actions for ALDI/ }));
      await screen.findByRole('menuitem', { name: 'Deactivate' });
      expect(screen.queryByRole('menuitem', { name: 'Delete' })).toBeNull();
      await user.keyboard('{Escape}');
      await chooseAction(user, table(), 'ALDI', 'Deactivate');
      await vi.waitFor(() => expect(rowsOf(table())[0]?.at(-1)).toBe('No'));
      expect(await sent(server.requestsTo('PUT', `${STORES_PATH}/1`)[0]))
        .toEqual({ name: 'ALDI', color: '#00529B', description: 'Main street', active: false, version: 0 });
      expect(state.stores[0]?.logoFileId).toBe(7);
      expect(await within(source()).findByRole('option', { name: 'ALDI (inactive)' })).toBeInTheDocument();
      await expectFocusOnPage();
      await chooseAction(user, table(), 'ALDI', 'Activate');
      await vi.waitFor(() => expect(rowsOf(table())[0]?.at(-1)).toBe('Yes'));
    });

  it('W10.1, Q-I18N-3: a store that came into use stays, with the reason and "deactivate"; both follow the language',
    async () => {
      const { user, server, state } = await renderPage();
      state.stores[2]!.products = 2;
      await chooseAction(user, table(), 'Market', 'Delete');
      await answerDeletion(user, 'Market');
      const deactivate = within(await alertOf(STORE_IN_USE)).getByRole('button', { name: 'Deactivate' });
      await vi.waitFor(() => expectReady(deactivate));
      await switchLanguage(server, user, 'Deutsch');
      expect(await screen.findByText(/^Die Begründung des Servers liegt in dieser Sprache nicht vor/)).toBeInTheDocument();
      await switchLanguage(server, user, 'English');
      await user.click(within(await alertOf(STORE_IN_USE)).getByRole('button', { name: 'Deactivate' }));
      await vi.waitFor(() => expect(state.stores[2]?.active).toBe(false));
      await vi.waitFor(() => expect(screen.queryByText(STORE_IN_USE)).toBeNull());
      await expectFocusOnPage();
    });

  it('W10.1, D37: the stores in their order mode, moved by keyboard; the choice of an order follows', async () => {
    const { user, server } = await renderPage();
    await user.click(screen.getByRole('button', { name: 'Change order' }));
    const list = await screen.findByRole('list', { name: 'Stores in their order' });
    expect(orderOf(list)).toEqual(['ALDI', 'REWE', 'Market', 'Café']);
    screen.getByRole('button', { name: 'Move “Market”' }).focus();
    await user.keyboard(' {ArrowUp}{ArrowUp} ');
    await vi.waitFor(() => expect(server.requestsTo('PUT', `${STORES_PATH}/order`)).toHaveLength(1));
    expect(await sent(server.requestsTo('PUT', `${STORES_PATH}/order`)[0])).toEqual({ stores: [
      { id: 3, version: 0 }, { id: 1, version: 0 }, { id: 2, version: 0 }, { id: 4, version: 0 }] });
    await readyToMove('Move “Market” down');
    expect(screen.getByRole('button', { name: 'Move “Market”' })).toHaveFocus();
    await user.click(screen.getByRole('button', { name: 'Done' }));
    await vi.waitFor(() => expect(names()).toEqual(['Market', 'ALDI', 'REWE', 'Café']));
    await vi.waitFor(() => expect(within(source()).getAllByRole('option').map((option) => plain(option.textContent)))
      .toEqual(['Default order', 'Market', 'ALDI', 'REWE', 'Café (inactive)']));
  });

  it('W10.1: an order with a stale version is refused; the current order is shown', async () => {
    const { user, state } = await renderPage();
    await user.click(screen.getByRole('button', { name: 'Change order' }));
    await screen.findByRole('list', { name: 'Stores in their order' });
    state.stores[1]!.version = 5;
    await user.click(screen.getByRole('button', { name: 'Move “Market” up' }));
    expect(await screen.findByText(CONFLICT)).toBeInTheDocument();
    await readyToMove('Move “Market” up');
    expect(orderOf(screen.getByRole('list', { name: 'Stores in their order' }))).toEqual(['ALDI', 'REWE', 'Market', 'Café']);
  });
});

describe('the logo of a store (W10.1, FM-L-2)', () => {
  const LOGO = `${STORES_PATH}/3/logo`;
  const input = (label: 'Upload a logo' | 'Replace the logo') => onPage(() => screen.queryByLabelText(label));
  const picture = (name = 'logo.png', content = 'PNG', type = 'image/png') => fileOf(content, name, type);
  const logoOf = (name: string) => screen.queryByRole('img', { name: `Logo of ${name}` });

  async function renderMarket(options: PageOptions = {}) {
    await enableUploads();
    return renderStore(3, 'Market', options);
  }

  it('W10.1: types and size are said before the upload; a chosen file is uploaded at once and shown everywhere',
    async () => {
      const { user, server, state } = await renderMarket();
      const field = await input('Upload a logo');
      expect(field).toHaveAccessibleDescription(/^PNG, JPEG or GIF, at most 10 MiB\./);
      expect(field.getAttribute('accept')).toContain('image/png');
      await user.upload(field, picture());
      await vi.waitFor(() => expect(logoOf('Market')).toHaveAttribute('src', '/api/v1/files/100'));
      const [request] = server.requestsTo('PUT', LOGO);
      expect(request?.headers.get('If-Match')).toBe('"0"');
      expect(state.stores[2]).toMatchObject({ logoFileId: 100, version: 1 });
      await vi.waitFor(() => expect(within(table()).getByRole('row', { name: /Market/ }).querySelector('img'))
        .toHaveAttribute('src', '/api/v1/files/100'));
      expect(await input('Replace the logo')).toHaveValue('');
      await expectFocusOnPage();
    });

  it('W10.1: replaced by another file, then removed after a question; the store shows its name again', async () => {
    const removal = holdAnswers('DELETE', LOGO);
    const { user, server } = await renderMarket({ before: removal.before });
    await user.upload(await input('Upload a logo'), picture());
    await user.upload(await input('Replace the logo'), picture('photo.jpg', 'JPEG', 'image/jpeg'));
    await vi.waitFor(() => expect(logoOf('Market')).toHaveAttribute('src', '/api/v1/files/101'));
    await vi.waitFor(() => expectReady(screen.getByRole('button', { name: 'Remove logo' })));
    await user.click(screen.getByRole('button', { name: 'Remove logo' }));
    let question = await screen.findByRole('alertdialog', { name: 'Remove the logo?' });
    await user.click(within(question).getByRole('button', { name: 'Cancel' }));
    await settle();
    expect(server.requestsTo('DELETE', LOGO)).toHaveLength(0);
    await user.click(screen.getByRole('button', { name: 'Remove logo' }));
    question = await screen.findByRole('alertdialog', { name: 'Remove the logo?' });
    await user.click(within(question).getByRole('button', { name: 'Remove logo' }));
    await vi.waitFor(() => expect(server.requestsTo('DELETE', LOGO)).toHaveLength(1));
    await settle();
    expectBusyWithFocus(screen.getByRole('button', { name: 'Remove logo' }));
    removal.open();
    await vi.waitFor(() => expect(logoOf('Market')).toBeNull());
    expect(server.requestsTo('DELETE', LOGO)[0]?.headers.get('If-Match')).toBe('"2"');
    await input('Upload a logo');
    await expectFocusOnPage(); // the button has gone with the logo
  });

  it.each([
    ['another type', 'SVG', /./], ['an empty file', '', /./], ['too many pixels', 'HUGE', /16,384/],
    ['too complex', 'COMPLEX', /./], ['unreadable', 'BROKEN', /./],
  ])('W10.1: a refused file (%s) is explained at the field; the next one takes the message away', async (_case, content,
    text) => {
    const { user, state } = await renderMarket();
    const field = await input('Upload a logo');
    await user.upload(field, picture('logo.png', content));
    await vi.waitFor(() => expect(field).toHaveAttribute('aria-invalid', 'true'));
    const message = plain(document.getElementById('store-logo-file-errors')?.textContent);
    expect(message).toMatch(text);
    expect(message).not.toMatch(/server\.|[{}]|[A-Z]_[A-Z]/); // a text, no code
    expect(field).toHaveAccessibleDescription(new RegExp(message.slice(0, 20)));
    expect(field).toHaveProperty('files.length', 0);
    expect(screen.queryByText(LOGO_CONFLICT)).toBeNull();
    await expectFocusOnPage();
    await user.upload(field, picture());
    await vi.waitFor(() => expect(state.stores[2]?.logoFileId).toBe(100));
    expect(field).not.toHaveAttribute('aria-invalid');
  });

  it('W10.1, Q-I18N-3: a file over 10 MiB is not sent; the message follows the language', async () => {
    const { user, server } = await renderMarket();
    const field = await input('Upload a logo');
    await user.upload(field, fileOf(new Uint8Array(LOGO_MAX_BYTES + 1), 'big.png', 'image/png'));
    await vi.waitFor(() => expect(field).toHaveAccessibleDescription(/The file is too large/));
    expect(field).toHaveProperty('files.length', 0); // the same name can be chosen again once the file is smaller
    expect(server.requestsTo('PUT', LOGO)).toHaveLength(0);
    await switchLanguage(server, user, 'Deutsch');
    await vi.waitFor(() => expect(field).toHaveAccessibleDescription(/Die Datei ist zu groß/));
  });

  it('W10.1: a file only the server or a proxy finds too large (413) is explained at the field, too', async () => {
    const { user } = await renderMarket({ before: (server) => server.on('PUT', LOGO, () =>
      new Response('<html></html>', { status: 413, headers: { 'Content-Type': 'text/html' } })) });
    const field = await input('Upload a logo');
    await user.upload(field, picture());
    await vi.waitFor(() => expect(field).toHaveAccessibleDescription(/The file is too large/));
  });

  it('W10.1, Q-I18N-3: a server\'s reason at the file is not shown in another language', async () => {
    const { user, server } = await renderMarket();
    const field = await input('Upload a logo');
    await user.upload(field, picture('logo.png', 'COMPLEX'));
    await vi.waitFor(() => expect(field).toHaveAttribute('aria-invalid', 'true'));
    const english = plain(document.getElementById('store-logo-file-errors')?.textContent);
    await switchLanguage(server, user, 'Deutsch');
    await vi.waitFor(() => expect(plain(document.getElementById('store-logo-file-errors')?.textContent)).not.toBe(english));
    expect(field).toHaveAttribute('aria-invalid', 'true');
  });

  it('W10.1: a stale version, or a server busy with other pictures, is said above the logo; the next try works', async () => {
    const { user, state } = await renderMarket();
    Object.assign(state.stores[2]!, { description: 'Changed', version: 4 });
    await user.upload(await input('Upload a logo'), picture());
    expect(await screen.findByText(LOGO_CONFLICT)).toBeInTheDocument();
    expect(state.stores[2]?.logoFileId).toBeUndefined();
    await vi.waitFor(() => expect(panel('Store “Market”').getByRole('textbox', { name: 'Description' }))
      .toHaveValue('Changed')); // the form had no input: it follows
    await user.upload(await input('Upload a logo'), picture());
    await vi.waitFor(() => expect(state.stores[2]).toMatchObject({ logoFileId: 100, version: 5 }));
    await vi.waitFor(() => expect(screen.queryByText(LOGO_CONFLICT)).toBeNull());
  });

  it('W10.1, W00.7: an upload beside a form with input keeps the input, which is then saved without a conflict', async () => {
    const { user, state } = await renderMarket();
    await user.type(nameOf('Store “Market”'), ' 2');
    await user.upload(await input('Upload a logo'), picture());
    await vi.waitFor(() => expect(logoOf('Market')).not.toBeNull());
    expect(nameOf('Store “Market”')).toHaveValue('Market 2');
    await vi.waitFor(() => expectReady(save('Store “Market”')));
    await user.click(save('Store “Market”'));
    await screen.findByRole('heading', { name: 'Store “Market 2”' });
    expect(state.stores[2]).toMatchObject({ name: 'Market 2', logoFileId: 100, version: 2 });
  });

  it('W10.1, W00.7: a foreign change under a form with input refuses the upload and keeps the input', async () => {
    const { user, state } = await renderMarket();
    await user.type(nameOf('Store “Market”'), ' 2');
    Object.assign(state.stores[2]!, { description: 'Changed', version: 4 });
    await user.upload(await input('Upload a logo'), picture());
    await screen.findByText(LOGO_CONFLICT);
    expect(nameOf('Store “Market”')).toHaveValue('Market 2');
    expect(state.stores[2]).toMatchObject({ name: 'Market', version: 4 });
    await vi.waitFor(() => expect(panel('Store “Market”').getByRole('button', { name: 'Cancel' })).toBeEnabled());
    await user.click(panel('Store “Market”').getByRole('button', { name: 'Cancel' }));
    await vi.waitFor(() => expect(panel('Store “Market”').getByRole('textbox', { name: 'Description' }))
      .toHaveValue('Changed'));
    await user.upload(await input('Upload a logo'), picture());
    await vi.waitFor(() => expect(state.stores[2]).toMatchObject({ logoFileId: 100, version: 5 }));
  });

  it('W10.1: a logo someone else replaced is shown beside a form with input, which keeps it', async () => {
    const { user, state } = await renderMarket();
    await user.type(nameOf('Store “Market”'), ' 2');
    Object.assign(state.stores[2]!, { logoFileId: 55, version: 4 });
    await chooseAction(user, table(), 'REWE', 'Deactivate'); // any change on the page reads the stores again
    await vi.waitFor(() => expect(logoOf('Market')).toHaveAttribute('src', '/api/v1/files/55'));
    expect(nameOf('Store “Market”')).toHaveValue('Market 2');
  });

  it('W10.1: an upload may take two minutes, not the usual half', async () => {
    const timer = vi.spyOn(globalThis, 'setTimeout');
    const { user } = await renderMarket();
    expect(timer.mock.calls.filter(([, milliseconds]) => milliseconds === 120_000)).toHaveLength(0);
    await user.upload(await input('Upload a logo'), picture());
    await vi.waitFor(() => expect(logoOf('Market')).not.toBeNull());
    expect(timer.mock.calls.filter(([, milliseconds]) => milliseconds === 120_000)).toHaveLength(1);
  });

  it('W10.1, W00.7: leaving during an upload waits for it; a refusal is said afterwards with the store\'s name', async () => {
    const answers = holdAnswers('PUT', LOGO);
    const { user, router } = await renderMarket({ before: answers.before });
    await user.upload(await input('Upload a logo'), picture('logo.png', 'COMPLEX'));
    await screen.findByText('Uploading the logo');
    expect(await input('Upload a logo')).toBeDisabled();
    await user.click(screen.getByRole('link', { name: 'REWE' }));
    await settle();
    expect(router.currentRoute.value.query).toEqual({ store: '3' });
    answers.open();
    await screen.findByRole('heading', { name: 'Store “REWE”' });
    expect(await screen.findByText(/^The change to “Market” was not saved: ./)).toBeInTheDocument();
    await expectFocusOnPage();
  });

  it('W10.1, Q-SEC-7: without the permission to change, the logo is shown and cannot be changed', async () => {
    await renderStore(1, 'ALDI', { permissions: READER });
    expect(logoOf('ALDI')).toHaveAttribute('src', '/api/v1/files/7');
    expect(screen.queryByLabelText('Replace the logo')).toBeNull();
    expect(screen.queryByRole('button', { name: 'Remove logo' })).toBeNull();
  });
});

describe('product groups (W10.2)', () => {
  it('W10.2: a new group is created in a dialog, stands at the end of the default order and is chosen', async () => {
    const { user, server, router } = await renderPage();
    await user.click(screen.getByRole('button', { name: 'New product group' }));
    const dialog = within(await screen.findByRole('dialog', { name: 'New product group' }));
    const name = dialog.getByRole('textbox', { name: 'Name' });
    await user.type(name, 'BREAD');
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    await vi.waitFor(() => expect(name).toHaveAccessibleDescription(/This name is already used/));
    await replace(user, name, 'Drinks');
    await user.type(dialog.getByRole('textbox', { name: 'Description' }), 'At the back');
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    const heading = await screen.findByRole('heading', { name: 'Product group “Drinks”' });
    expect(await sent(server.requestsTo('POST', PRODUCT_GROUPS_PATH).at(-1)))
      .toEqual({ name: 'Drinks', description: 'At the back', active: true });
    expect(router.currentRoute.value).toMatchObject({ query: { group: '100' }, hash: '#product-groups' });
    await vi.waitFor(async () => expect(orderOf(await groupOrder()).at(-1)).toBe('Drinks'));
    await vi.waitFor(() => expect(heading).toHaveFocus());
  });

  it('W10.2: a group is renamed; the order follows, the focus stays; a stale version offers "reload"', async () => {
    const { user, server, state } = await renderGroup(2, 'Bread');
    expect(panel('Product group “Bread”').getByText(/^Products: 3\./)).toBeInTheDocument();
    await replace(user, nameOf('Product group “Bread”'), 'Bakery');
    await user.click(save('Product group “Bread”'));
    await screen.findByRole('heading', { name: 'Product group “Bakery”' });
    expect(await sent(server.requestsTo('PUT', `${PRODUCT_GROUPS_PATH}/2`)[0]))
      .toEqual({ name: 'Bakery', active: true, version: 0 });
    await vi.waitFor(async () => expect(orderOf(await groupOrder())[1]).toBe('Bakery'));
    await settle();
    expect(save('Product group “Bakery”')).toHaveFocus();
    Object.assign(state.groups[1]!, { name: 'Pastries', version: 7 });
    await user.type(nameOf('Product group “Bakery”'), 'x');
    await user.click(save('Product group “Bakery”'));
    await user.click(await panel('Product group “Bakery”').findByRole('button', { name: 'Reload' }));
    await screen.findByRole('heading', { name: 'Product group “Pastries”' });
  });

  it('W10.2: a group in use is only deactivated; the badge says so and the focus stays on the page', async () => {
    const { user, server } = await renderPage();
    const list = await groupOrder();
    await user.click(within(list).getByRole('button', { name: 'Actions for Fruit' }));
    await screen.findByRole('menuitem', { name: 'Deactivate' });
    expect(screen.queryByRole('menuitem', { name: 'Delete' })).toBeNull();
    await user.keyboard('{Escape}');
    await chooseAction(user, list, 'Fruit', 'Deactivate');
    await within(row(list, 'Fruit')).findByText('Inactive');
    expect(await sent(server.requestsTo('PUT', `${PRODUCT_GROUPS_PATH}/1`)[0]))
      .toEqual({ name: 'Fruit', description: 'At the entrance', active: false, version: 0 });
    await vi.waitFor(() => expect(within(list).getByRole('button', { name: 'Actions for Fruit' })).toHaveFocus());
    await chooseAction(user, list, 'Fruit', 'Activate');
    await vi.waitFor(() => expect(within(row(list, 'Fruit')).queryByText('Inactive')).toBeNull());
  });

  it('W10.2: an unused group is deleted; one that came into use offers to deactivate it instead', async () => {
    const { user, state } = await renderGroup(3, 'Frozen');
    const list = await groupOrder();
    await chooseAction(user, list, 'Frozen', 'Delete');
    await answerDeletion(user, 'Frozen');
    await vi.waitFor(() => expect(orderOf(list)).toEqual(['Fruit', 'Bread', 'Household']));
    await vi.waitFor(() => expect(screen.queryByRole('region', { name: 'Product group “Frozen”' })).toBeNull());
    await expectFocusOnPage();
    const other = state.groups.find(({ id }) => id === 4)!;
    await chooseAction(user, list, 'Household', 'Activate');
    await vi.waitFor(() => expect(within(row(list, 'Household')).queryByText('Inactive')).toBeNull());
    await vi.waitFor(() => expect(within(list).getByRole('button', { name: 'Actions for Household' })).toBeEnabled());
    other.products = 1;
    await chooseAction(user, list, 'Household', 'Delete');
    await answerDeletion(user, 'Household');
    const deactivate = within(await alertOf(GROUP_IN_USE)).getByRole('button', { name: 'Deactivate' });
    await vi.waitFor(() => expectReady(deactivate));
    await user.click(deactivate);
    await vi.waitFor(() => expect(other.active).toBe(false));
    await vi.waitFor(() => expect(screen.queryByText(GROUP_IN_USE)).toBeNull());
    await expectFocusOnPage();
  });

  it('W10.2: a group that does not exist says so', async () => {
    await renderPage('/stores?group=999');
    expect(await screen.findByText('This product group no longer exists.')).toBeInTheDocument();
  });
});

describe('the default order of the product groups (W10.3)', () => {
  it('W10.3: number, name, description, products and inactive of every group; the default order is shown first', async () => {
    const { server } = await renderPage();
    const list = await groupOrder();
    expect(source()).toHaveDisplayValue('Default order');
    expect(orderOf(list)).toEqual(['Fruit', 'Bread', 'Frozen', 'Household']);
    expect(plain(row(list, 'Fruit').textContent)).toMatch(/1.*Fruit.*At the entrance.*Products: 21/);
    expect(within(row(list, 'Household')).getByText('Inactive')).toBeInTheDocument();
    expect(screen.queryByText('Not placed yet')).toBeNull();
    expect(screen.queryByRole('button', { name: 'Back to the default order' })).toBeNull();
    expect(lastQuery(server, GROUP_ORDER_PATH)).toEqual({});
  });

  it('W10.3, Q-UX-1: keyboard only – pick up, move, put down: the order of all is sent, the focus stays', async () => {
    const { user, server } = await renderPage();
    screen.getByRole('button', { name: 'Move “Frozen”' }).focus();
    await user.keyboard(' {ArrowUp}{ArrowUp} ');
    await vi.waitFor(() => expect(server.requestsTo('PUT', GROUP_ORDER_PATH)).toHaveLength(1));
    expect(await sent(server.requestsTo('PUT', GROUP_ORDER_PATH)[0])).toEqual({ productGroups: [
      { id: 3, version: 0 }, { id: 1, version: 0 }, { id: 2, version: 0 }, { id: 4, version: 0 }] });
    await readyToMove('Move “Frozen” down');
    expect(orderOf(await groupOrder())).toEqual(['Frozen', 'Fruit', 'Bread', 'Household']);
    expect(screen.getByRole('button', { name: 'Move “Frozen”' })).toHaveFocus();
  });

  it('W10.3, W00.7: moving the group being edited keeps the input and saves it without a conflict', async () => {
    const { user, state } = await renderGroup(3, 'Frozen');
    await user.type(nameOf('Product group “Frozen”'), '!');
    await user.click(screen.getByRole('button', { name: 'Move “Frozen” up' }));
    await readyToMove('Move “Frozen” up');
    await user.click(save('Product group “Frozen”'));
    await screen.findByRole('heading', { name: 'Product group “Frozen!”' });
    expect(state.groups[2]).toMatchObject({ name: 'Frozen!', version: 2, sortOrder: 2 });
  });

  it('W10.3: a stale version and an added group (ORDER_MISMATCH) are refused; the current order is shown', async () => {
    const { user, server, state } = await renderPage();
    state.groups[1]!.version = 5;
    await user.click(screen.getByRole('button', { name: 'Move “Frozen” up' }));
    expect(await screen.findByText(CONFLICT)).toBeInTheDocument();
    await readyToMove('Move “Frozen” up');
    expect(orderOf(await groupOrder())).toEqual(['Fruit', 'Bread', 'Frozen', 'Household']);
    state.groups.push({ ...state.groups[2]!, id: 50, name: 'Drinks', sortOrder: 9 });
    await user.click(screen.getByRole('button', { name: 'Move “Frozen” up' }));
    await screen.findByRole('button', { name: 'Move “Drinks”' });
    await switchLanguage(server, user, 'Deutsch');
    expect(await screen.findByText(/^Diese Einträge wurden inzwischen von jemand anderem geändert/)).toBeInTheDocument();
  });
});

describe('the order of the product groups for a store (W10.3, FM-L-3)', () => {
  const OWN = 'This store has an order of its own.';
  const FOLLOWS = /^This store follows the default order\. Moving/;
  const reset = () => screen.queryByRole('button', { name: 'Back to the default order' });

  it('W10.3: a store with an own order shows it; groups not placed yet follow, marked, and are sent without version',
    async () => {
      const { user, server } = await renderPage();
      const list = await chooseSource(user, 'ALDI');
      expect(orderOf(list)).toEqual(['Frozen', 'Fruit', 'Bread', 'Household']);
      expect(await screen.findByText(OWN)).toBeInTheDocument();
      expect(within(row(list, 'Household')).getByText('Not placed yet')).toBeInTheDocument();
      expect(within(list).getAllByText('Not placed yet')).toHaveLength(1);
      await user.click(screen.getByRole('button', { name: 'Move “Household” up' }));
      await vi.waitFor(() => expect(server.requestsTo('PUT', GROUP_ORDER_PATH)).toHaveLength(1));
      const [request] = server.requestsTo('PUT', GROUP_ORDER_PATH);
      expect(new URL(request!.url).searchParams.get('storeId')).toBe('1');
      expect(await sent(request)).toEqual({ productGroups: [
        { id: 3, version: 0 }, { id: 1, version: 0 }, { id: 4 }, { id: 2, version: 0 }] });
      await readyToMove('Move “Household” up');
      expect(screen.queryByText('Not placed yet')).toBeNull();
      expect(screen.getByRole('button', { name: 'Move “Household” up' })).toHaveFocus();
    });

  it('W10.3: a store without one follows the default order until a group is moved; the default order stays', async () => {
    const { user, state } = await renderPage();
    const list = await chooseSource(user, 'REWE');
    expect(await screen.findByText(FOLLOWS)).toBeInTheDocument();
    expect(reset()).toBeNull();
    expect(screen.queryByText('Not placed yet')).toBeNull();
    await user.click(within(list).getByRole('button', { name: 'Move “Bread” up' }));
    expect(await screen.findByText(OWN)).toBeInTheDocument();
    expect(reset()).toBeInTheDocument();
    expect(state.orders[2]?.map(({ id }) => id)).toEqual([2, 1, 3, 4]);
    expect(state.groups.map(({ version }) => version)).toEqual([0, 0, 0, 0]);
    await user.selectOptions(source(), 'Default order');
    expect(orderOf(await groupOrder())).toEqual(['Fruit', 'Bread', 'Frozen', 'Household']);
  });

  it('W10.3: "back to the default order" asks first, then deletes the own order; the focus stays on the page', async () => {
    const held = holdAnswers('DELETE', GROUP_ORDER_PATH);
    const { user, server, state } = await renderPage('/stores', { before: held.before });
    await chooseSource(user, 'ALDI');
    await screen.findByText(OWN);
    await user.click(reset()!);
    let question = await screen.findByRole('alertdialog', { name: 'Back to the default order?' });
    expect(question).toHaveTextContent('ALDI');
    await user.click(within(question).getByRole('button', { name: 'Cancel' }));
    await settle();
    expect(state.orders[1]).toBeDefined();
    await user.click(reset()!);
    question = await screen.findByRole('alertdialog', { name: 'Back to the default order?' });
    await user.click(within(question).getByRole('button', { name: 'Back to the default order' }));
    await vi.waitFor(() => expect(server.requestsTo('DELETE', GROUP_ORDER_PATH)).toHaveLength(1));
    await settle();
    expectBusyWithFocus(reset()!);
    held.open();
    expect(await screen.findByText(FOLLOWS)).toBeInTheDocument();
    expect(state.orders[1]).toBeUndefined();
    expect(new URL(server.requestsTo('DELETE', GROUP_ORDER_PATH)[0]!.url).searchParams.get('storeId')).toBe('1');
    await vi.waitFor(async () => expect(orderOf(await groupOrder('ALDI'))).toEqual(['Fruit', 'Bread', 'Frozen', 'Household']));
    expect(reset()).toBeNull();
    await expectFocusOnPage();
  });

  it('W10.3: a place someone else moved and a group added meanwhile are refused; the current order is shown', async () => {
    const { user, state } = await renderPage();
    await chooseSource(user, 'ALDI');
    state.orders[1]![0]!.version = 3;
    await user.click(screen.getByRole('button', { name: 'Move “Bread” up' }));
    expect(await screen.findByText(CONFLICT)).toBeInTheDocument();
    await readyToMove('Move “Bread” up');
    expect(orderOf(await groupOrder('ALDI'))).toEqual(['Frozen', 'Fruit', 'Bread', 'Household']);
    state.groups.push({ ...state.groups[2]!, id: 50, name: 'Drinks', sortOrder: 9 });
    await user.click(screen.getByRole('button', { name: 'Move “Bread” up' }));
    await screen.findByRole('button', { name: 'Move “Drinks”' });
    await readyToMove('Move “Bread” up');
    await user.click(screen.getByRole('button', { name: 'Move “Bread” up' }));
    await vi.waitFor(() => expect(state.orders[1]).toHaveLength(5));
    await vi.waitFor(() => expect(screen.queryByText(CONFLICT)).toBeNull());
  });

  it('W10.3: a late answer about one store never reaches the order of the next', async () => {
    const answers = holdAnswers('GET', GROUP_ORDER_PATH, ({ url }) => url.includes('storeId=1'));
    const { user } = await renderPage('/stores', { before: answers.before });
    await within(source()).findByRole('option', { name: 'ALDI' });
    await user.selectOptions(source(), 'ALDI');
    await chooseSource(user, 'REWE');
    await screen.findByText(FOLLOWS);
    answers.open();
    await settle();
    expect(orderOf(await groupOrder('REWE'))).toEqual(['Fruit', 'Bread', 'Frozen', 'Household']);
    expect(screen.queryByText(OWN)).toBeNull();
    expect(screen.queryByText('Not placed yet')).toBeNull();
  });

  it('W10.3: an order saved after the user chose another source changes nothing there', async () => {
    const answers = holdAnswers('PUT', GROUP_ORDER_PATH);
    const { user, state } = await renderPage('/stores', { before: answers.before });
    await chooseSource(user, 'REWE');
    await user.click(screen.getByRole('button', { name: 'Move “Bread” up' }));
    await user.selectOptions(source(), 'Default order');
    const list = await groupOrder();
    answers.open();
    await vi.waitFor(() => expect(state.orders[2]).toHaveLength(4));
    await readyToMove('Move “Bread” up');
    expect(orderOf(list)).toEqual(['Fruit', 'Bread', 'Frozen', 'Household']);
  });

  it('W10.3, FM-L-3: a store that follows the default order shows the one saved while it was being chosen', async () => {
    const answers = holdAnswers('PUT', GROUP_ORDER_PATH);
    const { user, state } = await renderPage('/stores', { before: answers.before });
    await user.click(screen.getByRole('button', { name: 'Move “Frozen” up' }));
    const list = await chooseSource(user, 'REWE');
    expect(orderOf(list)).toEqual(['Fruit', 'Bread', 'Frozen', 'Household']); // the server has not saved it yet
    answers.open();
    await vi.waitFor(() => expect(orderOf(list)).toEqual(['Fruit', 'Frozen', 'Bread', 'Household']));
    await readyToMove('Move “Household” up');
    await user.click(screen.getByRole('button', { name: 'Move “Household” up' }));
    await vi.waitFor(() => expect(state.orders[2]?.map(({ id }) => id)).toEqual([1, 3, 4, 2]));
  });

  it('W10.3: back at the default order while it is still being saved, it is shown as saved and can be moved', async () => {
    const answers = holdAnswers('PUT', GROUP_ORDER_PATH);
    const { user, state } = await renderPage('/stores', { before: answers.before });
    await user.click(screen.getByRole('button', { name: 'Move “Frozen” up' }));
    await chooseSource(user, 'REWE');
    await user.selectOptions(source(), 'Default order');
    const list = await groupOrder();
    answers.open();
    await vi.waitFor(() => expect(orderOf(list)).toEqual(['Fruit', 'Frozen', 'Bread', 'Household']));
    await readyToMove('Move “Household” up');
    await user.click(screen.getByRole('button', { name: 'Move “Household” up' }));
    await vi.waitFor(() => expect(state.groups.map(({ sortOrder }) => sortOrder)).toEqual([1, 4, 2, 3]));
    expect(screen.queryByText(CONFLICT)).toBeNull();
  });

  /** The server does what it was asked, but its answer is lost, once; `hold` delays the doing. */
  function loseAnswer(path: string, hold: Promise<void> = Promise.resolve(), method = 'PUT') {
    let lost = false;
    return (server: FakeServer) => {
      const answer = server.handlerFor(method, path);
      server.on(method, path, async (request) => {
        if (lost) {
          return answer(request);
        }
        lost = true;
        await hold;
        await answer(request);
        throw new TypeError('connection reset');
      });
    };
  }
  const UNREACHABLE = 'The server cannot be reached.';

  it('W10.3: a lost answer to a move in the order of a store: it is shown as saved, and the next move works', async () => {
    const { user, state } = await renderPage('/stores', { before: loseAnswer(GROUP_ORDER_PATH) });
    const list = await chooseSource(user, 'REWE');
    await readyToMove('Move “Bread” up');
    await user.click(screen.getByRole('button', { name: 'Move “Bread” up' }));
    expect(await screen.findByText(UNREACHABLE)).toBeInTheDocument();
    await vi.waitFor(() => expect(orderOf(list)).toEqual(['Bread', 'Fruit', 'Frozen', 'Household']));
    expect(await screen.findByText(OWN)).toBeInTheDocument();
    await expectFocusOnPage();
    await readyToMove('Move “Frozen” up');
    await user.click(screen.getByRole('button', { name: 'Move “Frozen” up' }));
    await vi.waitFor(() => expect(state.orders[2]?.map(({ id }) => id)).toEqual([2, 3, 1, 4]));
    expect(screen.queryByText(CONFLICT)).toBeNull();
  });

  it('W10.3, FM-L-3: the default order whose answer is lost after a store was chosen is shown there as saved', async () => {
    let lose: () => void = () => undefined;
    const { user } = await renderPage('/stores', { before: loseAnswer(GROUP_ORDER_PATH, new Promise((resolve) => {
      lose = resolve;
    })) });
    await user.click(screen.getByRole('button', { name: 'Move “Frozen” up' }));
    const list = await chooseSource(user, 'REWE');
    expect(orderOf(list)).toEqual(['Fruit', 'Bread', 'Frozen', 'Household']); // the server has not saved it yet
    lose();
    expect(await screen.findByText(UNREACHABLE)).toBeInTheDocument();
    await vi.waitFor(() => expect(orderOf(list)).toEqual(['Fruit', 'Frozen', 'Bread', 'Household']));
  });

  it('W10.1, W10.3: a lost answer to the order of the stores: the stores and the choice of an order are read again',
    async () => {
      const { user } = await renderPage('/stores', { before: loseAnswer(`${STORES_PATH}/order`) });
      await user.click(part('Stores').getByRole('button', { name: 'Change order' }));
      await user.click(await screen.findByRole('button', { name: 'Move “REWE” up' }));
      expect(await screen.findByText(UNREACHABLE)).toBeInTheDocument();
      await vi.waitFor(() => expect(orderOf(screen.getByRole('list', { name: 'Stores in their order' })).slice(0, 2))
        .toEqual(['REWE', 'ALDI']));
      await vi.waitFor(() => expect(within(source()).getAllByRole('option').slice(1, 3).map((option) =>
        option.textContent?.trim())).toEqual(['REWE', 'ALDI']));
    });

  it('W10.3: a lost answer to "back to the default order": the store is shown without an order of its own', async () => {
    const { user } = await renderPage('/stores', { before: loseAnswer(GROUP_ORDER_PATH, undefined, 'DELETE') });
    const list = await chooseSource(user, 'ALDI');
    await screen.findByText(OWN);
    await user.click(reset()!);
    const question = await screen.findByRole('alertdialog', { name: 'Back to the default order?' });
    await user.click(within(question).getByRole('button', { name: /default order/ }));
    expect(await screen.findByText(UNREACHABLE)).toBeInTheDocument();
    expect(await screen.findByText(FOLLOWS)).toBeInTheDocument();
    expect(orderOf(list)).toEqual(['Fruit', 'Bread', 'Frozen', 'Household']);
    await expectFocusOnPage();
  });

  it('W10.1: a lost answer to deactivating and to deleting: list and panel show what was done', async () => {
    reportRejectionsToWindow();
    const { user, server, state } = await renderStore(3, 'Market', { before: (fake) => {
      loseAnswer(`${STORES_PATH}/3`)(fake);
      loseAnswer(`${STORES_PATH}/3`, undefined, 'DELETE')(fake);
    } });
    const lists = () => server.requestsTo('GET', STORES_PATH).filter(({ url }) => !url.includes('size=500')).length;
    let before = lists();
    await chooseAction(user, table(), 'Market', 'Deactivate');
    expect(await screen.findByText(UNREACHABLE)).toBeInTheDocument();
    await vi.waitFor(() => expect(panel('Store “Market”').getByRole('checkbox', { name: 'Active' })).not.toBeChecked());
    await expectFocusOnPage();
    await settle();
    expect(lists()).toBe(before + 1);
    before = lists();
    await chooseAction(user, table(), 'Market', 'Delete');
    await answerDeletion(user, 'Market');
    await vi.waitFor(() => expect(state.stores.some(({ id }) => id === 3)).toBe(false));
    await vi.waitFor(() => expect(names()).not.toContain('Market'));
    await expectFocusOnPage();
    await settle();
    expect(lists()).toBe(before + 2); // and once more when the panel finds its record gone, not again and again
  });

  it('W10.3: while the server stays away the order is asked for once more, not again and again', async () => {
    let away = false;
    const { user, server } = await renderPage('/stores', { before: (fake) => {
      for (const method of ['GET', 'PUT']) {
        const answer = fake.handlerFor(method, GROUP_ORDER_PATH);
        fake.on(method, GROUP_ORDER_PATH, (request) => (away ? Promise.reject(new TypeError('offline')) : answer(request)));
      }
    } });
    const list = await groupOrder();
    const before = server.requestsTo('GET', GROUP_ORDER_PATH).length;
    away = true;
    await user.click(screen.getByRole('button', { name: 'Move “Bread” up' }));
    expect(await screen.findByText(UNREACHABLE)).toBeInTheDocument();
    await vi.waitFor(() => expect(server.requestsTo('GET', GROUP_ORDER_PATH)).toHaveLength(before + 1));
    await settle();
    expect(server.requestsTo('GET', GROUP_ORDER_PATH)).toHaveLength(before + 1);
    expect(screen.getAllByText(UNREACHABLE)).toHaveLength(1);
    expect(orderOf(list)).toEqual(['Fruit', 'Bread', 'Frozen', 'Household']);
    await expectFocusOnPage();
  });

  it('W10.3: of two readings of one order the later one counts, whichever is answered last', async () => {
    let held = false;
    let early: Response | undefined;
    let open: () => void = () => undefined;
    const gate = new Promise<void>((resolve) => {
      open = resolve;
    });
    const { user, state } = await renderPage('/stores', { before: (server) => {
      const answer = server.handlerFor('GET', GROUP_ORDER_PATH);
      server.on('GET', GROUP_ORDER_PATH, async (request) => {
        const response = await answer(request); // what the server knew when it was asked
        if (held && early === undefined) {
          early = response;
          await gate;
        }
        return response;
      });
    } });
    await chooseSource(user, 'ALDI');
    await screen.findByText(OWN);
    held = true;
    await user.click(screen.getByRole('button', { name: 'New product group' })); // each creation reads the order again
    const create = async (name: string) => {
      const dialog = within(await screen.findByRole('dialog', { name: 'New product group' }));
      await user.type(dialog.getByRole('textbox', { name: 'Name' }), name);
      await user.click(dialog.getByRole('button', { name: 'Create' }));
      await screen.findByRole('heading', { name: `Product group “${name}”` });
    };
    await create('Drinks');
    await vi.waitFor(() => expect(early).toBeDefined());
    delete state.orders[1]; // someone else resets the order before the second reading
    await user.click(screen.getByRole('button', { name: 'New product group' }));
    await create('Sweets');
    expect(await screen.findByText(FOLLOWS)).toBeInTheDocument();
    open();
    await settle();
    expect(screen.queryByText(OWN)).toBeNull();
  });

  it('W10.3: a store deleted meanwhile says so and leads back to the default order, in the user\'s language', async () => {
    const { user, server, state } = await renderPage();
    await within(source()).findByRole('option', { name: 'Market' });
    state.stores.splice(2, 1);
    await user.selectOptions(source(), 'Market');
    expect(await screen.findByText(/^The store “Market” no longer exists/)).toBeInTheDocument();
    await groupOrder();
    expect(source()).toHaveDisplayValue('Default order');
    await vi.waitFor(() => expect(within(source()).queryByRole('option', { name: 'Market' })).toBeNull());
    await vi.waitFor(() => expect(names()).not.toContain('Market')); // the stores beside it, too
    await expectFocusOnPage();
    await switchLanguage(server, user, 'Deutsch');
    expect(await screen.findByText(/^Die Einkaufsstätte „Market“ gibt es nicht mehr/)).toBeInTheDocument();
  });

  it('W10.3: deleting the store on the page whose order is shown leads back to the default order', async () => {
    const { user } = await renderPage();
    await chooseSource(user, 'Market');
    await chooseAction(user, table(), 'Market', 'Delete');
    await answerDeletion(user, 'Market');
    await groupOrder();
    expect(source()).toHaveDisplayValue('Default order');
  });

  it('W10.3, W00.7: the choice says when the stores cannot be loaded; "try again" leads to it', async () => {
    let fails = true;
    const { user } = await renderPage('/stores', { before: (server: FakeServer) => {
      const answer = server.handlerFor('GET', STORES_PATH);
      server.on('GET', STORES_PATH, (request) => (fails && request.url.includes('size=500')
        ? Promise.reject(new TypeError('offline')) : answer(request)));
    } });
    expect(await screen.findByText('The stores to choose from could not be loaded.')).toBeInTheDocument();
    fails = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    await vi.waitFor(() => expect(source()).toHaveFocus());
    expect(within(source()).getByRole('option', { name: 'REWE' })).toBeInTheDocument();
  });

  it('W10.3, Q-SEC-7: a reader sees every order and can change none', async () => {
    const { user } = await renderPage('/stores?group=1', { permissions: READER });
    expect(screen.getByText(/Changing them needs the permission “Edit master data”/)).toBeInTheDocument();
    await screen.findByRole('heading', { name: 'Product group “Fruit”' });
    expect(panel('Product group “Fruit”').getAllByRole('definition').map((entry) => entry.textContent))
      .toEqual(['Fruit', 'At the entrance', 'Yes']);
    expect(screen.getByText('Choose a store to see its details.')).toBeInTheDocument();
    const list = await chooseSource(user, 'ALDI');
    expect(within(list).getAllByRole('link').map((link) => link.textContent.trim()))
      .toEqual(['Frozen', 'Fruit', 'Bread', 'Household']);
    expect(await screen.findByText(OWN)).toBeInTheDocument();
    for (const name of [/^New /, 'Change order', /^Actions for/, /^Move /, 'Save', 'Back to the default order']) {
      expect(screen.queryByRole('button', { name })).toBeNull();
    }
    await chooseSource(user, 'REWE');
    expect(await screen.findByText('This store follows the default order.')).toBeInTheDocument();
  });
});

describe('the page (W10, W00.2)', () => {
  const groupsHeading = () => screen.getByRole('heading', { level: 2, name: 'Product groups' });
  const link = (name: string) => screen.getByRole('link', { name });

  /** Where the heading of the groups stands, as jsdom has no layout; returns the scrolling. */
  function placeHeading(top: () => number) {
    const scroll = vi.fn();
    const heading = groupsHeading();
    heading.scrollIntoView = scroll;
    vi.spyOn(heading, 'getBoundingClientRect').mockImplementation(() => ({ top: top() }) as DOMRect);
    return scroll;
  }

  it('W00.2, Q-UX-1: "product groups" in the navigation leads to them, again and again; the heading has the focus',
    async () => {
      const { user, router } = await renderPage();
      const scroll = placeHeading(() => 3000);
      for (const times of [1, 2]) { // the second time the address is the same
        await user.click(link('Product groups'));
        await vi.waitFor(() => expect(scroll).toHaveBeenCalledTimes(times));
        expect(groupsHeading()).toHaveFocus();
        expect(router.currentRoute.value).toMatchObject({ name: 'stores', hash: '#product-groups' });
      }
    });

  it('W00.2: the page does not move when the groups are in view', async () => {
    const { user } = await renderPage();
    const scroll = placeHeading(() => 120);
    await user.click(link('Product groups'));
    await vi.waitFor(() => expect(groupsHeading()).toHaveFocus());
    expect(scroll).not.toHaveBeenCalled();
  });

  it('W00.1, W00.2: navigation, breadcrumb and document title say where the user went', async () => {
    const { user } = await renderPage();
    const breadcrumb = () => plain(screen.getByRole('navigation', { name: 'Path' }).textContent);
    const expectPart = async (part: string, other: string) => {
      await vi.waitFor(() => expect(breadcrumb()).toContain(part));
      expect(link(part)).toHaveAttribute('aria-current', 'page');
      expect(link(part)).toHaveClass('app-nav__link--active');
      expect(link(other)).not.toHaveAttribute('aria-current');
      expect(link(other)).not.toHaveClass('app-nav__link--active');
      expect(document.title).toContain(part);
    };
    await expectPart('Stores', 'Product groups');
    await user.click(link('Product groups'));
    await expectPart('Product groups', 'Stores');
    await user.click(link('REWE'));
    await expectPart('Stores', 'Product groups');
    await user.click(link('Fruit'));
    await expectPart('Product groups', 'Stores');
  });

  it('W10, W00.7: an address with a record of each list shows the store and keeps the part of the page', async () => {
    const { router } = await renderPage('/stores?store=2&group=3#product-groups');
    await screen.findByRole('heading', { name: 'Store “REWE”' });
    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/stores?store=2#product-groups'));
    expect(screen.queryByRole('heading', { name: /^Product group “/ })).toBeNull();
    expect(screen.getAllByRole('button', { name: 'Save' })).toHaveLength(1);
  });

  it('W00.2: opened by its address, the page waits for the stores above before it shows the groups', async () => {
    const answers = holdAnswers('GET', STORES_PATH, ({ url }) => !url.includes('size=500')); // the table, not the choice
    const app = await renderApp('/product-groups', { user: withPermissions(...WRITER), before: (server) => {
      installStoresServer(server, household());
      answers.before(server);
    } });
    await screen.findByRole('link', { name: 'Fruit' });
    const scroll = placeHeading(() => 3000);
    await settle();
    expect(scroll).not.toHaveBeenCalled();
    expect(groupsHeading()).toHaveFocus();
    answers.open();
    await vi.waitFor(() => expect(scroll).toHaveBeenCalledTimes(1));
    expect(app.router.currentRoute.value.name).toBe('stores');
  });

  it('W10, W00.7: one record of the page is chosen; leaving a dirty form for the other list asks once', async () => {
    const { user, router } = await renderStore(3, 'Market');
    await user.type(nameOf('Store “Market”'), 'x');
    await user.click(screen.getByRole('link', { name: 'Fruit' }));
    const question = await screen.findByRole('alertdialog', { name: 'Discard changes?' });
    await user.click(within(question).getByRole('button', { name: 'Discard changes' }));
    const heading = await screen.findByRole('heading', { name: 'Product group “Fruit”' });
    await vi.waitFor(() => expect(heading).toHaveFocus());
    expect(router.currentRoute.value.query).toEqual({ group: '1' });
  });

  it.each(['/stores', '/product-groups'])(
    'W10, W00.2: without the permission to read, %s shows "no access" and nothing is requested', async (path) => {
      const { server } = await renderApp(path, { user: testUser({ permissions: ['STOCK_READ'] }),
        before: (fake) => void installStoresServer(fake, household()) });
      expect(await titleShown(/access/i)).toBeInTheDocument();
      expect(server.requestsTo('GET', STORES_PATH)).toHaveLength(0);
      expect(server.requestsTo('GET', GROUP_ORDER_PATH)).toHaveLength(0);
    });
});
