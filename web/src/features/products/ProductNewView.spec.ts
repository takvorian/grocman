import { screen, within } from '@testing-library/vue';
import { describe, expect, it, vi } from 'vitest';
import type { Permission } from '@/api';
import { settle } from '@/test/app';
import { arrivalAt } from '@/test/events';
import { holdAnswers, replace, sent } from '@/test/pageActions';
import {
  button, check, choice, expectFocusOnPage, optionsOf, READER, renderProducts, text, type ProductPageOptions,
} from '@/test/products/productPages';
import { completeProducts, defaultSettings, PRODUCTS_PATH, type ProductsState } from '@/test/products/productsServer';

async function renderNew(options: ProductPageOptions = {}, path = '/products/new') {
  const app = await renderProducts(path, options);
  await vi.waitFor(() => expect(optionsOf('Stock unit')).toContain('Gram'));
  await settle();
  return { ...app, posted: () => sent(app.server.requestsTo('POST', PRODUCTS_PATH).at(-1)) };
}
/** To change, but not to read: a role may be put together like that. */
const WRITE_ONLY: Permission[] = ['MASTERDATA_WRITE'];
const withDefaults = (unitId: number, locationId: number): ProductPageOptions =>
  ({ arrange: (_state, server) => void server.settings.push(...defaultSettings(unitId, locationId)) });

