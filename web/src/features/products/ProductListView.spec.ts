import { screen, within } from '@testing-library/vue';
import { describe, expect, it, vi } from 'vitest';
import { arrivalAt, onPage, pageBecomes } from '@/test/events';
import { answerDeletion, chooseAction, expectReady, lastQuery, plain, rowsOf, sent } from '@/test/pageActions';
import {
  button, choice, expectFocusOnPage, optionsOf, READER, renderProducts, type ProductPageOptions,
} from '@/test/products/productPages';
import { completeProducts, PRODUCTS_PATH, sentOf } from '@/test/products/productsServer';

const table = (name = 'Products') => screen.getByRole('table', { name });
const names = () => within(table()).queryAllByRole('rowheader').map((cell) => plain(cell.textContent));

async function renderList(options: ProductPageOptions = {}) {
  const app = await renderProducts('/products', options);
  await onPage(() => screen.queryByRole('link', { name: 'Milk' }));
  return app;
}

describe('the list of products (W00.6, FM-P)', () => {
  it('W00.6, W00.2: the entry of the navigation shows the products by name with their tags as coloured marks (FM-K-4)',
    async () => {
      await renderList();
      expect(screen.getByRole('link', { name: 'Products' })).toHaveAttribute('aria-current', 'page');
      expect(names()).toEqual(['Cheese', 'Crème', 'Flour', 'Gouda', 'Milk', 'Salt']);
      expect(rowsOf(table())[4]).toEqual(['Milk', 'Frozen', 'Organic', 'Millilitre', '1,000 ml', 'Fridge', 'Yes']);
      const mark = within(table()).getByText('Organic');
      expect(mark).toHaveStyle({ backgroundColor: '#2E7D32' });
      expect(within(table()).getByRole('link', { name: 'Milk' })).toHaveAttribute('href', '/products/1');
    });

  it('W00.3, W00.6: the list in German', async () => {
    await renderList({ german: true });
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Lebensmittel');
    expect(rowsOf(table('Lebensmittel'))[4]).toEqual(
      ['Milk', 'Frozen', 'Organic', 'Millilitre', '1.000 ml', 'Fridge', 'Ja']);
  });

  it('W00.6, FM-K-4: every filter of the API narrows the list on the server', async () => {
    const { user, server } = await renderList();
    const queries = () => server.requestsTo('GET', PRODUCTS_PATH).map(({ url }) => new URL(url).searchParams);
    for (const [filter, option, parameter, value, shown] of [
      ['Active', 'Inactive only', 'active', 'false', ['Crème']],
      ['Product group', 'Bread', 'productGroupId', '2', ['Flour']],
      ['Tag', 'Organic', 'keyId', '81', ['Milk']],
      ['Default location', 'Pantry', 'locationId', '3', ['Flour']],
      ['Default store', 'ALDI', 'storeId', '1', ['Milk']],
      ['Track stock', 'Stock not tracked', 'stockTracked', 'false', ['Salt']],
      ['Level', 'With a parent product', 'topLevel', 'false', ['Gouda']],
      ['Parent product', 'Cheese', 'parentProductId', '3', ['Gouda']],
      ['Kind', 'Cooked dish', 'kind', 'DISH', []],
    ] as const) {
      await onPage(() => within(choice(filter)).queryByRole('option', { name: option }));
      await user.selectOptions(choice(filter), option);
      await pageBecomes(() => expect(names()).toEqual(shown));
      expect(queries().some((query) => query.get(parameter) === value)).toBe(true);
      await user.selectOptions(choice(filter), within(choice(filter)).getAllByRole('option')[0] as HTMLElement);
      await pageBecomes(() => expect(names()).toHaveLength(6));
    }
    expect(optionsOf('Product group')).toContain('Household (inactive)');
    await user.type(screen.getByRole('searchbox', { name: 'Search name' }), 'creme');
    await pageBecomes(() => expect(names()).toEqual(['Crème']));
  });

  it('W00.6, W00.7: filters whose choices could not be loaded are named; "try again" loads them', async () => {
    let fails = true;
    const { user, server } = await renderList({ arrange: (_state, fake) => {
      for (const path of ['/api/v1/stores', '/api/v1/locations', '/api/v1/product-groups', '/api/v1/key-types']) {
        const answer = fake.handlerFor('GET', path);
        fake.on('GET', path, (request) => (fails ? new Response('', { status: 503 }) : answer(request)));
      }
    } });
    expect(await screen.findByText('The choices of these filters could not be loaded: '
      + 'Product group, Tag, Default location, Default store')).toHaveAttribute('role', 'alert');
    expect(optionsOf('Default store')).toEqual(['All']);
    const parentReads = () => server.requestsTo('GET', PRODUCTS_PATH)
      .filter(({ url }) => new URL(url).searchParams.has('topLevel')).length;
    const before = parentReads();
    fails = false;
    await user.click(button('Try again'));
    await vi.waitFor(() => expect(optionsOf('Default store')).toContain('ALDI'));
    expect(optionsOf('Tag')).toContain('Organic');
    expect(screen.queryByText(/^The choices of these filters/)).toBeNull();
    expect(parentReads()).toBe(before); // what was loaded is not read again
    await expectFocusOnPage();
  });

  it('W00.6: every sortable column sorts by its own field of the API', async () => {
    const { user, server } = await renderList({ before: (fake) => {
      fake.views.set('products.list', { version: 0, content: { columns: { kind: true, defaultStore: true,
        stockTracked: true, parentProduct: true, createdAt: true } } });
    } });
    const fields = { 'Product group': 'productGroup', Kind: 'kind', 'Minimum stock': 'minStockAmount',
      'Default location': 'defaultLocation', 'Default store': 'defaultStore', 'Track stock': 'stockTracked',
      Active: 'active', Created: 'createdAt', Name: 'name' };
    const heads = within(table()).getAllByRole('columnheader').filter((head) => within(head).queryByRole('button'));
    expect(heads.map((head) => plain(head.textContent)).sort()).toEqual(Object.keys(fields).sort());
    for (const [head, field] of Object.entries(fields)) {
      await user.click(within(table()).getByRole('button', { name: head }));
      await vi.waitFor(() => expect(lastQuery(server, PRODUCTS_PATH).sort).toBe(`${field},asc`));
    }
  });

  it('W00.6: when a product was created is a column shown on demand, in the time zone of the installation', async () => {
    const { user } = await renderList({ before: (fake) => {
      fake.views.set('products.list', { version: 0, content: { columns: { createdAt: true } } });
    }, arrange: (state) => {
      state.createdAt = { 1: '2026-12-18T23:30:00Z' };
    } });
    expect(table()).toHaveTextContent(/12\/19\/2026, 12:30/);
    await user.click(within(table()).getByRole('button', { name: 'Created' }));
    await vi.waitFor(() => expect(names().at(-1)).toBe('Milk'));
  });

  it('W00.6: when a product was created is hidden at first', async () => {
    await renderList();
    expect(within(table()).queryByRole('columnheader', { name: 'Created' })).toBeNull();
  });

  it('W00.6: a column head sorts on the server; products without a value stand at the end', async () => {
    const { user } = await renderList();
    await user.click(within(table()).getByRole('button', { name: 'Default location' }));
    await vi.waitFor(() => expect(names().slice(0, 2)).toEqual(['Milk', 'Flour']));
  });

  it('W04.7, FM-P-8: an unused product is deleted from its row after a question', async () => {
    const { user, server } = await renderList();
    await chooseAction(user, table(), 'Flour', 'Delete');
    await answerDeletion(user, 'Flour');
    await vi.waitFor(() => expect(names()).not.toContain('Flour'));
    expect(server.requestsTo('DELETE', `${PRODUCTS_PATH}/2`)[0]?.headers.get('If-Match')).toBe('"0"');
    await expectFocusOnPage();
  });

  it('W04.7, FM-P-8: a product in use offers no "delete"; deactivating keeps everything else', async () => {
    const { user, server, state } = await renderList();
    await user.click(button('Actions for Milk'));
    await screen.findByRole('menuitem', { name: 'Deactivate' });
    expect(screen.queryByRole('menuitem', { name: 'Delete' })).toBeNull();
    await user.keyboard('{Escape}');
    const before = { ...state.products[0]! };
    await chooseAction(user, table(), 'Milk', 'Deactivate');
    await vi.waitFor(() => expect(rowsOf(table())[4]?.at(-1)).toBe('No'));
    expect(await sent(server.requestsTo('PUT', `${PRODUCTS_PATH}/1`)[0])).toMatchObject({ active: false, version: 0 });
    expect(state.products[0]).toEqual({ ...before, active: false, version: 1 });
    await expectFocusOnPage();
  });

  it('W04.7, FM-P-8: a product that came into use meanwhile stays, with the reason and "deactivate"', async () => {
    const { user, state } = await renderList();
    state.products[1]!.stockEntries = 1;
    await chooseAction(user, table(), 'Flour', 'Delete');
    await answerDeletion(user, 'Flour');
    const alert = (await screen.findByText('The product is in use and cannot be deleted. Deactivate it instead.'))
      .closest('[role="alert"]') as HTMLElement;
    await vi.waitFor(() => expectReady(within(alert).getByRole('button', { name: 'Deactivate' })));
    await user.click(within(alert).getByRole('button', { name: 'Deactivate' }));
    await vi.waitFor(() => expect(state.products[1]?.active).toBe(false));
    await expectFocusOnPage();
  });

  it.each(completeProducts())('W04.7: (de)activating $name in the list sends every other property as it was',
    async (complete) => {
      const { user, server } = await renderList({ arrange: ({ products }) => {
        products.push({ ...complete });
      } });
      await chooseAction(user, table(), complete.name, complete.active ? 'Deactivate' : 'Activate');
      const path = `${PRODUCTS_PATH}/${complete.id}`;
      await vi.waitFor(() => expect(server.requestsTo('PUT', path)).toHaveLength(1));
      expect(await sent(server.requestsTo('PUT', path)[0])).toEqual({ ...sentOf(complete), active: !complete.active });
    });

  it('W04.7: "copy" and "new" lead to their pages', async () => {
    const { user, router } = await renderList();
    const arrived = arrivalAt(router, '/products/2/copy');
    await chooseAction(user, table(), 'Flour', 'Copy');
    await arrived;
    await router.push('/products');
    await screen.findByRole('link', { name: 'Milk' });
    const arrivedNew = arrivalAt(router, '/products/new');
    await user.click(button('New product'));
    await arrivedNew;
  });

  it('Q-SEC-7: a reader sees the products without the actions that change them', async () => {
    await renderList({ permissions: READER });
    expect(screen.getByText(/^You can view the products\. Changing them needs the permission “/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'New product' })).toBeNull();
    expect(screen.queryByRole('button', { name: /^Actions for/ })).toBeNull();
  });
});
