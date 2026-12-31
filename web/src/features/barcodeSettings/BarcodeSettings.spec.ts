import { screen, waitFor, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { Permission, ProviderTestResponse } from '@/api';
import {
  household, installServicesServer, SERVICES_ORDER_PATH, SERVICES_PATH, type ServicesState,
} from '@/test/barcodeSettings/servicesServer';
import { renderApp, settle, type AppOptions } from '@/test/app';
import { onPage, pageHas } from '@/test/events';
import { problemResponse, withPermissions, type FakeServer } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import { invalid, problem } from '@/test/masterData/masterDataServer';
import {
  answerDeletion, chooseAction, expectReady, holdAnswers, openMenu, plain, replace, sent, type User,
} from '@/test/pageActions';
import { simulateKeys } from '@/test/products/scannerKeys';

const keys = simulateKeys();

const PATH = '/settings/barcode';
const ADMINISTRATOR: Permission[] = ['SETTINGS_ADMIN'];
const OWN_PATH = `${SERVICES_PATH}/3`;
const BARCODE = '4006381333931';
const HIDDEN_NOTE = 'The key and header values are shown as ***, except values of fewer than 4 characters.';

interface PageOptions extends AppOptions {
  state?: ServicesState;
  service?: { id: number; name: string };
}

async function renderPage({ state = household(), service, ...options }: PageOptions = {}) {
  const app = await renderApp(service === undefined ? PATH : `${PATH}?service=${service.id}`, {
    ...options, user: options.user ?? withPermissions(...ADMINISTRATOR),
    before: (server) => {
      installServicesServer(server, state);
      options.before?.(server);
    },
  });
  await onPage(() => screen.queryByRole('link', { name: 'Open Food Facts' }));
  if (service !== undefined) {
    await onPage(() => screen.queryByRole('heading', { name: `Service “${service.name}”` }));
  }
  return { ...app, state, user: userEvent.setup({ delay: null }) };
}

const OWN = { id: 3, name: 'Village shop' };
const list = () => screen.getByRole('list', { name: 'Services in the order they are asked' });
const names = () => within(list()).getAllByRole('link').map((link) => plain(link.textContent));
const row = (name: string) => within(list()).getByRole('link', { name }).closest('li') as HTMLElement;
const panel = (name = OWN.name) => within(screen.getByRole('region', { name: `Service “${name}”` }));
const save = (user: User, name?: string) => user.click(panel(name).getByRole('button', { name: 'Save' }));
const header = (number: number) => within(screen.getByRole('group', { name: `Request header ${number}` }));
const path = (number: number) => within(screen.getByRole('group', { name: `Path ${number}` }));
const key = () => within(screen.getByRole('group', { name: 'Key' }));
const headerValue = (number: number) => within(header(number).getByRole('group', { name: 'Header value' }));
const lastSent = (server: FakeServer, method = 'PUT', to = OWN_PATH) =>
  sent(server.requestsTo(method, to).at(-1)) as Promise<Record<string, unknown>>;
const sentTo = (server: FakeServer, method: string, to: string, count = 1) =>
  waitFor(() => expect(server.requestsTo(method, to)).toHaveLength(count));

/** Every value of an input and every text on the page, for "nothing of it is left". */
const everythingOnPage = () => [document.documentElement.outerHTML,
  ...[...document.querySelectorAll('input, textarea')].map((field) => (field as HTMLInputElement).value)].join('\n');

async function openTest(user: User, name: string) {
  await chooseAction(user, row(name), name, 'Test with barcode');
  return within(await onPage(() => screen.queryByRole('dialog', { name: `Test “${name}” with a barcode` })));
}

async function openCreateDialog(user: User) {
  await user.click(screen.getByRole('button', { name: 'Add service' }));
  return within(await onPage(() => screen.queryByRole('dialog', { name: 'Add service' })));
}

describe('barcode services (W23.3)', () => {
  it('W23.1, W23.3: the tab shows the services in their order with kind, need and state', async () => {
    await renderPage();
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Barcode lookup');
    expect(screen.getByRole('link', { name: 'Barcode lookup', current: 'page' })).toBeVisible();
    expect(names()).toEqual(['Open Food Facts', 'Open Beauty Facts', 'Village shop']);
    expect(row('Open Food Facts')).toHaveTextContent('Shipped service · no key needed');
    expect(within(row('Open Food Facts')).queryByText('inactive')).toBeNull();
    expect(within(row('Open Beauty Facts')).getByText('inactive')).toBeVisible();
    expect(row('Village shop')).toHaveTextContent('Own service · key stored · request headers: 2');
  });

  it('W23.3, Q-SEC-7: without the permission there is no tab and no request', async () => {
    const { server } = await renderApp(PATH, { user: withPermissions('MASTERDATA_WRITE'),
      before: (fake) => installServicesServer(fake, household()) });
    expect(screen.queryByRole('link', { name: 'Barcode lookup' })).toBeNull();
    expect(screen.queryByRole('button', { name: 'Add service' })).toBeNull();
    expect(server.requestsTo('GET', SERVICES_PATH)).toHaveLength(0);
  });

  it('W23.3: deactivating and activating keep every other setting and send no credential', async () => {
    const { server, state, user } = await renderPage();
    await chooseAction(user, row(OWN.name), OWN.name, 'Deactivate');
    await within(row(OWN.name)).findByText('inactive');
    expect(await lastSent(server)).toEqual({ name: OWN.name, active: false, timeoutSeconds: 5, version: 7,
      address: 'https://api.example.org/items/{barcode}?key={key}',
      headers: [{ name: 'X-Token' }, { name: 'Accept-Language' }],
      paths: [{ lookupField: 'NAME', path: '$.name' }, { lookupField: 'BRAND', path: '$.brand' }] });
    expect(state.services[2]).toMatchObject({ active: false, key: { value: 'stored-key' },
      headers: [{ value: 'stored-token' }, { value: 'de' }] });

    await chooseAction(user, row('Open Beauty Facts'), 'Open Beauty Facts', 'Activate');
    await waitFor(() => expect(within(row('Open Beauty Facts')).queryByText('inactive')).toBeNull());
    expect(await lastSent(server, 'PUT', `${SERVICES_PATH}/2`)).toEqual({ name: 'Open Beauty Facts', active: true,
      timeoutSeconds: 3, contact: 'me@example.org', version: 2 });
  });

  it('W23.3, FM-BC-4: the page says that no service is active, as long as that is so', async () => {
    const { user } = await renderPage();
    const NONE = /^No service is active at the moment: the lookup finds only products GrocMan already knows/;
    await chooseAction(user, row(OWN.name), OWN.name, 'Deactivate');
    await within(row(OWN.name)).findByText('inactive');
    expect(screen.queryByText(NONE)).toBeNull();
    await chooseAction(user, row('Open Food Facts'), 'Open Food Facts', 'Deactivate');
    expect(await screen.findByText(NONE)).toBeVisible();
    await waitFor(() => expect(within(row('Open Food Facts')).getByRole('button', { name: /^Actions for/ })).toBeEnabled());
    await chooseAction(user, row('Open Food Facts'), 'Open Food Facts', 'Activate');
    await waitFor(() => expect(screen.queryByText(NONE)).toBeNull());
  });

  it('W23.3, Q-UX-1: the order is changed with the keyboard and sent whole, with versions', async () => {
    const { server, user } = await renderPage();
    screen.getByRole('button', { name: 'Move “Village shop”' }).focus();
    keys.likePerson();
    await user.keyboard(' {ArrowUp}{ArrowUp} ');
    await sentTo(server, 'PUT', SERVICES_ORDER_PATH);
    expect(await lastSent(server, 'PUT', SERVICES_ORDER_PATH)).toEqual({ providers: [
      { id: 3, version: 7 }, { id: 1, version: 4 }, { id: 2, version: 2 }] });
    await waitFor(() => expect(names()).toEqual(['Village shop', 'Open Food Facts', 'Open Beauty Facts']));
    await waitFor(() => expect(screen.getByRole('button', { name: 'Move “Village shop” down' }))
      .not.toHaveAttribute('aria-disabled'));
    expect(screen.getByRole('button', { name: 'Move “Village shop”' })).toHaveFocus();
    // the next move sends the versions the first one made
    await user.keyboard(' {ArrowDown} ');
    await sentTo(server, 'PUT', SERVICES_ORDER_PATH, 2);
    expect(await lastSent(server, 'PUT', SERVICES_ORDER_PATH)).toEqual({ providers: [
      { id: 1, version: 5 }, { id: 3, version: 8 }, { id: 2, version: 3 }] });
    await waitFor(() => expect(names()).toEqual(['Open Food Facts', 'Village shop', 'Open Beauty Facts']));
  });

  it('W23.3: after a new order the open form saves with the new version and keeps its input', async () => {
    const { server, state, user } = await renderPage({ service: OWN });
    await replace(user, panel().getByRole('textbox', { name: 'Name' }), 'Corner shop');
    await user.click(screen.getByRole('button', { name: 'Move “Village shop” up' }));
    await waitFor(() => expect(names()[1]).toBe('Village shop'));
    await settle();
    await save(user);
    await screen.findByRole('heading', { name: 'Service “Corner shop”' });
    expect(await lastSent(server)).toMatchObject({ name: 'Corner shop', version: 8 });
    expect(state.services[2]).toMatchObject({ name: 'Corner shop', sortOrder: 2 });
  });

  it('W23.3: an order someone else changed meanwhile is refused, said and read again', async () => {
    const { state, user } = await renderPage();
    state.services[0]!.version = 5;
    await user.click(screen.getByRole('button', { name: 'Move “Village shop” up' }));
    await screen.findByText(/^Someone else has changed these entries in the meantime/);
    await waitFor(() => expect(names()).toEqual(['Open Food Facts', 'Open Beauty Facts', 'Village shop']));
  });

  it('D34 (b): the address of a licence that is no web address is not linked', async () => {
    await renderPage({ service: { id: 1, name: 'Open Food Facts' }, before: (server) => {
      const read = server.handlerFor('GET', `${SERVICES_PATH}/1`);
      server.on('GET', `${SERVICES_PATH}/1`, async (request) => {
        const service = await (await read(request)).json() as object;
        return Response.json({ ...service, dataLicence: { name: 'ODbL 1.0', address: 'javascript:alert(1)' } });
      });
    } });
    const shipped = panel('Open Food Facts');
    expect(shipped.getByText('ODbL 1.0')).toBeInTheDocument();
    expect(shipped.getAllByRole('link').map((link) => link.textContent)).toEqual(['CC BY-SA 3.0']);
  });

  it('W23.3, D41 (d): a shipped service shows its fixed parts as text and is never offered for deletion', async () => {
    const { server, user } = await renderPage({ service: { id: 1, name: 'Open Food Facts' } });
    const shipped = panel('Open Food Facts');
    expect(shipped.getAllByRole('textbox').map((field) => (field as HTMLInputElement).labels?.[0]?.textContent))
      .toEqual(['Time limit (seconds)', 'Contact']);
    expect(shipped.queryByText('Key')).toBeNull();
    // D34 (b)
    expect(shipped.getByRole('link', { name: 'ODbL 1.0' }))
      .toHaveAttribute('href', 'https://opendatacommons.org/licenses/odbl/1-0/');
    expect(shipped.getByRole('link', { name: 'CC BY-SA 3.0' })).toHaveAttribute('rel', 'noopener noreferrer');
    // D34 (a)
    expect(shipped.getByRole('textbox', { name: 'Contact' }))
      .toHaveAccessibleDescription(/Without an entry it is https:\/\/example\.org\/grocman\.$/);

    const menu = await openMenu(user, within(row('Open Food Facts')).getByRole('button', { name: /^Actions for/ }));
    expect(within(menu).getAllByRole('menuitem').map((entry) => plain(entry.textContent)))
      .toEqual(['Test with barcode', 'Deactivate']);
    await user.keyboard('{Escape}');

    await replace(user, shipped.getByRole('textbox', { name: 'Time limit (seconds)' }), '11');
    await save(user, 'Open Food Facts');
    expect(await shipped.findByText('The largest allowed value is 10.')).toBeVisible();
    expect(server.requestsTo('PUT', `${SERVICES_PATH}/1`)).toHaveLength(0);
    await replace(user, shipped.getByRole('textbox', { name: 'Time limit (seconds)' }), '7');
    await user.type(shipped.getByRole('textbox', { name: 'Contact' }), 'house@example.org');
    await save(user, 'Open Food Facts');
    await sentTo(server, 'PUT', `${SERVICES_PATH}/1`);
    expect(await lastSent(server, 'PUT', `${SERVICES_PATH}/1`)).toEqual({ name: 'Open Food Facts', active: true,
      timeoutSeconds: 7, contact: 'house@example.org', version: 4 });
  });

  it('W23.3: a value of a shipped service that the server calls fixed is named in the message of the form', async () => {
    const { user } = await renderPage({ service: { id: 1, name: 'Open Food Facts' }, before: (server) => {
      server.on('PUT', `${SERVICES_PATH}/1`, () => invalid({ field: 'name', code: 'PROVIDER_VALUE_FIXED' }));
    } });
    await user.type(panel('Open Food Facts').getByRole('textbox', { name: 'Contact' }), 'x');
    await save(user, 'Open Food Facts');
    expect(await panel('Open Food Facts').findByText(
      'Name: This value cannot be changed for a shipped barcode service.')).toBeVisible();
  });

  it('W23.3, W23.4: a shipped service that needs a key asks for it and sends only what changed', async () => {
    const state = household();
    state.services[0]!.requiresKey = true;
    const { server, user } = await renderPage({ state, service: { id: 1, name: 'Open Food Facts' } });
    expect(within(row('Open Food Facts')).getByText('credentials missing')).toBeVisible();
    expect(row('Open Food Facts')).toHaveTextContent('key missing');
    await user.type(panel('Open Food Facts').getByLabelText('Key'), 'user-4711');
    await save(user, 'Open Food Facts');
    await waitFor(() => expect(within(row('Open Food Facts')).queryByText('credentials missing')).toBeNull());
    expect(await lastSent(server, 'PUT', `${SERVICES_PATH}/1`)).toEqual({ name: 'Open Food Facts', active: true,
      timeoutSeconds: 3, key: 'user-4711', version: 4 });
    expect(key().getByText('Stored')).toBeVisible();
    expect(everythingOnPage()).not.toContain('user-4711');
  });

  it('W23.3: an own service is deleted after a question; its panel goes with it', async () => {
    const { server, router, user } = await renderPage({ service: OWN });
    await chooseAction(user, row(OWN.name), OWN.name, 'Delete');
    await answerDeletion(user, OWN.name);
    await waitFor(() => expect(names()).toEqual(['Open Food Facts', 'Open Beauty Facts']));
    expect(server.requestsTo('DELETE', OWN_PATH)[0]?.headers.get('If-Match')).toBe('"7"');
    expect(router.currentRoute.value.query).toEqual({});
    await settle();
    expect(document.body).not.toHaveFocus();
  });

  it('W23.3: a deletion the server refuses gives its reason and offers "Deactivate"', async () => {
    const { state, user } = await renderPage({ before: (server) => {
      server.on('DELETE', OWN_PATH, () => problem(422, 'BARCODE_PROVIDER_NOT_DELETABLE'));
    } });
    await chooseAction(user, row(OWN.name), OWN.name, 'Delete');
    await answerDeletion(user, OWN.name);
    const reason = await screen.findByText('A shipped barcode service cannot be deleted. Deactivate it instead.');
    const deactivate = within(reason.closest('[role="alert"]') as HTMLElement).getByRole('button', { name: 'Deactivate' });
    await waitFor(() => expectReady(deactivate));
    await user.click(deactivate);
    await waitFor(() => expect(state.services[2]?.active).toBe(false));
  });
});

describe('own services (W23.3, FM-BC-6)', () => {
  it('FM-BC-6: "Add service" sends name, address, headers and paths; the new one is chosen, nothing typed is left', async () => {
    const { server, router, user } = await renderPage();
    const dialog = await openCreateDialog(user);
    await user.type(dialog.getByRole('textbox', { name: 'Name' }), 'My service');
    await user.click(dialog.getByRole('textbox', { name: 'Address' }));
    await user.paste('https://api.example.com/{barcode}?k={key}');
    await user.type(dialog.getByLabelText('Key'), 'typed-key');
    await user.click(dialog.getByRole('button', { name: 'Add header' }));
    expect(header(1).getByRole('textbox', { name: 'Header name' })).toHaveFocus();
    await user.keyboard('X-Api-Key');
    await user.type(header(1).getByLabelText('Header value'), 'typed-token');
    await user.type(path(1).getByRole('textbox', { name: 'JSON path' }), '$.name');
    await user.click(dialog.getByRole('button', { name: 'Add path' }));
    // the first field without a path is proposed
    expect(path(2).getByRole('combobox', { name: 'Field' })).toHaveFocus();
    expect(path(2).getByRole('combobox', { name: 'Field' })).toHaveValue('BRAND');
    await user.selectOptions(path(2).getByRole('combobox', { name: 'Field' }), 'Energy (kcal)');
    await user.click(path(2).getByRole('textbox', { name: 'JSON path' }));
    await user.paste("$.values[?(@.id=='208')].amount");
    await user.click(dialog.getByRole('button', { name: 'Create' }));

    await screen.findByRole('heading', { name: 'Service “My service”' });
    expect(await lastSent(server, 'POST', SERVICES_PATH)).toEqual({ name: 'My service', active: true, timeoutSeconds: 3,
      address: 'https://api.example.com/{barcode}?k={key}', key: 'typed-key',
      headers: [{ name: 'X-Api-Key', value: 'typed-token' }],
      paths: [{ lookupField: 'NAME', path: '$.name' },
        { lookupField: 'ENERGY_KCAL', path: "$.values[?(@.id=='208')].amount" }] });
    expect(names().at(-1)).toBe('My service');
    expect(router.currentRoute.value.query).toEqual({ service: '100' });
    expect(everythingOnPage()).not.toMatch(/typed-(key|token)/);
    // and the next new service starts empty
    const next = await openCreateDialog(user);
    expect(next.getByLabelText('Key')).toHaveValue('');
    expect(next.queryByRole('group', { name: 'Request header 1' })).toBeNull();
  });

  it('W23.3: a new service without a key sends none', async () => {
    const { server, user } = await renderPage();
    const dialog = await openCreateDialog(user);
    await user.type(dialog.getByRole('textbox', { name: 'Name' }), 'Plain');
    await user.click(dialog.getByRole('textbox', { name: 'Address' }));
    await user.paste('http://shop.example.org/{barcode}');
    await user.type(dialog.getByLabelText('Key'), 'x');
    await user.clear(dialog.getByLabelText('Key'));
    await user.type(path(1).getByRole('textbox', { name: 'JSON path' }), '$.n');
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    await screen.findByRole('heading', { name: 'Service “Plain”' });
    expect(await lastSent(server, 'POST', SERVICES_PATH)).not.toHaveProperty('key');
  });

  it('FM-BC-6: every check of the server is said at its field', async () => {
    const { user } = await renderPage();
    const dialog = await openCreateDialog(user);
    const address = dialog.getByRole('textbox', { name: 'Address' });
    const create = () => user.click(dialog.getByRole('button', { name: 'Create' }));
    await user.type(dialog.getByRole('textbox', { name: 'Name' }), 'open food facts');
    await user.type(address, 'https://api.example.com/x');
    await user.type(dialog.getByRole('textbox', { name: 'Contact' }), 'Käse');
    await user.click(dialog.getByRole('button', { name: 'Add header' }));
    await user.type(header(1).getByRole('textbox', { name: 'Header name' }), 'Host');
    await user.type(header(1).getByLabelText('Header value'), 'ü');
    await user.click(dialog.getByRole('button', { name: 'Add header' }));
    await user.type(header(2).getByRole('textbox', { name: 'Header name' }), 'host');
    await user.type(path(1).getByRole('textbox', { name: 'JSON path' }), 'name');
    await user.click(dialog.getByRole('button', { name: 'Add path' }));
    await user.selectOptions(path(2).getByRole('combobox', { name: 'Field' }), 'Name');
    await user.type(path(2).getByRole('textbox', { name: 'JSON path' }), '$.n');

    await create();
    const name = dialog.getByRole('textbox', { name: 'Name' });
    await waitFor(() => expect(name).toHaveAccessibleDescription(/already/));
    expect(name).toHaveFocus();
    await replace(user, name, 'Mine');
    await create();
    await waitFor(() => expect(address).toHaveAccessibleDescription(/its placeholder .* is missing\.$/));
    expect(address).toHaveFocus();
    expect(dialog.getByRole('textbox', { name: 'Contact' })).toHaveAccessibleDescription(/Only letters without accents/);
    expect(header(1).getByRole('textbox', { name: 'Header name' })).toHaveAccessibleDescription(/no name of a request header/);
    expect(header(1).getByLabelText('Header value')).toHaveAccessibleDescription(/Only letters without accents/);
    expect(header(2).getByRole('textbox', { name: 'Header name' })).toHaveAccessibleDescription(/no name of a request header/);
    expect(header(2).getByLabelText('Header value')).toHaveAccessibleDescription(/required/);
    expect(path(1).getByRole('textbox', { name: 'JSON path' })).toHaveAccessibleDescription(/Enter a path such as/);
    expect(path(2).getByRole('combobox', { name: 'Field' })).toBeInvalid();

    // the messages move with their row, and the focus stays in the group
    await user.click(dialog.getByRole('button', { name: 'Remove request header 1' }));
    expect(header(1).getByRole('textbox', { name: 'Header name' })).toHaveValue('host');
    expect(header(1).getByLabelText('Header value')).toHaveAccessibleDescription(/required/);
    expect(dialog.getByRole('group', { name: 'Request headers' })).toHaveFocus();
    await user.click(dialog.getByRole('button', { name: 'Remove path 1' }));
    expect(path(1).getByRole('textbox', { name: 'JSON path' })).toHaveValue('$.n');
    expect(path(1).getByRole('textbox', { name: 'JSON path' })).toBeValid();
    expect(path(1).getByRole('combobox', { name: 'Field' })).toBeValid(); // the other path for the name is gone

    await user.clear(address);
    await user.paste('https://{barcode}.example.com/{key}');
    await create();
    await waitFor(() => expect(address).toHaveAccessibleDescription(/Enter a complete address/));
    expect(dialog.getByLabelText('Key')).toHaveAccessibleDescription(/required/);
  });

  it('FM-BC-6: a path for the name is required; the message stands at the paths and goes once there is one', async () => {
    const { server, user } = await renderPage({ service: OWN });
    await user.click(panel().getByRole('button', { name: 'Remove path 1' }));
    await save(user);
    const paths = panel().getByRole('group', { name: 'Reading the answer' });
    expect(within(paths).getByText('A path for the name is required.')).toBeVisible();
    expect(paths).toHaveFocus();
    expect(server.requestsTo('PUT', OWN_PATH)).toHaveLength(0);
    await user.selectOptions(path(1).getByRole('combobox', { name: 'Field' }), 'Name');
    await waitFor(() => expect(within(paths).queryByText('A path for the name is required.')).toBeNull());
    await save(user);
    await sentTo(server, 'PUT', OWN_PATH);
    expect(await lastSent(server)).toMatchObject({ paths: [{ lookupField: 'NAME', path: '$.brand' }] });
  });

  it('FM-BC-6: "more than once" goes with its reason, whichever of the equal rows is removed or changed', async () => {
    const { user } = await renderPage({ service: OWN });
    const repeated = /The list contains the same value more than once\./;
    const name = (number: number) => header(number).getByRole('textbox', { name: 'Header name' });
    const field = (number: number) => path(number).getByRole('combobox', { name: 'Field' });
    await replace(user, name(2), 'x-token');
    await user.selectOptions(field(2), 'Name');
    await save(user);
    await waitFor(() => expect(name(2)).toHaveAccessibleDescription(repeated));
    expect(field(2)).toHaveAccessibleDescription(repeated);
    await replace(user, name(1), 'X-Other');
    expect(name(2)).toBeValid();
    await replace(user, name(1), 'X-Token');
    expect(name(2)).toHaveAccessibleDescription(repeated);
    await user.click(panel().getByRole('button', { name: 'Remove request header 1' }));
    expect(name(1)).toHaveValue('x-token');
    expect(name(1)).toBeValid();
    await user.click(panel().getByRole('button', { name: 'Remove path 1' }));
    expect(field(1)).toBeValid();
  });

  it('FM-BC-6: no more than ten headers, and no more paths than there are fields', async () => {
    const state = household();
    state.services[2]!.headers = Array.from({ length: 9 }, (_, index) =>
      ({ name: `X-${index}`, value: 'v', readable: true }));
    const { user } = await renderPage({ state, service: OWN });
    await user.click(panel().getByRole('button', { name: 'Add header' }));
    expect(panel().queryByRole('button', { name: 'Add header' })).toBeNull();
    expect(panel().getByText('No more than 10 request headers are possible.')).toBeVisible();
    for (let count = 2; count < 15; count += 1) {
      await user.click(panel().getByRole('button', { name: 'Add path' }));
    }
    expect(path(15).getByRole('combobox', { name: 'Field' })).toHaveValue('SALT');
    expect(panel().queryByRole('button', { name: 'Add path' })).toBeNull();
  });
});

describe('credentials (W23.4, Q-SEC-9)', () => {
  it('W23.4: a stored credential is only "Stored"; saving something else keeps it', async () => {
    const { server, state, user } = await renderPage({ service: OWN });
    expect(key().getByText('Stored')).toBeVisible();
    expect(headerValue(1).getByText('Stored')).toBeVisible();
    expect(document.querySelectorAll('input[type="password"]')).toHaveLength(0);
    await user.type(panel().getByRole('textbox', { name: 'Contact' }), 'me@example.org');
    await save(user);
    await sentTo(server, 'PUT', OWN_PATH);
    const body = await lastSent(server);
    expect(body).not.toHaveProperty('key');
    expect(body.headers).toEqual([{ name: 'X-Token' }, { name: 'Accept-Language' }]);
    expect(state.services[2]).toMatchObject({ key: { value: 'stored-key' }, headers: [{ value: 'stored-token' }, {}] });
  });

  it('W23.4: "Change" replaces the key and the value of a header; nothing typed is left afterwards', async () => {
    const { server, state, user, router } = await renderPage({ service: OWN });
    await user.click(key().getByRole('button', { name: 'Change' }));
    const input = key().getByLabelText('New value for “Key”');
    expect(input).toHaveFocus();
    expect(input).toHaveAttribute('type', 'password');
    expect(input).toHaveAttribute('autocomplete', 'new-password');
    await user.keyboard('typed-key');
    await user.click(headerValue(1).getByRole('button', { name: 'Change' }));
    await user.keyboard('typed-token');
    await save(user);
    await waitFor(() => expect(key().getByText('Stored')).toBeVisible());
    const body = await lastSent(server);
    expect(body.key).toBe('typed-key');
    expect(body.headers).toEqual([{ name: 'X-Token', value: 'typed-token' }, { name: 'Accept-Language' }]);
    expect(state.services[2]).toMatchObject({ key: { value: 'typed-key' },
      headers: [{ value: 'typed-token' }, { value: 'de' }] });
    expect(document.querySelectorAll('input[type="password"]')).toHaveLength(0);
    expect(everythingOnPage()).not.toMatch(/typed-(key|token)/);
    expect(router.currentRoute.value.fullPath).not.toMatch(/typed/);
    expect(JSON.stringify([{ ...window.localStorage }, { ...window.sessionStorage }, [...server.views]])).not.toMatch(/typed/);
    // opened again, the input is empty
    await user.click(key().getByRole('button', { name: 'Change' }));
    expect(key().getByLabelText('New value for “Key”')).toHaveValue('');
  });

  it('W23.4: "Remove" deletes the key with null, a removed header deletes its value', async () => {
    const { server, state, user } = await renderPage({ service: OWN });
    const address = panel().getByRole('textbox', { name: 'Address' });
    await user.clear(address);
    await user.paste('https://api.example.org/items/{barcode}');
    await user.click(key().getByRole('button', { name: 'Remove' }));
    expect(key().getByText('Will be removed when you save.')).toBeVisible();
    expect(key().getByRole('button', { name: 'Keep the stored value' })).toHaveFocus();
    await user.click(panel().getByRole('button', { name: 'Remove request header 1' }));
    await save(user);
    await waitFor(() => expect(state.services[2]?.key).toBeUndefined());
    const body = await lastSent(server);
    expect(body.key).toBeNull();
    expect(body.headers).toEqual([{ name: 'Accept-Language' }]);
    // nothing is stored any more: a plain, empty input
    await waitFor(() => expect(screen.queryByRole('group', { name: 'Key' })).toBeNull());
    expect(panel().getByLabelText('Key')).toHaveValue('');
  });

  it('W23.4: "Keep the stored value" takes a change or a removal back', async () => {
    const { server, user } = await renderPage({ service: OWN });
    await user.click(key().getByRole('button', { name: 'Change' }));
    await user.keyboard('typed-key');
    await user.click(key().getByRole('button', { name: 'Keep the stored value' }));
    expect(key().getByRole('button', { name: 'Change' })).toHaveFocus();
    await user.click(key().getByRole('button', { name: 'Remove' }));
    await user.click(key().getByRole('button', { name: 'Keep the stored value' }));
    expect(key().getByText('Stored')).toBeVisible();
    await user.type(panel().getByRole('textbox', { name: 'Contact' }), 'x');
    await save(user);
    await sentTo(server, 'PUT', OWN_PATH);
    expect(await lastSent(server)).not.toHaveProperty('key');
  });

  it('W23.4: an opened change without a value is not sent', async () => {
    const { server, user } = await renderPage({ service: OWN });
    await user.click(key().getByRole('button', { name: 'Change' }));
    await save(user);
    expect(key().getByLabelText('New value for “Key”')).toHaveAccessibleDescription(/Please fill in this field\.$/);
    expect(key().getByLabelText('New value for “Key”')).toHaveFocus();
    expect(server.requestsTo('PUT', OWN_PATH)).toHaveLength(0);
  });

  it('W23.4: another server asks for every kept credential again, at its field', async () => {
    const { server, state, user } = await renderPage({ service: OWN });
    const address = panel().getByRole('textbox', { name: 'Address' });
    await user.clear(address);
    await user.paste('https://other.example.org/{barcode}?key={key}');
    await save(user);
    await waitFor(() => expect(key().getByRole('button', { name: 'Change' }))
      .toHaveAccessibleDescription(/The address leads to another server\. Enter this value again\.$/));
    expect(key().getByRole('button', { name: 'Change' })).toHaveFocus();
    expect(headerValue(1).getByText(/leads to another server/)).toBeVisible();
    expect(headerValue(2).getByText(/leads to another server/)).toBeVisible();
    await user.click(key().getByRole('button', { name: 'Change' }));
    await user.keyboard('new-key');
    await user.click(headerValue(1).getByRole('button', { name: 'Change' }));
    await user.keyboard('new-token');
    await user.click(panel().getByRole('button', { name: 'Remove request header 2' }));
    await save(user);
    await sentTo(server, 'PUT', OWN_PATH, 2);
    await waitFor(() => expect(state.services[2]).toMatchObject({ address: 'https://other.example.org/{barcode}?key={key}',
      key: { value: 'new-key' }, headers: [{ value: 'new-token' }] }));
  });

  it('W23.4: a renamed header needs its value again, as the server keeps values by name', async () => {
    const { state, user } = await renderPage({ service: OWN });
    await replace(user, header(1).getByRole('textbox', { name: 'Header name' }), 'X-Other');
    await save(user);
    const value = await waitFor(() => header(1).getByLabelText('Header value'));
    await waitFor(() => expect(value).toHaveAccessibleDescription(/required/));
    await user.type(value, 'fresh');
    await save(user);
    await waitFor(() => expect(state.services[2]?.headers[0]).toMatchObject({ name: 'X-Other', value: 'fresh' }));
  });

  it('W23.4: other capitals are the same header: its stored value is kept', async () => {
    const { server, state, user } = await renderPage({ service: OWN });
    await replace(user, header(1).getByRole('textbox', { name: 'Header name' }), 'x-TOKEN');
    expect(headerValue(1).getByText('Stored')).toBeVisible();
    await save(user);
    await sentTo(server, 'PUT', OWN_PATH);
    expect((await lastSent(server)).headers).toEqual([{ name: 'x-TOKEN' }, { name: 'Accept-Language' }]);
    await waitFor(() => expect(state.services[2]?.headers[0]).toMatchObject({ name: 'x-TOKEN', value: 'stored-token' }));
  });

  it('W23.4: a header that gets the name of a removed one takes over its stored value, as the page says', async () => {
    const { state, user } = await renderPage({ service: OWN });
    const headers = within(panel().getByRole('group', { name: 'Request headers' }));
    expect(headers.getByText(/A stored value belongs to the name of its header: a new name needs the value again, /))
      .toBeVisible();
    await user.click(panel().getByRole('button', { name: 'Remove request header 1' }));
    await replace(user, header(1).getByRole('textbox', { name: 'Header name' }), 'X-Token');
    expect(headerValue(1).getByText('Stored')).toBeVisible();
    await save(user);
    await waitFor(() => expect(state.services[2]?.headers).toMatchObject([{ name: 'X-Token', value: 'stored-token' }]));
  });

  it('W23.4: a key or header value of 4,096 characters is sent, a longer one is refused at its field', async () => {
    const { server, state, user } = await renderPage({ service: OWN });
    const tooLong = /At most 4,?096 characters are allowed\.$/;
    await user.click(key().getByRole('button', { name: 'Change' }));
    await user.paste('k'.repeat(4097));
    await user.click(headerValue(1).getByRole('button', { name: 'Change' }));
    await user.paste('t'.repeat(4097));
    await save(user);
    expect(key().getByLabelText('New value for “Key”')).toHaveAccessibleDescription(tooLong);
    expect(headerValue(1).getByLabelText('New value for “Header value”')).toHaveAccessibleDescription(tooLong);
    expect(server.requestsTo('PUT', OWN_PATH)).toHaveLength(0);
    await user.clear(key().getByLabelText('New value for “Key”'));
    await user.paste('k'.repeat(4096));
    await user.clear(headerValue(1).getByLabelText('New value for “Header value”'));
    await user.paste('t'.repeat(4096));
    await save(user);
    await waitFor(() => expect(state.services[2]).toMatchObject({ key: { value: 'k'.repeat(4096) },
      headers: [{ value: 't'.repeat(4096) }, {}] }));
  });

  it('W23.4, D41 (n): credentials that no longer decrypt are said so; the service can still be changed', async () => {
    const state = household();
    state.services[2]!.key!.readable = false;
    state.services[2]!.headers[0]!.readable = false;
    const { server, user } = await renderPage({ state, service: OWN });
    expect(within(row(OWN.name)).getByText('credentials missing')).toBeVisible();
    expect(row(OWN.name)).toHaveTextContent('key missing');
    expect(key().getByText(/^The stored value can no longer be read\./)).toBeVisible();
    expect(headerValue(1).getByText(/^The stored value can no longer be read\./)).toBeVisible();
    expect(headerValue(2).getByText('Stored')).toBeVisible();
    await user.click(panel().getByRole('checkbox', { name: 'Active' }));
    await save(user);
    await within(row(OWN.name)).findByText('inactive');
    expect(await lastSent(server)).not.toHaveProperty('key');
  });

  it('W23.4: a lost key the address does not need can be removed once the server asks for it', async () => {
    const state = household();
    Object.assign(state.services[2]!, { address: 'https://api.example.org/{barcode}', headers: [],
      key: { value: 'lost', readable: false } });
    const { server, user } = await renderPage({ state, service: OWN });
    expect(panel().queryByRole('button', { name: 'Remove' })).toBeNull();
    const address = panel().getByRole('textbox', { name: 'Address' });
    await user.clear(address);
    await user.paste('https://other.example.org/{barcode}');
    await save(user);
    await user.click(await panel().findByRole('button', { name: 'Remove' }));
    await save(user);
    await sentTo(server, 'PUT', OWN_PATH, 2);
    expect((await lastSent(server)).key).toBeNull();
    await waitFor(() => expect(state.services[2]?.key).toBeUndefined());
  });
});

describe('test with a barcode (W23.3, FM-BC-6)', () => {
  const FOUND: ProviderTestResponse = {
    result: 'FOUND',
    raw: { status: 200, body: '{"name":"Oat drink","token":"***","kcal":46.50}', truncated: false },
    values: [{ lookupField: 'NAME', value: 'Oat drink' }],
    suggestion: { name: 'Oat drink', contentText: '1 l', category: 'Drinks', productGroup: { id: 9, name: 'Beverages' },
      content: { amount: 1, unit: { id: 5, name: 'Litre', namePlural: 'Litres', abbreviation: 'l', decimals: 2 } },
      nutrition: { reference: { amount: 100, unit: { id: 6, name: 'Millilitre', namePlural: 'Millilitres',
        abbreviation: 'ml', decimals: 0 } }, statedReference: 'PER_100_G', energyKcal: 46.5, fat: 1.5 },
      source: { service: 'Village shop' } },
  };
  /** The lines of a part of the result: label and value. */
  const linesOf = (dialog: ReturnType<typeof within>, name: string) => {
    const lines = within(dialog.getByRole('region', { name }));
    const values = lines.getAllByRole('definition').map((value) => plain(value.textContent));
    return lines.getAllByRole('term').map((term, index) => [plain(term.textContent), values[index]]);
  };
  const start = (user: User, dialog: ReturnType<typeof within>) => user.click(dialog.getByRole('button', { name: 'Test' }));

  function answering(answer: ServicesState['answer']): ServicesState {
    return { ...household(), answer };
  }

  it('FM-BC-6: the raw answer beside the value of every path and the suggestion', async () => {
    const { server, user } = await renderPage({ state: answering(() => FOUND) });
    const dialog = await openTest(user, OWN.name);
    expect(dialog.getByRole('textbox', { name: 'Barcode' })).toHaveFocus();
    await user.keyboard(`${BARCODE}{Enter}`);
    await waitFor(() => expect(dialog.getByRole('status')).toHaveTextContent(`${BARCODE}: Found`));
    expect(await lastSent(server, 'POST', `${OWN_PATH}/test`)).toEqual({ barcode: BARCODE });
    expect(linesOf(dialog, 'Values read')).toEqual([['Name$.name', 'Oat drink'], ['Brand$.brand', 'nothing found']]);
    expect(linesOf(dialog, 'Suggestion for a new product')).toEqual([
      ['Name', 'Oat drink'], ['Content', '1 l'], ['Content as stated', '1 l'], ['Category', 'Drinks'],
      ['Product group', 'Beverages'], ['Nutrition values for', '100 ml'], ['Stated by the service', 'per 100 g'],
      ['Energy (kcal)', '46.5'], ['Fat', '1.5 g'], ['Source', 'Village shop']]);
    // readable, but as the service wrote it, and reachable with the keyboard as it scrolls in itself
    const raw = dialog.getAllByRole('region', { name: 'Raw answer' }).at(-1) as HTMLElement;
    expect(raw.textContent).toBe('{\n  "name": "Oat drink",\n  "token": "***",\n  "kcal": 46.50\n}');
    expect(raw).toHaveAttribute('tabindex', '0');
    expect(dialog.getByText(`HTTP status 200. ${HIDDEN_NOTE}`)).toBeVisible();
  });

  it.each<[string, ProviderTestResponse, string, string]>([
    ['not found', { result: 'NOT_FOUND', values: [], raw: { status: 404, body: '', truncated: false } }, 'Not found',
      'The answer is empty.'],
    ['a sister service', { result: 'OTHER_SERVICE', values: [], raw: { status: 404, body: '[]', truncated: false } },
      'Listed at a sister service', '[]'],
    ['a time-out', { result: 'FAILED', failure: 'TIMEOUT', values: [] }, 'Failed – No answer in time',
      'The service sent no answer.'],
    ['over the limit', { result: 'FAILED', failure: 'RATE_LIMITED', values: [] },
      'Failed – Too many requests, try again later', 'The service sent no answer.'],
    ['a long answer', { result: 'FAILED', failure: 'NOT_READABLE', values: [],
      raw: { status: 200, body: '<html>', truncated: true } }, 'Failed – The answer cannot be read',
    `HTTP status 200. ${HIDDEN_NOTE} The answer is very long; only its beginning is shown, as it was sent.`],
  ])('W23.3: %s is said in one sentence', async (_name, answer, outcome, raw) => {
    const { user } = await renderPage({ state: answering(() => answer) });
    const dialog = await openTest(user, 'Open Food Facts');
    await user.keyboard(`${BARCODE}{Enter}`);
    await waitFor(() => expect(dialog.getByRole('status')).toHaveTextContent(`${BARCODE}: ${outcome}`));
    expect(dialog.getByText((_text, element) => plain(element?.textContent).replaceAll(/\s+/g, ' ') === raw
      && element?.children.length === 0)).toBeVisible();
    expect(dialog.queryByRole('region', { name: 'Suggestion for a new product' })).toBeNull();
  });

  it('W23.3, FM-BC-4: a code that is not looked up is said at the field; an empty one is not sent', async () => {
    const { server, user } = await renderPage();
    const dialog = await openTest(user, OWN.name);
    const barcode = dialog.getByRole('textbox', { name: 'Barcode' });
    await start(user, dialog);
    expect(barcode).toBeInvalid();
    expect(server.requestsTo('POST', `${OWN_PATH}/test`)).toHaveLength(0);
    await user.type(barcode, '123');
    expect(barcode).toBeValid();
    await start(user, dialog);
    await waitFor(() => expect(barcode).toHaveAccessibleDescription(
      /Only EAN and UPC codes with a correct check digit can be looked up\.$/));
    await waitFor(() => expect(barcode).toHaveFocus());
  });

  it('W23.3: the wait is visible; closing the dialog ends the request', async () => {
    const held = holdAnswers('POST', `${OWN_PATH}/test`);
    const { server, user } = await renderPage({ before: held.before });
    const dialog = await openTest(user, OWN.name);
    await user.keyboard(`${BARCODE}{Enter}`);
    await waitFor(() => expect(dialog.getByRole('status')).toHaveTextContent('Asking the service …'));
    expect(dialog.getByRole('button', { name: 'Test' })).toHaveAttribute('aria-disabled', 'true');
    await sentTo(server, 'POST', `${OWN_PATH}/test`);
    await user.click(dialog.getByRole('button', { name: 'Close dialog' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    expect(server.requestsTo('POST', `${OWN_PATH}/test`)[0]?.signal.aborted).toBe(true);
    held.open();
    // the next test starts with the same barcode
    const next = await openTest(user, 'Open Food Facts');
    expect(next.getByRole('textbox', { name: 'Barcode' })).toHaveValue(BARCODE);
    expect(next.getByRole('status')).toHaveTextContent('');
  });

  it('W23.3: the test knows only saved settings and says so while the form has others', async () => {
    const { user } = await renderPage({ service: OWN });
    const UNSAVED = 'The changes you have not saved yet are not tested. Save them first.';
    await user.click(panel().getByRole('button', { name: 'Test with barcode' }));
    let dialog = within(await screen.findByRole('dialog'));
    expect(dialog.queryByText(UNSAVED)).toBeNull();
    await user.click(dialog.getByRole('button', { name: 'Close dialog' }));
    await user.type(panel().getByRole('textbox', { name: 'Contact' }), 'x');
    await user.click(panel().getByRole('button', { name: 'Test with barcode' }));
    dialog = within(await screen.findByRole('dialog'));
    expect(dialog.getByText(UNSAVED)).toBeVisible();
    await user.click(dialog.getByRole('button', { name: 'Close dialog' }));
    // the input of the form is still there, and another service has no unsaved settings
    expect(panel().getByRole('textbox', { name: 'Contact' })).toHaveValue('x');
    expect((await openTest(user, 'Open Food Facts')).queryByText(UNSAVED)).toBeNull();
  });

  it.each(['the menu of its row', 'the button of its panel'])(
    'W23.3, Q-UX-1: a service someone else deleted is said in the dialog; opened from %s, the focus goes to the list',
    async (opener) => {
      const { state, user } = await renderPage({ service: OWN });
      if (opener === 'the menu of its row') {
        await openTest(user, OWN.name);
      } else {
        await user.click(panel().getByRole('button', { name: 'Test with barcode' }));
      }
      const dialog = within(await screen.findByRole('dialog'));
      state.services.splice(2, 1);
      await user.keyboard(`${BARCODE}{Enter}`);
      expect(await dialog.findByText('This service no longer exists: someone else deleted it.')).toBeVisible();
      await waitFor(() => expect(screen.queryByRole('link', { name: OWN.name, hidden: true })).toBeNull());
      await user.click(dialog.getByRole('button', { name: 'Close dialog' }));
      await settle();
      expect(names()).toEqual(['Open Food Facts', 'Open Beauty Facts']);
      expect(screen.getByRole('group', { name: 'Services in the order they are asked' })).toHaveFocus();
    });

  it('W23.3, Q-UX-1: closed before the page has read again, the focus does not go to a control about to vanish', async () => {
    const { server, state, user } = await renderPage({ service: OWN });
    await user.click(panel().getByRole('button', { name: 'Test with barcode' }));
    const dialog = within(await screen.findByRole('dialog'));
    state.services.splice(2, 1);
    let answer = (): void => undefined;
    const held = new Promise<void>((resolve) => {
      answer = resolve;
    });
    server.on('GET', OWN_PATH, async () => {
      await held;
      return problem(404, 'NOT_FOUND');
    });
    await user.keyboard(`${BARCODE}{Enter}`);
    await dialog.findByText('This service no longer exists: someone else deleted it.');
    await user.click(dialog.getByRole('button', { name: 'Close dialog' }));
    expect(panel().getByRole('button', { name: 'Test with barcode' })).toBeEnabled(); // still there
    answer();
    expect(await screen.findByText('This service no longer exists.')).toBeVisible();
    await settle();
    expect(screen.getByRole('group', { name: 'Services in the order they are asked' })).toHaveFocus();
  });

  it('W23.3, Q-UX-1: after an ordinary test the focus returns to the control that opened it', async () => {
    const { user } = await renderPage();
    const dialog = await openTest(user, OWN.name);
    await user.click(dialog.getByRole('button', { name: 'Close dialog' }));
    await settle();
    expect(within(row(OWN.name)).getByRole('button', { name: /^Actions for/ })).toHaveFocus();
  });

  it('W23.3: the previous result goes when the next test is refused or fails', async () => {
    const { server, user } = await renderPage({ state: answering(() => FOUND) });
    const dialog = await openTest(user, OWN.name);
    const next = async (code: string) => {
      await replace(user, dialog.getByRole('textbox', { name: 'Barcode' }), code);
      await start(user, dialog);
    };
    await next(BARCODE);
    await dialog.findByRole('region', { name: 'Values read' });
    await next('123');
    await waitFor(() => expect(dialog.queryByRole('region', { name: 'Values read' })).toBeNull());
    expect(dialog.getByRole('status')).toHaveTextContent('');
    await next(BARCODE);
    await dialog.findByRole('region', { name: 'Values read' });
    server.on('POST', `${OWN_PATH}/test`, () => problemResponse(503, 'UNAVAILABLE', ''));
    await start(user, dialog);
    await waitFor(() => expect(dialog.queryByRole('region', { name: 'Values read' })).toBeNull());
  });

  it('W23.3: a deeply nested answer is shown as sent, with a word on it', async () => {
    const body = '['.repeat(9000) + ']'.repeat(9000);
    const { user } = await renderPage({ state: answering(() => ({ result: 'NOT_FOUND', values: [],
      raw: { status: 200, body, truncated: false } })) });
    const dialog = await openTest(user, OWN.name);
    await user.keyboard(`${BARCODE}{Enter}`);
    expect(await dialog.findByText(/It is nested too deeply or too long to be indented/)).toBeVisible();
    const raw = dialog.getAllByRole('region', { name: 'Raw answer' }).at(-1) as HTMLElement;
    expect(raw.textContent).toBe(body);
    expect(raw.childElementCount).toBe(9); // short parts, which the browser lays out quickly
  });

  it('W23.3: a failure of GrocMan itself is no result of the service', async () => {
    const answers = [problemResponse(503, 'UNAVAILABLE', ''), problemResponse(403, 'FORBIDDEN', 'You may not do this.')];
    const { user } = await renderPage({ before: (server) => {
      server.on('POST', `${OWN_PATH}/test`, () => answers.shift() as Response);
    } });
    const dialog = await openTest(user, OWN.name);
    await user.keyboard(`${BARCODE}{Enter}`);
    expect(await dialog.findByText('The test could not be carried out. Please try again.')).toBeVisible();
    await start(user, dialog);
    expect(await dialog.findByText('You may not do this.')).toBeVisible();
    expect(dialog.queryByRole('region', { name: 'Raw answer' })).toBeNull();
  });

  it('Q-I18N-3: the page follows a language switch', async () => {
    const { server, user } = await renderPage({ service: OWN });
    await switchLanguage(server, user, 'Deutsch');
    expect(await screen.findByRole('heading', { name: 'Dienst „Village shop“' })).toBeVisible();
    await pageHas(() => screen.queryByRole('group', { name: 'Kopfzeilen der Anfrage' }) ?? undefined);
    expect(screen.getByRole('link', { name: OWN.name }).closest('li')).toHaveTextContent('Eigener Dienst · Schlüssel gespeichert · Kopfzeilen: 2');
  });
});
