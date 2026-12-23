import { screen, within } from '@testing-library/vue';
import { describe, expect, it, vi } from 'vitest';
import { settle } from '@/test/app';
import { holdAnswers, replace, sent } from '@/test/pageActions';
import {
  button, check, choice, expectFocusOnPage, optionsOf, READER, renderProducts, text, type ProductPageOptions,
} from '@/test/products/productPages';
import { defaultSettings, PRODUCTS_PATH } from '@/test/products/productsServer';

async function renderNew(options: ProductPageOptions = {}, path = '/products/new') {
  const app = await renderProducts(path, options);
  await vi.waitFor(() => expect(optionsOf('Stock unit')).toContain('Gram'));
  await settle();
  return { ...app, posted: () => sent(app.server.requestsTo('POST', PRODUCTS_PATH).at(-1)) };
}
const withDefaults = (unitId: number, locationId: number): ProductPageOptions =>
  ({ arrange: (_state, server) => void server.settings.push(...defaultSettings(unitId, locationId)) });

describe('a new product (FM-P-1, W04.2)', () => {
  it('FM-P-1: the form starts with the defaults of the settings; name and stock unit are enough', async () => {
    const { user, posted, router, state } = await renderNew(withDefaults(2, 3));
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('New product');
    await vi.waitFor(() => expect(choice('Stock unit')).toHaveDisplayValue('Kilogram'));
    expect(choice('Default location')).toHaveDisplayValue('Pantry');
    expect(check('Active')).toBeChecked();
    expect(check('Can be frozen')).toBeChecked();
    expect(screen.queryByLabelText('Upload a picture')).toBeNull();
    expect(screen.getByText('You can add a picture once the product has been created.')).toBeInTheDocument();
    await user.type(text('Name'), 'Rice');
    await user.selectOptions(choice('Default location'), 'No location');
    await user.click(button('Create'));
    await screen.findByRole('heading', { level: 1, name: 'Rice' });
    expect(router.currentRoute.value.path).toBe('/products/100');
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
    await user.click(button('Create'));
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
    await user.click(button('Create'));
    await vi.waitFor(() => expect(text('Name')).toHaveAccessibleDescription(/This name is already used/));
    expect(text('Description')).toHaveValue('Fresh');
    expect(text('Name')).toHaveFocus();
  });

  it('W00.7: "cancel" with input asks first, then leads back to the list', async () => {
    const { user, router } = await renderNew();
    await user.type(text('Name'), 'Rice');
    await user.click(button('Cancel'));
    const question = await screen.findByRole('alertdialog');
    await user.click(within(question).getAllByRole('button').at(-1) as HTMLElement);
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/products'));
  });

  it('W00.7: a new product nobody has typed into is left without a question, defaults or not', async () => {
    const { user, router } = await renderNew(withDefaults(2, 3));
    await user.click(button('Cancel'));
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/products'));
    expect(screen.queryByRole('alertdialog')).toBeNull();
  });

  it('Q-SEC-7: without the permission to change, a new product shows "no access"', async () => {
    await renderProducts('/products/new', { permissions: READER });
    expect(screen.queryByRole('textbox', { name: 'Name' })).toBeNull();
    expect(screen.queryByRole('button', { name: 'Create' })).toBeNull();
  });
});

describe('the copy of a product (W04.7)', () => {
  it('W04.7: a new product with the same master data under its own name, without picture', async () => {
    const { user, posted, state, router } = await renderNew({}, '/products/1/copy');
    expect(await screen.findByRole('heading', { level: 1 })).toHaveTextContent('Copy of “Milk”');
    expect(screen.getByText(/not the picture, the barcodes or the stock/)).toBeInTheDocument();
    expect(text('Name')).toHaveValue('Milk (copy)');
    await replace(user, text('Name'), 'Oat milk');
    await user.click(button('Create'));
    await screen.findByRole('heading', { level: 1, name: 'Oat milk' });
    expect(router.currentRoute.value.path).toBe('/products/100');
    expect(state.products[0]?.pictureFileId).toBe(7);
    const own = ['id', 'version', 'pictureFileId', 'stockEntries'];
    const master = Object.fromEntries(Object.entries(state.products[0]!).filter(([field]) => !own.includes(field)));
    expect(await posted()).toEqual({ ...master, name: 'Oat milk', useDefaults: false });
    const copy = state.products.at(-1)!;
    expect(copy).toMatchObject({ ...master, name: 'Oat milk', version: 0, stockEntries: 0 });
    expect(copy.pictureFileId).toBeUndefined();
  });

  it('W04.7, FM-K-4: what the source has but a new product may not get is named at its field before saving', async () => {
    const { user, state, server } = await renderNew({ arrange: ({ products, stores, keys }) => {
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
    await user.click(button('Create'));
    await screen.findByRole('heading', { level: 1, name: 'Milk (copy)' });
    expect(state.products.at(-1)).toMatchObject({ keyIds: [82] });
    expect(state.products.at(-1)?.defaultStoreId).toBeUndefined();
  });

  it('W04.7: "cancel" leads back to the source; a source that does not exist says so', async () => {
    const { user, router } = await renderNew({}, '/products/2/copy');
    await user.click(button('Cancel'));
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/products/2'));
    await router.push('/products/999/copy');
    expect(await screen.findByRole('heading', { level: 1, name: 'Not found' })).toBeInTheDocument();
  });
});
