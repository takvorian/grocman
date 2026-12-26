import { fireEvent, screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import type { MeResponse, Permission } from '@/api';
import { renderApp, settle, type AppOptions } from '@/test/app';
import { onPage, pageBecomes, routeIs } from '@/test/events';
import { problemResponse, testUser, withPermissions } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import { chooseFrom, closeMenu, openMenu } from '@/test/pageActions';
import { installKeysServer, KEYS_PATH, shippedKeys, type KeysState } from '@/test/keys/keysServer';

const WRITER = withPermissions('KEYS_WRITE');

async function renderKeys(path = '/keys', options: AppOptions & { state?: KeysState; permissions?: Permission[] } = {}) {
  const state = options.state ?? shippedKeys();
  const user: MeResponse = options.user ?? (options.permissions === undefined ? WRITER
    : withPermissions(...options.permissions));
  const app = await renderApp(path, {
    ...options, user,
    before: (server) => {
      installKeysServer(server, state);
      options.before?.(server);
    },
  });
  await onPage(() => screen.queryByRole('link', { name: 'Purchase kind' }));
  return { ...app, state, user: userEvent.setup() };
}

/** Opens a key type as a user does (its name in the list) and waits for its keys. */
async function openType(user: ReturnType<typeof userEvent.setup>, name: string): Promise<void> {
  await user.click(screen.getByRole('link', { name }));
  await onPage(() => screen.queryByRole('heading', { name: `Key type “${name}”` }));
}

async function renderType(name: string, options: Parameters<typeof renderKeys>[1] = {}) {
  const app = await renderKeys('/keys', options);
  await openType(app.user, name);
  return app;
}

function keyList(): HTMLElement {
  return screen.getByRole('list', { name: /^Keys of “/ });
}

function keyNames(): string[] {
  return within(keyList()).getAllByRole('listitem')
    .map((item) => item.querySelector('.ui-color-marker')?.textContent ?? '');
}

function keyRow(name: string): HTMLElement {
  const row = within(keyList()).getAllByRole('listitem')
    .find((item) => item.querySelector('.ui-color-marker')?.textContent === name);
  if (row === undefined) {
    throw new Error(`no key ${name}`);
  }
  return row;
}

const actionsFor = (name: string) => screen.getByRole('button', { name: `Actions for ${name}` });

function chooseKeyAction(user: ReturnType<typeof userEvent.setup>, keyName: string, action: string): Promise<void> {
  return chooseFrom(user, actionsFor(keyName), action);
}

function bodyOf(request: Request | undefined): Promise<unknown> {
  return request === undefined ? Promise.resolve(undefined) : request.clone().json();
}

/** Holds the answers of `method path` until `open()` (a save under way). */
function holdAnswers(method: string, path: string): { before: AppOptions['before']; open: () => void } {
  let open: () => void = () => undefined;
  const gate = new Promise<void>((resolve) => {
    open = resolve;
  });
  return {
    open: () => open(),
    before: (server) => {
      const original = server.handlerFor(method, path);
      server.on(method, path, async (request) => {
        await gate;
        return original(request);
      });
    },
  };
}

function announcement(): string {
  return document.querySelector('[aria-live="assertive"]')?.textContent ?? '';
}

/** M1-W0 (3): an announcement is set a moment after the region was emptied (see shared/ui/announcer.ts). */
async function expectAnnounced(text: string): Promise<void> {
  await vi.waitFor(() => expect(announcement()).toBe(text));
}

describe('keys page (W22)', () => {
  it('W22.1: key types with what they are used for, the number of keys and whether a key is required', async () => {
    await renderKeys();
    expect(screen.getByRole('heading', { level: 1, name: 'Keys' })).toBeInTheDocument();
    const table = screen.getByRole('table', { name: 'Key types' });
    const rows = within(table).getAllByRole('row').slice(1).map((row) => within(row).getAllByRole('cell')
      .map((cell) => cell.textContent.trim()));
    expect(within(table).getAllByRole('rowheader').map((cell) => cell.textContent.trim()))
      .toEqual(['Purchase kind', 'Spoilage reason', 'Transfer reason', 'Tags']);
    expect(rows.map((cells) => cells.slice(0, 4))).toEqual([
      ['Purchase', '2', '0', 'No'],
      ['Spoilage', '3', '20', 'Yes'],
      ['Opening, Transfer, Split, Merge', '0', '0', 'No'],
      ['Products', '2', '3', '–'],
    ]);
    expect(screen.getByText('Choose a key type to see and edit its keys.')).toBeInTheDocument();
    expect(screen.getByText(/Each booking type has at most one key type/)).toBeInTheDocument();
  });

  it('Q-I18N-7: shipped names are user data, shown as stored whatever the language of the interface', async () => {
    const state = shippedKeys();
    state.types[1]!.name = 'Verderbgrund';
    await renderKeys('/keys', { state, user: testUser({ permissions: ['KEYS_WRITE'], language: 'de' }) });
    expect(screen.getByRole('link', { name: 'Verderbgrund' })).toBeInTheDocument();
    expect(screen.getByRole('table', { name: 'Schlüsselarten' })).toBeInTheDocument();
    expect(screen.getByRole('cell', { name: 'Verderb' })).toBeInTheDocument();
  });

  it('W22.1: choosing a key type shows it beside the list; the choice is in the address', async () => {
    const { user, router } = await renderKeys();
    await openType(user, 'Spoilage reason');
    expect(router.currentRoute.value.query).toEqual({ type: '3' });
    expect(screen.getByRole('link', { name: 'Spoilage reason' })).toHaveAttribute('aria-current', 'true');
    expect(screen.getByRole('textbox', { name: 'Name' })).toHaveValue('Spoilage reason');
    expect(screen.getByRole('checkbox', { name: 'Spoilage' })).toBeChecked();
    expect(screen.getByRole('checkbox', { name: 'A key is required when booking' })).toBeChecked();
    expect(screen.getByText('Shipped key type: it can be renamed but not deleted.')).toBeInTheDocument();
  });

  it('W22.2: the keys of the type in their order with colour marker, hex value, default, active and use count',
    async () => {
      await renderType('Spoilage reason');
      await vi.waitFor(() => expect(keyNames()).toEqual(['Expired', 'Mould', 'Dropped']));
      const expired = keyRow('Expired');
      expect(within(expired).getByText('#C0392B')).toBeInTheDocument();
      expect(within(expired).getByText('Default')).toBeInTheDocument();
      expect(within(expired).getByText('Bookings: 14')).toBeInTheDocument();
      expect(within(expired).getByText('Expired')).toHaveStyle({ backgroundColor: 'rgb(192, 57, 43)' });
      expect(within(keyRow('Dropped')).queryByText('Default')).toBeNull();
      expect(within(keyRow('Dropped')).getByText('Bookings: 0')).toBeInTheDocument();
    });

  it('W22.4: a key type for products counts products instead of bookings and has no booking types or "required"',
    async () => {
      await renderType('Tags');
      await vi.waitFor(() => expect(keyNames()).toEqual(['Organic', 'Basic supply']));
      expect(within(keyRow('Organic')).getByText('Products: 3')).toBeInTheDocument();
      expect(screen.queryByRole('group', { name: 'Booking types' })).toBeNull();
      expect(screen.queryByRole('checkbox', { name: 'A key is required when booking' })).toBeNull();
      expect(screen.getByText(/tags for products/)).toBeInTheDocument();
      // M1 brings the bulk edit of products: the count has no link yet
      expect(within(keyRow('Organic')).queryByRole('link')).toBeNull();
    });

  it('W22.3: a new key type gets only booking types without a key type; it is chosen after creating', async () => {
    const { user, server, router } = await renderKeys();
    await user.click(screen.getByRole('button', { name: 'New key type' }));
    const dialog = await screen.findByRole('dialog', { name: 'New key type' });
    const offered = within(within(dialog).getByRole('group', { name: 'Booking types' })).getAllByRole('checkbox')
      .map((box) => box.getAttribute('aria-label') ?? box.closest('label')?.textContent?.trim());
    expect(offered).toEqual(['Consumption', 'State change', 'Stocktaking', 'Store result', 'Reversal']);
    await user.type(within(dialog).getByRole('textbox', { name: 'Name' }), '  Consumption reason ');
    await user.click(within(dialog).getByRole('checkbox', { name: 'Consumption' }));
    await user.click(within(dialog).getByRole('button', { name: 'Create' }));
    await screen.findByRole('heading', { name: 'Key type “Consumption reason”' });
    expect(await bodyOf(server.requestsTo('POST', KEYS_PATH)[0])).toEqual({
      name: 'Consumption reason', usage: 'BOOKING', required: false, bookingTypes: ['CONSUME'],
    });
    expect(router.currentRoute.value.query).toEqual({ type: '100' });
    expect(screen.queryByRole('dialog', { name: 'New key type' })).toBeNull();
    expect(await screen.findByRole('link', { name: 'Consumption reason' })).toBeInTheDocument();
    expect(screen.getByText('This key type has no keys yet.')).toBeInTheDocument();
  });

  it('M1-W0 (4) W00.7: Back while a new key type is saved wins over showing it', async () => {
    const save = holdAnswers('POST', KEYS_PATH);
    const app = await renderApp('/', { user: WRITER, before: (server) => {
      installKeysServer(server, shippedKeys());
      save.before?.(server);
    } });
    await app.router.push('/keys');
    await screen.findByRole('link', { name: 'Purchase kind' });
    const user = userEvent.setup();
    await user.click(screen.getByRole('button', { name: 'New key type' }));
    const dialog = await screen.findByRole('dialog', { name: 'New key type' });
    await user.type(within(dialog).getByRole('textbox', { name: 'Name' }), 'Mood');
    await user.click(within(dialog).getByRole('button', { name: 'Create' }));
    await vi.waitFor(() => expect(app.server.requestsTo('POST', KEYS_PATH)).toHaveLength(1));
    app.router.back();
    await settle();
    expect(app.router.currentRoute.value.name).toBe('keys'); // waits for the save
    save.open();
    await routeIs(app.router, (route) => expect(route.name).toBe('home'));
    await settle();
    expect(app.router.currentRoute.value.fullPath).toBe('/');
  });

  it('M1-W0 (4) W00.7, W22.3: Back to another key type while a new one is saved keeps the page; the new one is listed',
    async () => {
      const save = holdAnswers('POST', KEYS_PATH);
      const { user, server, router } = await renderType('Purchase kind', { before: save.before });
      await openType(user, 'Tags');
      await user.click(screen.getByRole('button', { name: 'New key type' }));
      const dialog = await screen.findByRole('dialog', { name: 'New key type' });
      await user.type(within(dialog).getByRole('textbox', { name: 'Name' }), 'Mood');
      await user.click(within(dialog).getByRole('button', { name: 'Create' }));
      await vi.waitFor(() => expect(server.requestsTo('POST', KEYS_PATH)).toHaveLength(1));
      router.back();
      await settle();
      save.open();
      await screen.findByRole('heading', { name: 'Key type “Purchase kind”' });
      expect(await screen.findByRole('link', { name: 'Mood' })).toBeInTheDocument();
      expect(router.currentRoute.value.query).toEqual({ type: '1' });
    });

  it('M1-W0 (4) W00.7: the refresh of a keys page being left reports no failure', async () => {
    const save = holdAnswers('POST', KEYS_PATH);
    const { user, server, router, notices } = await renderKeys('/keys', { before: save.before });
    await user.click(screen.getByRole('button', { name: 'New key type' }));
    const dialog = await screen.findByRole('dialog', { name: 'New key type' });
    await user.type(within(dialog).getByRole('textbox', { name: 'Name' }), 'Mood');
    await user.click(within(dialog).getByRole('button', { name: 'Create' }));
    await vi.waitFor(() => expect(server.requestsTo('POST', KEYS_PATH)).toHaveLength(1));
    await user.click(screen.getByRole('link', { name: 'Start' }));
    let fail: () => void = () => undefined;
    server.on('GET', '/api/v1/booking-types', () => new Promise((_resolve, reject) => {
      fail = () => reject(new TypeError('offline'));
    }));
    save.open();
    await routeIs(router, (route) => expect(route.name).toBe('home'));
    await settle();
    fail();
    await settle();
    expect(router.currentRoute.value.name).toBe('home');
    expect(notices.notices).toEqual([]);
  });

  it('D18 a: when every booking type has a key type, a new one and an empty one say so', async () => {
    const state = shippedKeys();
    state.types[0]!.bookingTypes = ['PURCHASE', 'CONSUME', 'STATE_CHANGE', 'INVENTORY', 'PRODUCE', 'REVERSAL'];
    const { user } = await renderKeys('/keys', { state });
    const hint = 'Every booking type already belongs to another key type.';
    await user.click(screen.getByRole('button', { name: 'New key type' }));
    const dialog = await screen.findByRole('dialog', { name: 'New key type' });
    expect(within(dialog).getByText(hint)).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Close dialog' }));
    await openType(user, 'Transfer reason');
    expect(screen.queryByText(hint)).toBeNull();
    await openType(user, 'Spoilage reason');
    expect(screen.queryByText(hint)).toBeNull();
  });

  it('W22.3, FM-K-4: a key type for products has no booking types, also when some were chosen first', async () => {
    const { user, server } = await renderKeys();
    await user.click(screen.getByRole('button', { name: 'New key type' }));
    const dialog = await screen.findByRole('dialog', { name: 'New key type' });
    await user.type(within(dialog).getByRole('textbox', { name: 'Name' }), 'Diet');
    await user.click(within(dialog).getByRole('checkbox', { name: 'Consumption' }));
    await user.selectOptions(within(dialog).getByRole('combobox', { name: 'Used for' }), 'Products');
    await vi.waitFor(() => expect(within(dialog).queryByRole('group', { name: 'Booking types' })).toBeNull());
    await user.click(within(dialog).getByRole('button', { name: 'Create' }));
    await screen.findByRole('heading', { name: 'Key type “Diet”' });
    expect(await bodyOf(server.requestsTo('POST', KEYS_PATH)[0])).toEqual({
      name: 'Diet', usage: 'PRODUCT', required: false, bookingTypes: [],
    });
  });

  it('D18 e: a name another key type has is shown at the name field; closing with input asks first', async () => {
    const { user } = await renderKeys();
    await user.click(screen.getByRole('button', { name: 'New key type' }));
    const dialog = await screen.findByRole('dialog', { name: 'New key type' });
    const name = within(dialog).getByRole('textbox', { name: 'Name' });
    await user.type(name, 'tags');
    await user.click(within(dialog).getByRole('button', { name: 'Create' }));
    await vi.waitFor(() => expect(name).toHaveAccessibleDescription(
      'This name is already used (capitalisation and accents are ignored).'));
    expect(name).toHaveFocus();
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    const question = await screen.findByRole('alertdialog', { name: 'Discard changes?' });
    await user.click(within(question).getByRole('button', { name: 'Discard changes' }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog', { name: 'New key type' })).toBeNull());
  });

  it('W22.3, W00.7: a new key type given up after a lost answer is listed: it may have been created', async () => {
    const { user } = await renderKeys('/keys', { before: (server) => {
      const create = server.handlerFor('POST', KEYS_PATH);
      server.on('POST', KEYS_PATH, async (request) => {
        await create(request);
        throw new TypeError('connection lost');
      });
    } });
    await user.click(screen.getByRole('button', { name: 'New key type' }));
    const dialog = within(await screen.findByRole('dialog', { name: 'New key type' }));
    await user.type(dialog.getByRole('textbox', { name: 'Name' }), 'Diet');
    await user.click(dialog.getByRole('button', { name: 'Create' }));
    await dialog.findByText(/cannot be reached/);
    expect(screen.queryByRole('link', { name: 'Diet', hidden: true })).toBeNull();
    await user.click(dialog.getByRole('button', { name: 'Cancel' }));
    await user.click(await screen.findByRole('button', { name: 'Discard changes' }));
    expect(await screen.findByRole('link', { name: 'Diet' })).toBeInTheDocument();
    await settle();
    expect(document.body).not.toHaveFocus();
  });

  it('W22.1: renaming and assigning booking types sends the whole key type with its version', async () => {
    const { user, server } = await renderType('Purchase kind');
    const name = screen.getByRole('textbox', { name: 'Name' });
    await user.clear(name);
    await user.type(name, 'Kind of purchase');
    await user.click(screen.getByRole('checkbox', { name: 'Store result' }));
    await user.click(screen.getByRole('checkbox', { name: 'A key is required when booking' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await screen.findByRole('heading', { name: 'Key type “Kind of purchase”' });
    expect(await bodyOf(server.requestsTo('PUT', `${KEYS_PATH}/1`)[0])).toEqual({
      name: 'Kind of purchase', bookingTypes: ['PURCHASE', 'PRODUCE'], required: true, version: 0,
    });
    expect(await screen.findByRole('link', { name: 'Kind of purchase' })).toBeInTheDocument();
  });

  it('D18 d: "required" can be set only once the type has an active key; the server\'s refusal is shown too',
    async () => {
      const { user, state } = await renderType('Transfer reason');
      const required = screen.getByRole('checkbox', { name: 'A key is required when booking' });
      expect(required).toBeDisabled();
      expect(screen.getByText('A key type can only be required once it has an active key.')).toBeInTheDocument();
      // another user deactivated the only key meanwhile: the server refuses and says why
      await openType(user, 'Purchase kind');
      state.keys.filter((entry) => entry.keyType.id === 1).forEach((entry) => {
        entry.active = false;
      });
      await user.click(screen.getByRole('checkbox', { name: 'A key is required when booking' }));
      await user.click(screen.getByRole('button', { name: 'Save' }));
      expect(await screen.findByText(/A key type can only be required when it has an active key/))
        .toBeInTheDocument();
    });

  it('W00.7: a key type changed by someone else meanwhile is not overwritten; "reload" shows the current one',
    async () => {
      const { user, state } = await renderType('Purchase kind');
      state.types[0]!.name = 'Changed elsewhere';
      state.types[0]!.version = 4;
      await user.type(screen.getByRole('textbox', { name: 'Name' }), ' 2');
      await user.click(screen.getByRole('button', { name: 'Save' }));
      expect(await screen.findByText(/Someone else has changed this entry/)).toBeInTheDocument();
      await user.click(screen.getByRole('button', { name: 'Reload' }));
      await vi.waitFor(() => expect(screen.getByRole('textbox', { name: 'Name' })).toHaveValue('Changed elsewhere'));
    });

  it('W00.7: switching to another key type with unsaved changes asks first', async () => {
    const { user, router } = await renderType('Purchase kind');
    await user.type(screen.getByRole('textbox', { name: 'Name' }), ' 2');
    await user.click(screen.getByRole('link', { name: 'Tags' }));
    let question = await screen.findByRole('alertdialog', { name: 'Discard changes?' });
    await user.click(within(question).getByRole('button', { name: 'Keep editing' }));
    await vi.waitFor(() => expect(screen.queryByRole('alertdialog')).toBeNull());
    expect(router.currentRoute.value.query).toEqual({ type: '1' });
    expect(screen.getByRole('textbox', { name: 'Name' })).toHaveValue('Purchase kind 2');
    await user.click(screen.getByRole('link', { name: 'Tags' }));
    question = await screen.findByRole('alertdialog', { name: 'Discard changes?' });
    await user.click(within(question).getByRole('button', { name: 'Discard changes' }));
    await screen.findByRole('heading', { name: 'Key type “Tags”' });
  });

  it('W00.7: leaving while the key type is being saved waits for the answer: no question after a successful save',
    async () => {
      const save = holdAnswers('PUT', `${KEYS_PATH}/1`);
      const { user, router, server } = await renderType('Purchase kind', { before: save.before });
      await user.type(screen.getByRole('textbox', { name: 'Name' }), ' 2');
      await user.click(screen.getByRole('button', { name: 'Save' }));
      await vi.waitFor(() => expect(server.requestsTo('PUT', `${KEYS_PATH}/1`)).toHaveLength(1));
      await user.click(screen.getByRole('link', { name: 'Tags' }));
      await settle();
      expect(router.currentRoute.value.query).toEqual({ type: '1' }); // waits for the save
      save.open();
      await screen.findByRole('heading', { name: 'Key type “Tags”' });
      expect(screen.queryByRole('alertdialog')).toBeNull();
    });

  it('W00.7: leaving while a key is being saved in its dialog waits for the answer too', async () => {
    const save = holdAnswers('PUT', `${KEYS_PATH}/3/keys/32`);
    const { user, router, server } = await renderType('Spoilage reason', { before: save.before });
    await chooseKeyAction(user, 'Mould', 'Edit');
    const dialog = await screen.findByRole('dialog', { name: 'Edit key “Mould”' });
    await user.type(within(dialog).getByRole('textbox', { name: 'Name' }), 'y');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(server.requestsTo('PUT', `${KEYS_PATH}/3/keys/32`)).toHaveLength(1));
    const leaving = router.push('/');
    await settle();
    expect(router.currentRoute.value.path).toBe('/keys');
    save.open();
    await leaving;
    expect(router.currentRoute.value.path).toBe('/');
    expect(screen.queryByRole('alertdialog')).toBeNull();
  });

  it('W22.3, FM-K-2: shipped key types have no delete action; others are deleted after the question', async () => {
    const { user, server } = await renderKeys('/keys?type=8');
    await screen.findByRole('heading', { name: 'Key type “Tags”' });
    expect(screen.queryByRole('button', { name: 'Actions for Purchase kind' })).toBeNull();
    // Tags has a used key: the server refuses with its reason
    await chooseFrom(user, actionsFor('Tags'), 'Delete');
    await user.click(within(await screen.findByRole('alertdialog', { name: 'Delete “Tags”?' }))
      .getByRole('button', { name: 'Delete' }));
    expect(await screen.findByText('The key type cannot be deleted because some of its keys are in use.'))
      .toBeInTheDocument();
    expect(server.requestsTo('DELETE', `${KEYS_PATH}/8`)[0]?.headers.get('If-Match')).toBe('"0"');
  });

  it('W22.3: deleting the chosen key type leaves the page without a choice', async () => {
    const state = shippedKeys();
    state.keys.find((entry) => entry.id === 81)!.usageCount = 0;
    const { user, router } = await renderKeys('/keys?type=8', { state });
    await screen.findByRole('heading', { name: 'Key type “Tags”' });
    await chooseFrom(user, actionsFor('Tags'), 'Delete');
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    await vi.waitFor(() => expect(screen.queryByRole('link', { name: 'Tags' })).toBeNull());
    expect(router.currentRoute.value.query).toEqual({});
    expect(screen.getByText('Choose a key type to see and edit its keys.')).toBeInTheDocument();
  });

  it('W22.1: a key type that no longer exists says so', async () => {
    await renderKeys('/keys?type=77');
    expect(await screen.findByRole('alert')).toHaveTextContent('This key type no longer exists.');
  });
});

describe('keys of a type (W22.2, FM-K-3)', () => {
  it('W22.2: a new key with name, colour (preview as marker), active and default is added at the end', async () => {
    const { user, server } = await renderType('Purchase kind');
    await user.click(screen.getByRole('button', { name: 'New key' }));
    const dialog = await screen.findByRole('dialog', { name: 'New key' });
    await user.type(within(dialog).getByRole('textbox', { name: 'Name' }), 'Market');
    const color = within(dialog).getByRole('textbox', { name: 'Colour' });
    await user.clear(color);
    await user.type(color, '#7a3e8e');
    expect(within(dialog).getByText('Market')).toHaveStyle({ backgroundColor: 'rgb(122, 62, 142)' });
    await user.click(within(dialog).getByRole('checkbox', { name: 'Default (suggested when booking)' }));
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(keyNames()).toEqual(['Weekly shopping', 'Gift', 'Market']));
    expect(await bodyOf(server.requestsTo('POST', `${KEYS_PATH}/1/keys`)[0])).toEqual({
      name: 'Market', color: '#7a3e8e', active: true, isDefault: true,
    });
    expect(within(keyRow('Market')).getByText('Default')).toBeInTheDocument();
    expect(screen.queryByRole('dialog', { name: 'New key' })).toBeNull();
  });

  it('W00.7: name and colour are checked at the field; a taken name is shown at the name field (D18 e)', async () => {
    const { user, server } = await renderType('Purchase kind');
    await user.click(screen.getByRole('button', { name: 'New key' }));
    const dialog = await screen.findByRole('dialog', { name: 'New key' });
    const color = within(dialog).getByRole('textbox', { name: 'Colour' });
    await user.clear(color);
    await user.type(color, 'green');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    const name = within(dialog).getByRole('textbox', { name: 'Name' });
    expect(name).toHaveAccessibleDescription('Please fill in this field.');
    expect(color).toHaveAccessibleDescription(
      'As # with six hexadecimal digits, for example #C0392B. Please enter a colour as # with six hexadecimal digits, '
      + 'for example #C0392B.');
    expect(server.requestsTo('POST', `${KEYS_PATH}/1/keys`)).toHaveLength(0);
    await user.clear(color);
    await user.type(color, '#123456');
    await user.type(name, 'GIFT');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(name).toHaveAccessibleDescription(
      'This name is already used (capitalisation and accents are ignored).'));
  });

  it('FM-K-3: an inactive key cannot be the default: unchecking "active" unchecks it; the server says so too',
    async () => {
      const { user, server } = await renderType('Purchase kind', {
        before: (fake) => fake.on('POST', `${KEYS_PATH}/1/keys`, () => problemResponse(400, 'VALIDATION_FAILED',
          'The request contains invalid values.', { errors: [{ field: 'isDefault', code: 'DEFAULT_KEY_INACTIVE',
            message: 'An inactive key cannot be the default.' }] })),
      });
      await user.click(screen.getByRole('button', { name: 'New key' }));
      const dialog = await screen.findByRole('dialog', { name: 'New key' });
      await user.type(within(dialog).getByRole('textbox', { name: 'Name' }), 'Market');
      const isDefault = within(dialog).getByRole('checkbox', { name: 'Default (suggested when booking)' });
      await user.click(isDefault);
      await user.click(within(dialog).getByRole('checkbox', { name: 'Active' }));
      expect(isDefault).not.toBeChecked();
      await user.click(isDefault);
      await user.click(within(dialog).getByRole('button', { name: 'Save' }));
      // the dialog's own check (FM-K-3): nothing is sent
      expect(isDefault).toHaveAccessibleDescription('An inactive key cannot be the default.');
      expect(server.requestsTo('POST', `${KEYS_PATH}/1/keys`)).toHaveLength(0);
      await user.click(within(dialog).getByRole('checkbox', { name: 'Active' }));
      await user.click(within(dialog).getByRole('button', { name: 'Save' }));
      expect(await within(dialog).findByText('An inactive key cannot be the default.')).toBeInTheDocument();
    });

  it('W22.2: editing a key sends name, colour, default and active with its version', async () => {
    const { user, server } = await renderType('Spoilage reason');
    await chooseKeyAction(user, 'Mould', 'Edit');
    const dialog = await screen.findByRole('dialog', { name: 'Edit key “Mould”' });
    const name = within(dialog).getByRole('textbox', { name: 'Name' });
    expect(name).toHaveValue('Mould');
    await user.clear(name);
    await user.type(name, 'Mouldy');
    await fireEvent.input(within(dialog).getByLabelText('Pick a colour'), { target: { value: '#112233' } });
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(keyNames()).toEqual(['Expired', 'Mouldy', 'Dropped']));
    expect(await bodyOf(server.requestsTo('PUT', `${KEYS_PATH}/3/keys/32`)[0])).toEqual({
      name: 'Mouldy', color: '#112233', active: true, isDefault: false, version: 0,
    });
  });

  it('W00.7: a key changed by someone else meanwhile is not overwritten; "reload" shows the current state',
    async () => {
      const { user, state, server } = await renderType('Spoilage reason');
      await chooseKeyAction(user, 'Mould', 'Edit');
      const dialog = await screen.findByRole('dialog', { name: 'Edit key “Mould”' });
      Object.assign(state.keys.find((entry) => entry.id === 32)!, { name: 'Mildew', version: 3 });
      await user.type(within(dialog).getByRole('textbox', { name: 'Name' }), '!');
      await user.click(within(dialog).getByRole('button', { name: 'Save' }));
      expect(await within(dialog).findByText(/Someone else has changed this entry/)).toBeInTheDocument();
      await user.click(within(dialog).getByRole('button', { name: 'Reload' }));
      await vi.waitFor(() => expect(within(dialog).getByRole('textbox', { name: 'Name' })).toHaveValue('Mildew'));
      expect(keyNames()).toEqual(['Expired', 'Mildew', 'Dropped']);
      // saving again sends the reloaded version and succeeds
      await user.type(within(dialog).getByRole('textbox', { name: 'Name' }), ' spots');
      await user.click(within(dialog).getByRole('button', { name: 'Save' }));
      await vi.waitFor(() => expect(screen.queryByRole('dialog', { name: 'Edit key “Mould”' })).toBeNull());
      const saves = server.requestsTo('PUT', `${KEYS_PATH}/3/keys/32`);
      expect(saves).toHaveLength(2);
      expect(await bodyOf(saves[1])).toEqual({ name: 'Mildew spots', color: '#6B8E23', active: true, isDefault: false,
        version: 3 });
      await vi.waitFor(() => expect(keyNames()).toEqual(['Expired', 'Mildew spots', 'Dropped']));
    });

  it('FM-K-3: making a key the default takes it from the previous one (all keys are read again)', async () => {
    const { user, server } = await renderType('Spoilage reason');
    await chooseKeyAction(user, 'Mould', 'Make default');
    await vi.waitFor(() => expect(within(keyRow('Mould')).getByText('Default')).toBeInTheDocument());
    expect(within(keyRow('Expired')).queryByText('Default')).toBeNull();
    expect(await bodyOf(server.requestsTo('PUT', `${KEYS_PATH}/3/keys/32`)[0])).toEqual({
      name: 'Mould', color: '#6B8E23', isDefault: true, active: true, version: 0,
    });
    await chooseKeyAction(user, 'Mould', 'Remove as default');
    await vi.waitFor(() => expect(within(keyRow('Mould')).queryByText('Default')).toBeNull());
  });

  it('FM-K-3: deactivating the default key also takes the default; an inactive key can be activated again',
    async () => {
      const { user, server } = await renderType('Spoilage reason');
      await chooseKeyAction(user, 'Expired', 'Deactivate');
      await vi.waitFor(() => expect(within(keyRow('Expired')).getByText('Inactive')).toBeInTheDocument());
      expect(within(keyRow('Expired')).queryByText('Default')).toBeNull();
      expect(await bodyOf(server.requestsTo('PUT', `${KEYS_PATH}/3/keys/31`)[0])).toEqual({
        name: 'Expired', color: '#C0392B', isDefault: false, active: false, version: 0,
      });
      const menu = await openMenu(user, actionsFor('Expired'));
      expect(within(menu).getByRole('menuitem', { name: 'Activate' })).toBeInTheDocument();
      expect(within(menu).queryByRole('menuitem', { name: 'Make default' })).toBeNull();
      await user.click(within(within(menu).getByRole('menuitem', { name: 'Activate' })).getByText('Activate'));
      await vi.waitFor(() => expect(within(keyRow('Expired')).queryByText('Inactive')).toBeNull());
    });

  it('D18 d, FM-BK-4: the only active key of a required type offers neither "deactivate" nor "delete" and says why',
    async () => {
      const state = shippedKeys();
      state.keys.filter((entry) => entry.id === 31 || entry.id === 32).forEach((entry) => {
        entry.active = false;
        entry.isDefault = false;
      });
      const { user } = await renderType('Spoilage reason', { state });
      await vi.waitFor(() => expect(screen.getByText('“Dropped” is the only active key of this required key type, so '
        + 'it can be neither deactivated nor deleted. Add or activate another key first, or make the key type '
        + 'optional.')).toBeInTheDocument());
      let menu = await openMenu(user, actionsFor('Dropped'));
      expect(within(menu).getByRole('menuitem', { name: 'Make default' })).toBeInTheDocument();
      expect(within(menu).queryByRole('menuitem', { name: 'Deactivate' })).toBeNull();
      expect(within(menu).queryByRole('menuitem', { name: 'Delete' })).toBeNull();
      await closeMenu(user, menu);
      // another key active again: both actions come back, the note goes
      await chooseKeyAction(user, 'Mould', 'Activate');
      await vi.waitFor(() => expect(screen.queryByText(/is the only active key/)).toBeNull());
      menu = await openMenu(user, actionsFor('Dropped'));
      expect(within(menu).getByRole('menuitem', { name: 'Deactivate' })).toBeInTheDocument();
      expect(within(menu).getByRole('menuitem', { name: 'Delete' })).toBeInTheDocument();
    });

  it('D18 d: the only active key of a type that is not required can still be deactivated and deleted', async () => {
    const state = shippedKeys();
    state.keys.find((entry) => entry.id === 12)!.active = false; // Purchase kind: only "Weekly shopping" active
    const { user } = await renderType('Purchase kind', { state });
    expect(screen.queryByText(/is the only active key/)).toBeNull();
    const menu = await openMenu(user, actionsFor('Weekly shopping'));
    expect(within(menu).getByRole('menuitem', { name: 'Deactivate' })).toBeInTheDocument();
    expect(within(menu).getByRole('menuitem', { name: 'Delete' })).toBeInTheDocument();
  });

  it('D18 d: when someone else deactivated the other keys meanwhile, the server\'s 422 is shown and the list reloads',
    async () => {
      const { user, state } = await renderType('Spoilage reason');
      state.keys.filter((entry) => entry.id === 31 || entry.id === 32).forEach((entry) => {
        entry.active = false;
        entry.isDefault = false;
        entry.version += 1;
      });
      state.keys.find((entry) => entry.id === 33)!.color = '#000000';
      await chooseKeyAction(user, 'Dropped', 'Deactivate');
      expect(await screen.findByText(/This is the last active key of a required key type/)).toBeInTheDocument();
      await vi.waitFor(() => expect(within(keyRow('Dropped')).getByText('#000000')).toBeInTheDocument());
      expect(within(keyRow('Dropped')).queryByText('Inactive')).toBeNull();
      expect(within(keyRow('Mould')).getByText('Inactive')).toBeInTheDocument();
      expect(screen.getByText(/“Dropped” is the only active key/)).toBeInTheDocument();
      await user.click(screen.getByRole('button', { name: 'Close message' }));
      expect(screen.queryByText(/This is the last active key/)).toBeNull();
    });

  it('D18 d: a refused delete (raced) shows the newest reason only; the next action takes it away', async () => {
    const { user, state } = await renderType('Spoilage reason');
    state.keys.find((entry) => entry.id === 32)!.version += 1;
    await chooseKeyAction(user, 'Mould', 'Make default');
    expect(await screen.findByText(/The keys were changed by someone else/)).toBeInTheDocument();
    await vi.waitFor(() => expect(screen.getByRole('button', { name: 'Actions for Dropped' })).toBeEnabled());
    // someone else deactivates the two others: this page still offers to delete "Dropped"
    state.keys.filter((entry) => entry.id === 31 || entry.id === 32).forEach((entry) => {
      entry.active = false;
      entry.isDefault = false;
    });
    await chooseKeyAction(user, 'Dropped', 'Delete');
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    expect(await screen.findByText(/This is the last active key of a required key type/)).toBeInTheDocument();
    expect(screen.queryByText(/The keys were changed by someone else/)).toBeNull();
    await vi.waitFor(() => expect(screen.getByText(/“Dropped” is the only active key/)).toBeInTheDocument());
    await chooseKeyAction(user, 'Mould', 'Activate');
    await vi.waitFor(() => expect(within(keyRow('Mould')).queryByText('Inactive')).toBeNull());
    expect(screen.queryByText(/This is the last active key/)).toBeNull();
  });

  it('D18 d: the key dialog gets the same 422 before a taken name (the server\'s order of checks)', async () => {
    const state = shippedKeys();
    state.keys.filter((entry) => entry.id === 31 || entry.id === 32).forEach((entry) => {
      entry.active = false;
      entry.isDefault = false;
    });
    const { user, server } = await renderType('Spoilage reason', { state });
    await chooseKeyAction(user, 'Dropped', 'Edit');
    const dialog = await screen.findByRole('dialog', { name: 'Edit key “Dropped”' });
    const name = within(dialog).getByRole('textbox', { name: 'Name' });
    await user.clear(name);
    await user.type(name, 'Mould');
    await user.click(within(dialog).getByRole('checkbox', { name: 'Active' }));
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    expect(await within(dialog).findByText(/This is the last active key of a required key type/)).toBeInTheDocument();
    expect(name).not.toHaveAccessibleDescription(/already used/);
    expect(server.requestsTo('PUT', `${KEYS_PATH}/3/keys/33`)).toHaveLength(1);
  });

  it('FM-K-3: a used key has no delete action; an unused one is deleted after the question', async () => {
    const { user, server } = await renderType('Spoilage reason');
    const menu = await openMenu(user, actionsFor('Mould'));
    expect(within(menu).getByRole('menuitem', { name: 'Deactivate' })).toBeInTheDocument();
    expect(within(menu).queryByRole('menuitem', { name: 'Delete' })).toBeNull();
    await closeMenu(user, menu);
    await chooseKeyAction(user, 'Dropped', 'Delete');
    await user.click(within(await screen.findByRole('alertdialog', { name: 'Delete “Dropped”?' }))
      .getByRole('button', { name: 'Delete' }));
    await vi.waitFor(() => expect(keyNames()).toEqual(['Expired', 'Mould']));
    expect(server.requestsTo('DELETE', `${KEYS_PATH}/3/keys/33`)[0]?.headers.get('If-Match')).toBe('"0"');
    expect(screen.getByText('Keys with bookings or products can only be deactivated, not deleted.')).toBeInTheDocument();
  });

  it('FM-K-3: a key used meanwhile is refused with KEY_IN_USE; the reason says to deactivate it instead', async () => {
    const { user, state } = await renderType('Spoilage reason');
    state.keys.find((entry) => entry.id === 33)!.usageCount = 1;
    await chooseKeyAction(user, 'Dropped', 'Delete');
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    expect(await screen.findByText('The key is in use and cannot be deleted. Deactivate it instead.'))
      .toBeInTheDocument();
    await vi.waitFor(() => expect(within(keyRow('Dropped')).getByText('Bookings: 1')).toBeInTheDocument());
    expect(keyNames()).toEqual(['Expired', 'Mould', 'Dropped']);
  });
});

describe('order of the keys (W22.2)', () => {
  it('W22.2: keyboard only – pick up, move, put down: the order of all keys with their versions is sent',
    async () => {
      const { user, server } = await renderType('Spoilage reason');
      screen.getByRole('button', { name: 'Move “Dropped”' }).focus();
      await user.keyboard(' ');
      await expectAnnounced('“Dropped” picked up, position 3 of 3.');
      await user.keyboard('{ArrowUp}{ArrowUp}');
      await expectAnnounced('“Dropped”, position 1 of 3.');
      await user.keyboard(' ');
      expect(keyNames()).toEqual(['Dropped', 'Expired', 'Mould']);
      await expectAnnounced('“Dropped” put down at position 1 of 3.');
      await vi.waitFor(() => expect(server.requestsTo('PUT', `${KEYS_PATH}/3/keys/order`)).toHaveLength(1));
      expect(await bodyOf(server.requestsTo('PUT', `${KEYS_PATH}/3/keys/order`)[0])).toEqual({
        keys: [{ id: 33, version: 0 }, { id: 31, version: 0 }, { id: 32, version: 0 }],
      });
      // the next move uses the versions of the answer
      await vi.waitFor(() => expect(screen.getByRole('button', { name: 'Move “Expired” down' }))
        .not.toHaveAttribute('aria-disabled'));
      await user.click(screen.getByRole('button', { name: 'Move “Expired” down' }));
      await vi.waitFor(() => expect(server.requestsTo('PUT', `${KEYS_PATH}/3/keys/order`)).toHaveLength(2));
      expect(await bodyOf(server.requestsTo('PUT', `${KEYS_PATH}/3/keys/order`)[1])).toEqual({
        keys: [{ id: 33, version: 1 }, { id: 32, version: 1 }, { id: 31, version: 1 }],
      });
      expect(keyNames()).toEqual(['Dropped', 'Mould', 'Expired']);
    });

  it('W22.2: pointer – dragging a key by its handle sends the new order', async () => {
    const { server } = await renderType('Spoilage reason');
    // jsdom lays nothing out: the list and its rows get the boxes a browser would give them
    keyList().getBoundingClientRect = () => DOMRect.fromRect({ x: 0, y: 0, width: 400, height: 120 });
    within(keyList()).getAllByRole('listitem').forEach((item, index) => {
      item.getBoundingClientRect = () => DOMRect.fromRect({ x: 0, y: index * 40, width: 400, height: 40 });
    });
    const handle = screen.getByRole('button', { name: 'Move “Expired”' });
    await fireEvent(handle, new MouseEventWithPointer('pointerdown', { pointerId: 3, button: 0, clientY: 20 }));
    await fireEvent(window, new MouseEventWithPointer('pointermove', { pointerId: 3, buttons: 1, clientY: 110 }));
    expect(keyNames()).toEqual(['Mould', 'Dropped', 'Expired']);
    await fireEvent(window, new MouseEventWithPointer('pointerup', { pointerId: 3, clientY: 110 }));
    await vi.waitFor(() => expect(server.requestsTo('PUT', `${KEYS_PATH}/3/keys/order`)).toHaveLength(1));
    expect(await bodyOf(server.requestsTo('PUT', `${KEYS_PATH}/3/keys/order`)[0])).toEqual({
      keys: [{ id: 32, version: 0 }, { id: 33, version: 0 }, { id: 31, version: 0 }],
    });
  });

  it('W22.2: the new order shows at once; refused after someone else\'s change, the current keys are shown',
    async () => {
      let open: () => void = () => undefined;
      const gate = new Promise<void>((resolve) => {
        open = resolve;
      });
      const { user, state } = await renderType('Spoilage reason', {
        before: (server) => {
          const original = server.handlerFor('PUT', `${KEYS_PATH}/3/keys/order`);
          server.on('PUT', `${KEYS_PATH}/3/keys/order`, async (request) => {
            await gate;
            return original(request);
          });
        },
      });
      // someone else added a key meanwhile: the order no longer names all keys
      state.keys.push({ ...state.keys.find((entry) => entry.id === 33)!, id: 34, name: 'Burnt', sortOrder: 4 });
      await user.click(screen.getByRole('button', { name: 'Move “Expired” down' }));
      expect(keyNames()).toEqual(['Mould', 'Expired', 'Dropped']); // shown before the server answers
      expect(screen.getByRole('button', { name: 'Move “Expired” down' })).toHaveAttribute('aria-disabled', 'true');
      open();
      expect(await screen.findByText(/The keys were changed by someone else in the meantime/)).toBeInTheDocument();
      await vi.waitFor(() => expect(keyNames()).toEqual(['Expired', 'Mould', 'Dropped', 'Burnt']));
    });

  it('W22.2: an order refused without a conflict puts the previous order back and shows the reason', async () => {
    const { user } = await renderType('Spoilage reason', {
      before: (server) => server.on('PUT', `${KEYS_PATH}/3/keys/order`, () => problemResponse(400, 'VALIDATION_FAILED',
        'The list contains the same value more than once.')),
    });
    await user.click(screen.getByRole('button', { name: 'Move “Mould” up' }));
    expect(await screen.findByText('The list contains the same value more than once.')).toBeInTheDocument();
    expect(keyNames()).toEqual(['Expired', 'Mould', 'Dropped']);
  });
});

describe('order failures and running changes (W22.2, W00.7)', () => {
  /** The order endpoint answered by `failure` once, then as the server does. */
  function failingOrderOnce(failure: () => Response | Promise<Response>): AppOptions['before'] {
    return (server) => {
      const original = server.handlerFor('PUT', `${KEYS_PATH}/3/keys/order`);
      let failed = false;
      server.on('PUT', `${KEYS_PATH}/3/keys/order`, (request) => {
        if (failed) {
          return original(request);
        }
        failed = true;
        return failure();
      });
    };
  }

  it.each([
    ['a server error (500)', () => problemResponse(500, 'INTERNAL_ERROR', 'Internal error.'),
      'Something went wrong. Please try again.'],
    ['a lost connection', () => Promise.reject(new TypeError('offline')), 'The server cannot be reached.'],
  ])('W22.2: after %s the previous order is back, the keys are read again and the next move works', async (_name,
    failure, message) => {
    const consoleError = vi.spyOn(console, 'error').mockImplementation(() => undefined);
    const { user, server } = await renderType('Spoilage reason', { before: failingOrderOnce(failure) });
    await user.click(screen.getByRole('button', { name: 'Move “Mould” up' }));
    expect(await screen.findByText(message)).toBeInTheDocument();
    await vi.waitFor(() => expect(keyNames()).toEqual(['Expired', 'Mould', 'Dropped']));
    // the server may have saved the order, so the keys are read again, once
    expect(server.requestsTo('GET', `${KEYS_PATH}/3/keys`)).toHaveLength(2);
    await vi.waitFor(() => expect(screen.getByRole('button', { name: 'Move “Dropped” up' }))
      .not.toHaveAttribute('aria-disabled'));
    await user.click(screen.getByRole('button', { name: 'Move “Dropped” up' }));
    await vi.waitFor(() => expect(server.requestsTo('PUT', `${KEYS_PATH}/3/keys/order`)).toHaveLength(2));
    expect(await bodyOf(server.requestsTo('PUT', `${KEYS_PATH}/3/keys/order`)[1])).toEqual({
      keys: [{ id: 31, version: 0 }, { id: 33, version: 0 }, { id: 32, version: 0 }],
    });
    await vi.waitFor(() => expect(keyNames()).toEqual(['Expired', 'Dropped', 'Mould']));
    consoleError.mockRestore();
  });

  it('W22.2: an order that was saved although its answer was lost is shown, and the next move works', async () => {
    const consoleError = vi.spyOn(console, 'error').mockImplementation(() => undefined);
    const { user, server } = await renderType('Spoilage reason', { before: (fake) => {
      const save = fake.handlerFor('PUT', `${KEYS_PATH}/3/keys/order`);
      let lost = false;
      fake.on('PUT', `${KEYS_PATH}/3/keys/order`, async (request) => {
        const saved = await save(request);
        if (lost) {
          return saved;
        }
        lost = true;
        throw new TypeError('connection reset');
      });
    } });
    await user.click(screen.getByRole('button', { name: 'Move “Mould” up' }));
    expect(await screen.findByText('The server cannot be reached.')).toBeInTheDocument();
    await vi.waitFor(() => expect(keyNames()).toEqual(['Mould', 'Expired', 'Dropped']));
    await vi.waitFor(() => expect(screen.getByRole('button', { name: 'Move “Dropped” up' }))
      .not.toHaveAttribute('aria-disabled'));
    await user.click(screen.getByRole('button', { name: 'Move “Dropped” up' }));
    await vi.waitFor(() => expect(server.requestsTo('PUT', `${KEYS_PATH}/3/keys/order`)).toHaveLength(2));
    await vi.waitFor(() => expect(keyNames()).toEqual(['Mould', 'Dropped', 'Expired']));
    consoleError.mockRestore();
  });

  function keyMenus(): HTMLElement[] {
    return within(keyList()).getAllByRole('button', { name: /^Actions for / });
  }

  it('W00.7: while the order is saved the key menus are disabled, so no action is dropped unseen', async () => {
    const order = holdAnswers('PUT', `${KEYS_PATH}/3/keys/order`);
    const { user } = await renderType('Spoilage reason', { before: order.before });
    keyMenus().forEach((menu) => expect(menu).toBeEnabled());
    await user.click(screen.getByRole('button', { name: 'Move “Mould” up' }));
    await vi.waitFor(() => keyMenus().forEach((menu) => expect(menu).toBeDisabled()));
    order.open();
    await vi.waitFor(() => keyMenus().forEach((menu) => expect(menu).toBeEnabled()));
    expect(keyNames()).toEqual(['Mould', 'Expired', 'Dropped']);
  });

  it('W00.7: while the order is saved "New key" is disabled, so a new key cannot overtake the order', async () => {
    const order = holdAnswers('PUT', `${KEYS_PATH}/3/keys/order`);
    const { user } = await renderType('Spoilage reason', { before: order.before });
    const add = screen.getByRole('button', { name: 'New key' });
    expect(add).toBeEnabled();
    await user.click(screen.getByRole('button', { name: 'Move “Mould” up' }));
    await vi.waitFor(() => expect(add).toBeDisabled());
    await user.click(add);
    expect(screen.queryByRole('dialog')).toBeNull();
    order.open();
    await vi.waitFor(() => expect(add).toBeEnabled());
    expect(keyNames()).toEqual(['Mould', 'Expired', 'Dropped']);
    expect(screen.queryByText(/changed by someone else/)).toBeNull();
  });

  it('W00.7: while a key is saved or deleted the order cannot be moved and the other menus are disabled',
    async () => {
      const save = holdAnswers('PUT', `${KEYS_PATH}/3/keys/32`);
      const removal = holdAnswers('DELETE', `${KEYS_PATH}/3/keys/33`);
      const { user, server } = await renderType('Spoilage reason', {
        before: (fake) => {
          save.before?.(fake);
          removal.before?.(fake);
        },
      });
      await chooseKeyAction(user, 'Mould', 'Make default');
      await vi.waitFor(() => keyMenus().forEach((menu) => expect(menu).toBeDisabled()));
      expect(screen.getByRole('button', { name: 'Move “Dropped” up' })).toHaveAttribute('aria-disabled', 'true');
      save.open();
      await vi.waitFor(() => keyMenus().forEach((menu) => expect(menu).toBeEnabled()));
      await chooseKeyAction(user, 'Dropped', 'Delete');
      await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
      await vi.waitFor(() => expect(server.requestsTo('DELETE', `${KEYS_PATH}/3/keys/33`)).toHaveLength(1));
      await vi.waitFor(() => keyMenus().forEach((menu) => expect(menu).toBeDisabled()));
      await user.click(screen.getByRole('button', { name: 'Move “Dropped” up' }));
      expect(server.requestsTo('PUT', `${KEYS_PATH}/3/keys/order`)).toHaveLength(0);
      removal.open();
      await vi.waitFor(() => expect(keyNames()).toEqual(['Expired', 'Mould']));
      keyMenus().forEach((menu) => expect(menu).toBeEnabled());
    });

  it('W22.2: a move reaching the page while a change runs is refused by the page too (not only by the list)',
    async () => {
      const save = holdAnswers('PUT', `${KEYS_PATH}/3/keys/32`);
      const { user, server } = await renderType('Spoilage reason', { before: save.before });
      await chooseKeyAction(user, 'Mould', 'Make default');
      // the list itself refuses moves while busy; here its event reaches the page anyway
      emitFromList('move', 2, 0);
      await settle();
      expect(keyNames()).toEqual(['Expired', 'Mould', 'Dropped']);
      save.open();
      await vi.waitFor(() => expect(within(keyRow('Mould')).getByText('Default')).toBeInTheDocument());
      expect(server.requestsTo('PUT', `${KEYS_PATH}/3/keys/order`)).toHaveLength(0);
      expect(keyNames()).toEqual(['Expired', 'Mould', 'Dropped']);
    });
});

/** Emits an event of the orderable list as if it had sent it (its Vue instance, reached through its element). */
function emitFromList(event: 'move', from: number, to: number): void {
  const element = keyList() as HTMLElement & { __vueParentComponent?: { emit: (name: string, ...args: unknown[]) => void } };
  const instance = element.__vueParentComponent;
  if (instance === undefined) {
    throw new Error('no list component');
  }
  instance.emit(event, from, to);
}

describe('permissions of the keys page (Q-SEC-7, D3)', () => {
  it('D3: every signed-in user finds the keys in the navigation, also without any permission', async () => {
    await renderApp('/', { user: withPermissions() });
    const navigation = screen.getByRole('navigation', { name: 'Navigation' });
    expect(within(navigation).getByRole('link', { name: 'Keys' })).toHaveAttribute('href', '/keys');
  });

  it('Q-SEC-7: without KEYS_WRITE the page only shows: no create, delete, form, order or key actions', async () => {
    await renderType('Spoilage reason', { permissions: ['STOCK_READ'] });
    expect(screen.getByText('You can view the keys. Changing them needs the permission “Edit keys”.'))
      .toBeInTheDocument();
    await vi.waitFor(() => expect(keyNames()).toEqual(['Expired', 'Mould', 'Dropped']));
    expect(screen.queryByRole('button', { name: 'New key type' })).toBeNull();
    expect(screen.queryByRole('button', { name: 'New key' })).toBeNull();
    expect(screen.queryByRole('button', { name: /^Actions for/ })).toBeNull();
    expect(screen.queryByRole('columnheader', { name: 'Actions' })).toBeNull(); // no empty column either
    expect(screen.queryByRole('button', { name: /^Move/ })).toBeNull();
    expect(screen.queryByRole('textbox')).toBeNull();
    expect(screen.queryByRole('button', { name: 'Save' })).toBeNull();
    expect(within(screen.getByRole('region', { name: 'Key type “Spoilage reason”' })).getByText('Spoilage'))
      .toBeInTheDocument();
    expect(within(keyRow('Expired')).getByText('Default')).toBeInTheDocument();
  });
});

describe('key types and keys deleted by someone else while the page is open (W22.1, W22.2)', () => {
  function deleteType(state: KeysState, id: number): void {
    state.types = state.types.filter((type) => type.id !== id);
    state.keys = state.keys.filter((entry) => entry.keyType.id !== id);
  }

  async function expectTypeGone(): Promise<void> {
    expect(await onPage(() => screen.queryByText('This key type no longer exists.'))).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).toBeNull();
    await pageBecomes(() => expect(screen.queryByRole('link', { name: 'Spoilage reason' })).toBeNull());
    expect(screen.queryByRole('list', { name: /^Keys of “/ })).toBeNull();
  }

  it('W22.1: creating a key in a deleted type closes the dialog and says the type is gone', async () => {
    const { user, state } = await renderType('Spoilage reason');
    await user.click(screen.getByRole('button', { name: 'New key' }));
    const dialog = await screen.findByRole('dialog', { name: 'New key' });
    await user.type(within(dialog).getByRole('textbox', { name: 'Name' }), 'Burnt');
    deleteType(state, 3);
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    await expectTypeGone();
  });

  it('W22.1: saving or deleting a key of a deleted type, its order or the type itself says the type is gone', async () => {
    for (const act of [
      async (user: ReturnType<typeof userEvent.setup>) => {
        await chooseKeyAction(user, 'Mould', 'Edit');
        const dialog = await screen.findByRole('dialog', { name: 'Edit key “Mould”' });
        await user.type(within(dialog).getByRole('textbox', { name: 'Name' }), 'y');
        return () => user.click(within(dialog).getByRole('button', { name: 'Save' }));
      },
      (user: ReturnType<typeof userEvent.setup>) => Promise.resolve(() => user.click(
        screen.getByRole('button', { name: 'Move “Mould” up' }))),
      (user: ReturnType<typeof userEvent.setup>) => Promise.resolve(() => chooseKeyAction(user, 'Mould', 'Make default')),
      async (user: ReturnType<typeof userEvent.setup>) => {
        await chooseKeyAction(user, 'Dropped', 'Delete');
        const question = await screen.findByRole('alertdialog');
        return () => user.click(within(question).getByRole('button', { name: 'Delete' }));
      },
      async (user: ReturnType<typeof userEvent.setup>) => {
        await user.type(screen.getByRole('textbox', { name: 'Name' }), '!');
        return () => user.click(screen.getByRole('button', { name: 'Save' }));
      },
    ]) {
      const { user, state, view } = await renderType('Spoilage reason');
      const send = await act(user);
      deleteType(state, 3);
      await send();
      await expectTypeGone();
      view.unmount();
    }
  });

  it('W22.2: a key deleted by someone else: its dialog closes, the page says so and shows the current keys',
    async () => {
      const { user, state } = await renderType('Spoilage reason');
      await chooseKeyAction(user, 'Dropped', 'Edit');
      const dialog = await screen.findByRole('dialog', { name: 'Edit key “Dropped”' });
      await user.type(within(dialog).getByRole('textbox', { name: 'Name' }), '!');
      state.keys = state.keys.filter((entry) => entry.id !== 33);
      await user.click(within(dialog).getByRole('button', { name: 'Save' }));
      expect(await screen.findByText('This key no longer exists: someone else deleted it. The list shows the current '
        + 'keys.')).toBeInTheDocument();
      expect(screen.queryByRole('dialog')).toBeNull();
      await vi.waitFor(() => expect(keyNames()).toEqual(['Expired', 'Mould']));
      expect(screen.queryByText('This key type no longer exists.')).toBeNull();
    });

  it('W22.2: a row action on a key deleted meanwhile says so and shows the current keys', async () => {
    const { user, state } = await renderType('Spoilage reason');
    state.keys = state.keys.filter((entry) => entry.id !== 32);
    await chooseKeyAction(user, 'Mould', 'Make default');
    expect(await screen.findByText(/This key no longer exists/)).toBeInTheDocument();
    await vi.waitFor(() => expect(keyNames()).toEqual(['Expired', 'Dropped']));
  });
});

describe('permission changing while the page is open (Q-SEC-7)', () => {
  it('Q-SEC-7: KEYS_WRITE gained or lost at the next refresh of the user brings the actions or takes them away',
    async () => {
      const { server, session } = await renderType('Spoilage reason', { permissions: ['STOCK_READ'] });
      await vi.waitFor(() => expect(keyNames()).toEqual(['Expired', 'Mould', 'Dropped']));
      expect(screen.queryByRole('button', { name: /^Actions for/ })).toBeNull();
      server.user = WRITER;
      await session.refresh();
      expect(await screen.findByRole('button', { name: 'Actions for Tags' })).toBeInTheDocument();
      expect(screen.getByRole('columnheader', { name: 'Actions' })).toBeInTheDocument();
      expect(screen.getByRole('button', { name: 'Actions for Dropped' })).toBeInTheDocument();
      expect(screen.getByRole('button', { name: 'New key type' })).toBeInTheDocument();
      server.user = withPermissions('STOCK_READ');
      await session.refresh();
      await vi.waitFor(() => expect(screen.queryByRole('button', { name: /^Actions for/ })).toBeNull());
      expect(screen.queryByRole('columnheader', { name: 'Actions' })).toBeNull();
      expect(screen.queryByRole('button', { name: 'New key type' })).toBeNull();
      expect(screen.queryByRole('button', { name: 'New key' })).toBeNull();
      expect(screen.queryByRole('button', { name: /^Move/ })).toBeNull();
    });
});

/** jsdom has no PointerEvent: a mouse event with a pointer id, as browsers send for mouse, pen and touch. */
class MouseEventWithPointer extends MouseEvent {
  readonly pointerId: number;

  constructor(type: string, init: MouseEventInit & { pointerId: number }) {
    super(type, { bubbles: true, cancelable: true, ...init });
    this.pointerId = init.pointerId;
  }
}

describe('shared behaviour on the keys page (W22, W00.7)', () => {
  it('M1-W0b (A6) W22.1: the key types are sorted by the number of their uses', async () => {
    const { user } = await renderKeys();
    const names = () => within(screen.getByRole('table', { name: 'Key types' })).getAllByRole('rowheader')
      .map((cell) => cell.textContent.trim());
    await user.click(screen.getByRole('button', { name: /^Uses/ }));
    await vi.waitFor(() => expect(names().slice(-2)).toEqual(['Tags', 'Spoilage reason'])); // 3 and 20 uses
    await user.click(screen.getByRole('button', { name: /^Uses/ }));
    await vi.waitFor(() => expect(names().slice(0, 2)).toEqual(['Spoilage reason', 'Tags']));
  });

  it('M1-W0b (B) W22.3, W00.7: a booking type taken meanwhile is said at the booking types (the server names no field)',
    async () => {
      const { user, server } = await renderKeys();
      server.on('POST', KEYS_PATH, () => problemResponse(409, 'BOOKING_TYPE_ALREADY_ASSIGNED', 'It is taken.'));
      await user.click(screen.getByRole('button', { name: 'New key type' }));
      const dialog = await screen.findByRole('dialog', { name: 'New key type' });
      await user.type(within(dialog).getByRole('textbox', { name: 'Name' }), 'Mood');
      await user.click(within(dialog).getByRole('checkbox', { name: 'Consumption' }));
      await user.click(within(dialog).getByRole('button', { name: 'Create' }));
      const reason = await within(dialog).findByText('It is taken.');
      expect(reason.closest('.ui-multi-select')).toContainElement(
        within(dialog).getByRole('group', { name: 'Booking types' }));
      expect(within(dialog).queryByText('Please correct the marked fields.')).toBeInTheDocument(); // no reason there
    });

  it('M1-W0b (C1) W00.7: neither key dialog closes while it saves', async () => {
    for (const [opener, submit, path] of [['New key type', 'Create', KEYS_PATH],
      ['New key', 'Save', `${KEYS_PATH}/1/keys`]] as const) {
      const save = holdAnswers('POST', path);
      const { user, server, view } = await renderType('Purchase kind', { before: save.before });
      await user.click(screen.getByRole('button', { name: opener }));
      const dialog = await screen.findByRole('dialog', { name: opener });
      await user.type(within(dialog).getByRole('textbox', { name: 'Name' }), 'Mood');
      await user.click(within(dialog).getByRole('button', { name: submit }));
      await vi.waitFor(() => expect(server.requestsTo('POST', path)).toHaveLength(1));
      await user.click(within(dialog).getByRole('button', { name: 'Close dialog' }));
      await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
      await settle();
      expect(dialog).toBeInTheDocument();
      expect(screen.queryByRole('alertdialog')).toBeNull();
      save.open();
      await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
      view.unmount();
    }
  });

  it('M1-W0b (C2) W22, Q-UX-1: after deleting a key the focus is on its key type, never on the page', async () => {
    const { user } = await renderType('Spoilage reason');
    await vi.waitFor(() => expect(keyNames()).toHaveLength(3));
    await chooseKeyAction(user, 'Dropped', 'Delete');
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    await vi.waitFor(() => expect(keyNames()).toEqual(['Expired', 'Mould']));
    await vi.waitFor(() => expect(screen.getByRole('region', { name: 'Key type “Spoilage reason”' })).toHaveFocus());
  });

  it('M1-W0b (D) Q-I18N-3, W22.2: own and server messages above the keys follow a language switch', async () => {
    const { user, server } = await renderType('Spoilage reason');
    await vi.waitFor(() => expect(keyNames()).toHaveLength(3));
    server.on('PUT', `${KEYS_PATH}/3/keys/33`, () => problemResponse(422, 'RULE', 'An English reason.'));
    await chooseKeyAction(user, 'Dropped', 'Deactivate');
    expect(await screen.findByText('An English reason.')).toBeInTheDocument();
    await switchLanguage(server, user, 'Deutsch');
    expect(screen.queryByText('An English reason.')).toBeNull();
    expect(screen.getByText('Die Begründung des Servers liegt in dieser Sprache nicht vor. Bitte versuchen Sie es erneut, um sie zu sehen.')).toBeInTheDocument();
    await switchLanguage(server, user, 'English');
    expect(screen.getByText('An English reason.')).toBeInTheDocument();
  });

  it('M1-W0b (C2) W22.2, Q-UX-1: a deletion cancelled or refused leaves the focus on the row menu', async () => {
    const { user, server } = await renderType('Spoilage reason');
    await vi.waitFor(() => expect(keyNames()).toHaveLength(3));
    const menu = () => screen.getByRole('button', { name: 'Actions for Dropped' });
    await chooseKeyAction(user, 'Dropped', 'Delete');
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Cancel' }));
    await settle();
    expect(menu()).toHaveFocus();
    server.on('DELETE', `${KEYS_PATH}/3/keys/33`, () => problemResponse(409, 'KEY_IN_USE', 'It is used.'));
    await chooseKeyAction(user, 'Dropped', 'Delete');
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    expect(await screen.findByText('It is used.')).toBeInTheDocument();
    await settle();
    expect(menu()).toHaveFocus();
  });

  it('M1-W0b (C2) W22.2, Q-UX-1: after a change through the row menu the focus is on the row menu', async () => {
    const { user, server } = await renderType('Spoilage reason');
    await vi.waitFor(() => expect(keyNames()).toHaveLength(3));
    for (const [action, shown] of [['Make default', 'Default'], ['Deactivate', 'Inactive']] as const) {
      await chooseKeyAction(user, 'Dropped', action);
      await vi.waitFor(() => expect(within(keyRow('Dropped')).getByText(shown)).toBeInTheDocument());
      await settle();
      expect(screen.getByRole('button', { name: 'Actions for Dropped' })).toHaveFocus();
    }
    server.on('PUT', `${KEYS_PATH}/3/keys/33`, () => problemResponse(422, 'RULE', 'Not possible now.'));
    await chooseKeyAction(user, 'Dropped', 'Activate');
    expect(await screen.findByText('Not possible now.')).toBeInTheDocument();
    await settle();
    expect(screen.getByRole('button', { name: 'Actions for Dropped' })).toHaveFocus();
  });

  it('M1-W0b (C2) W22.2, Q-UX-1: after saving the key type in place the focus is on "save"', async () => {
    const { user, server } = await renderType('Spoilage reason');
    await user.type(screen.getByRole('textbox', { name: 'Name' }), '!');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await screen.findByRole('heading', { name: 'Key type “Spoilage reason!”' });
    expect(server.requestsTo('PUT', `${KEYS_PATH}/3`)).toHaveLength(1);
    await settle();
    expect(screen.getByRole('button', { name: 'Save' })).toHaveFocus();
  });

  it('M1-W0b (D) Q-I18N-3, W22.2: a reason counts as written in the language of its request, not of its arrival',
    async () => {
      const held = holdAnswers('PUT', `${KEYS_PATH}/3/keys/33`);
      const { user, server } = await renderType('Spoilage reason', { before: (fake) => {
        fake.on('PUT', `${KEYS_PATH}/3/keys/33`, () => problemResponse(422, 'RULE', 'An English reason.'));
        held.before?.(fake);
      } });
      await vi.waitFor(() => expect(keyNames()).toHaveLength(3));
      await chooseKeyAction(user, 'Dropped', 'Deactivate');
      await vi.waitFor(() => expect(server.requestsTo('PUT', `${KEYS_PATH}/3/keys/33`)).toHaveLength(1));
      await switchLanguage(server, user, 'Deutsch');
      held.open();
      expect(await screen.findByText(/^Die Begründung des Servers liegt in dieser Sprache nicht vor\./)).toBeInTheDocument();
      expect(screen.queryByText('An English reason.')).toBeNull();
    });
});