describe('a new product (FM-P-1, W04.2)', () => {
  it('FM-P-1: the form starts with the defaults of the settings; name and stock unit are enough', async () => {
    const { user, posted, router, state } = await renderNew(withDefaults(2, 3));
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('New product');
    await vi.waitFor(() => expect(choice('Stock unit')).toHaveDisplayValue('Kilogram'));
    expect(choice('Default location')).toHaveDisplayValue('Pantry');
    expect(screen.queryByRole('checkbox', { name: 'Active' })).toBeNull();
    await user.click(button('Show all fields'));
    expect(check('Active')).toBeChecked();
    expect(check('Can be frozen')).toBeChecked();
    expect(screen.queryByLabelText('Upload a picture')).toBeNull();
    expect(screen.getByText('You can add a picture once the product has been created.')).toBeInTheDocument();
    await user.type(text('Name'), 'Rice');
    await user.selectOptions(choice('Default location'), 'No location');
    const arrived = arrivalAt(router, '/products/100');
    await user.click(button('Save'));
    await arrived;
    await screen.findByRole('heading', { level: 1, name: 'Rice' });
    expect(await posted()).toEqual({ name: 'Rice', kind: 'FOOD', keyIds: [], active: true, stockTracked: true,
      checkStockInRecipes: true, freezable: true, stockUnitId: 2, openedCountsAsMissing: false, moveOnOpen: false,
      dueType: 'BEST_BEFORE', neverExpires: false, chillMode: 'NONE', useDefaults: false });
    expect(state.products.at(-1)?.defaultLocationId).toBeUndefined();
    expect(await screen.findByLabelText('Upload a picture')).toBeInTheDocument();
    await expectFocusOnPage();
  });

  it('FM-P-1, D36: a default that is inactive or 0 counts as none; the stock unit is then asked for', async () => {
    const { user, server } = await renderNew(withDefaults(6, 0));
    expect(choice('Stock unit')).toHaveDisplayValue('Please choose');
    expect(choice('Default location')).toHaveDisplayValue('No location');
    await user.type(text('Name'), 'Rice');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(choice('Stock unit')).toHaveFocus());
    expect(choice('Stock unit')).toHaveAttribute('aria-invalid', 'true');
    expect(server.requestsTo('POST', PRODUCTS_PATH)).toHaveLength(0);
  });

  it('FM-P-1, W00.7: defaults that arrive late keep what the user has entered', async () => {
    const answers = holdAnswers('GET', '/api/v1/settings');
    const app = await renderProducts('/products', { arrange: (_state, server) => {
      server.settings.push(...defaultSettings(2, 3));
    } });
    answers.before(app.server);
    await app.router.push('/products/new');
    await vi.waitFor(() => expect(optionsOf('Stock unit')).toContain('Gram'));
    await app.user.type(text('Name'), 'Rice');
    await app.user.selectOptions(choice('Stock unit'), 'Gram');
    answers.open();
    await vi.waitFor(() => expect(choice('Default location')).toHaveDisplayValue('Pantry'));
    expect(text('Name')).toHaveValue('Rice');
    expect(choice('Stock unit')).toHaveDisplayValue('Gram');
  });

  it.each([
    { label: 'Default location', record: 'Pantry', deactivate: ({ locations }: ProductsState) => {
      locations.locations[2]!.active = false;
    } },
    { label: 'Stock unit', record: 'Kilogram', deactivate: ({ locations }: ProductsState) => {
      locations.units.units.find(({ id }) => id === 2)!.active = false;
    } },
  ])('FM-P-1, W00.7: a default deactivated meanwhile ($label) stays named and is refused at its field',
    async ({ label, record, deactivate }) => {
      const { user, server, state } = await renderNew(withDefaults(2, 3));
      await vi.waitFor(() => expect(choice(label)).toHaveDisplayValue(record));
      await user.type(text('Name'), 'Rice');
      deactivate(state);
      await user.click(button('Save'));
      await vi.waitFor(() => expect(choice(label)).toHaveDisplayValue(`${record} (inactive)`));
      await vi.waitFor(() => expect(choice(label)).toHaveAccessibleDescription(/no longer available/));
      await settle();
      await user.click(button('Save'));
      await settle();
      expect(choice(label)).toHaveAttribute('aria-invalid', 'true');
      expect(choice(label)).toHaveFocus();
      expect(server.requestsTo('POST', PRODUCTS_PATH)).toHaveLength(1);
    });

  it('W00.7: defaults that could not be loaded say so; "try again" fills what is still empty', async () => {
    let fails = false;
    const app = await renderProducts('/products', { arrange: (_state, server) => {
      server.settings.push(...defaultSettings(2, 3));
      const answer = server.handlerFor('GET', '/api/v1/settings');
      server.on('GET', '/api/v1/settings', (request) => (fails ? new Response('', { status: 503 }) : answer(request)));
    } });
    fails = true;
    await app.router.push('/products/new');
    expect(await screen.findByText('The defaults for new products could not be loaded.')).toBeInTheDocument();
    await vi.waitFor(() => expect(optionsOf('Stock unit')).toContain('Gram'));
    await app.user.selectOptions(choice('Stock unit'), 'Gram');
    fails = false;
    await app.user.click(button('Try again'));
    await vi.waitFor(() => expect(choice('Default location')).toHaveDisplayValue('Pantry'));
    expect(choice('Stock unit')).toHaveDisplayValue('Gram');
    expect(text('Name')).toHaveFocus();
  });

  it('FM-P-1, W00.7: a taken name is shown at the field and the input stays', async () => {
    const { user } = await renderNew(withDefaults(1, 0));
    await user.type(text('Name'), 'milk');
    await user.type(text('Description'), 'Fresh');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(text('Name')).toHaveAccessibleDescription(/This name is already used/));
    expect(text('Description')).toHaveValue('Fresh');
    expect(text('Name')).toHaveFocus();
  });

  it('W00.7: "cancel" with input asks first, then leads back to the list', async () => {
    const { user, router } = await renderNew();
    await user.type(text('Name'), 'Rice');
    await user.click(button('Cancel'));
    const question = await screen.findByRole('alertdialog');
    const arrived = arrivalAt(router, '/products');
    await user.click(within(question).getAllByRole('button').at(-1) as HTMLElement);
    await arrived;
  });

  it('W00.7: a new product nobody has typed into is left without a question, defaults or not', async () => {
    const { user, router } = await renderNew(withDefaults(2, 3));
    const arrived = arrivalAt(router, '/products');
    await user.click(button('Cancel'));
    await arrived;
    expect(screen.queryByRole('alertdialog')).toBeNull();
  });

  it.each([
    { path: '/products/new', permissions: READER }, { path: '/products/1/copy', permissions: READER },
    { path: '/products/new', permissions: WRITE_ONLY }, { path: '/products/1/copy', permissions: WRITE_ONLY },
    { path: '/products/1', permissions: WRITE_ONLY },
  ])('Q-SEC-7: $path with only $permissions shows "no access" and requests nothing', async ({ path, permissions }) => {
    const { server } = await renderProducts(path, { permissions });
    expect(await screen.findByRole('heading', { level: 1, name: 'No access' })).toBeInTheDocument();
    expect(server.requestsTo('GET', '/api/v1/units')).toHaveLength(0);
  });
});

describe('the copy of a product (W04.7)', () => {
  it('W04.7: a new product with the same master data under its own name, without picture', async () => {
    const { user, posted, state, router } = await renderNew({}, '/products/1/copy');
    expect(await screen.findByRole('heading', { level: 1 })).toHaveTextContent('Copy of “Milk”');
    expect(screen.getByText(/not the picture, the barcodes or the stock/)).toBeInTheDocument();
    expect(text('Name')).toHaveValue('Milk (copy)');
    await replace(user, text('Name'), 'Oat milk');
    const arrived = arrivalAt(router, '/products/100');
    await user.click(button('Create'));
    await arrived;
    await screen.findByRole('heading', { level: 1, name: 'Oat milk' });
    expect(state.products[0]?.pictureFileId).toBe(7);
    const own = ['id', 'version', 'pictureFileId', 'stockEntries', 'labelText'];
    const master = Object.fromEntries(Object.entries(state.products[0]!).filter(([field]) => !own.includes(field)));
    expect(await posted()).toEqual({ ...master, name: 'Oat milk', useDefaults: false });
    const copy = state.products.at(-1)!;
    expect(copy).toMatchObject({ ...master, name: 'Oat milk', version: 0, stockEntries: 0 });
    expect(copy.pictureFileId).toBeUndefined();
    expect(copy.labelText).toBeUndefined(); // the label of the copy shows its own name (W04.8)
  });

  it.each(completeProducts())('W04.7: the copy of $name has every property of the source but name and label text',
    async (complete) => {
      const { user, posted, router } = await renderNew({ arrange: ({ products }) => {
        products.push(complete);
      } }, `/products/${complete.id}/copy`);
      const arrived = arrivalAt(router, '/products/100');
      await user.click(button('Create'));
      await arrived;
      await screen.findByRole('heading', { level: 1, name: `${complete.name} (copy)` });
      const own = ['id', 'version', 'stockEntries', 'labelText'];
      const master = Object.fromEntries(Object.entries(complete).filter(([field]) => !own.includes(field)));
      expect(await posted()).toEqual({ ...master, name: `${complete.name} (copy)`, useDefaults: false });
    });

  it.each([
    { german: false, field: 'Name', suffix: ' (copy)', create: 'Create' },
    { german: true, field: 'Name', suffix: ' (Kopie)', create: 'Anlegen' },
  ])('W04.7, FM-P-1: the name of a copy fits the limit: the source is shortened, "$suffix" stays',
    async ({ german, field, suffix, create }) => {
      const kept = 'x'.repeat(99 - suffix.length); // one place is left: half of the emoji would fit
      const long = `${kept}\u{1F951}rest`;
      const { user, state } = await renderProducts('/products/2/copy', { german, arrange: ({ products }) => {
        products[1]!.name = long;
      } });
      const name = `${kept}${suffix}`;
      await vi.waitFor(() => expect(text(field)).toHaveValue(name));
      await settle();
      await user.click(button(create));
      await vi.waitFor(() => expect(state.products.at(-1)?.name).toBe(name));
    });

  it('W04.7, FM-K-4: what the source has but a new product may not get is named at its field before saving', async () => {
    const { user, state, server, router } = await renderNew({ arrange: ({ products, stores, keys }) => {
      products[0]!.defaultStoreId = 4;
      products[0]!.keyIds = [81, 82];
      stores.stores[3]!.active = false;
      keys.keys.find(({ id }) => id === 81)!.active = false;
    } }, '/products/1/copy');
    await vi.waitFor(() => expect(choice('Default store')).toHaveDisplayValue('Café (inactive)'));
    await vi.waitFor(() => expect(choice('Default store')).toHaveAttribute('aria-invalid', 'true'));
    const tag = await screen.findByRole('checkbox', { name: 'Organic (inactive)' });
    await vi.waitFor(() => expect(tag).toHaveAttribute('aria-invalid', 'true'));
    await user.click(button('Create'));
    await settle();
    expect(server.requestsTo('POST', PRODUCTS_PATH)).toHaveLength(0);
    await user.click(tag);
    await user.selectOptions(choice('Default store'), 'No store');
    const arrived = arrivalAt(router, '/products/100');
    await user.click(button('Create'));
    await arrived;
    await screen.findByRole('heading', { level: 1, name: 'Milk (copy)' });
    expect(state.products.at(-1)).toMatchObject({ keyIds: [82] });
    expect(state.products.at(-1)?.defaultStoreId).toBeUndefined();
  });

  it('W04.7: "cancel" leads back to the source; a source that does not exist says so', async () => {
    const { user, router } = await renderNew({}, '/products/2/copy');
    const arrived = arrivalAt(router, '/products/2');
    await user.click(button('Cancel'));
    await arrived;
    await router.push('/products/999/copy');
    expect(await screen.findByRole('heading', { level: 1, name: 'Not found' })).toBeInTheDocument();
  });
});
