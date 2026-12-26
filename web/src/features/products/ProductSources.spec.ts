import { screen, within } from '@testing-library/vue';
import { describe, expect, it, vi } from 'vitest';
import { arrivalAt } from '@/test/events';
import { settle } from '@/test/app';
import { problem } from '@/test/masterData/masterDataServer';
import { button, expectFocusOnPage, READER, renderProduct, renderProducts } from '@/test/products/productPages';
import { CHOCOLATE } from '@/test/products/lookupServer';
import { PRODUCTS_PATH } from '@/test/products/productsServer';

const TITLE = 'Taken over from barcode services';
const SOURCE = /\/lookup-source$/;
const block = (name = TITLE) => screen.findByRole('region', { name });
const missing = /where its data come from could not be recorded/;

describe('where the data of a product come from (D34 (b), FM-P-5)', () => {
  it('D34 (b): names service, date, barcode, page and licence of data and picture; the links tell nothing about us', async () => {
    await renderProduct(1, 'Milk', { permissions: READER, arrange: (_state, _server, lookup) => {
      lookup.sources.push({ productId: 1, code: CHOCOLATE });
      lookup.pictures.push({ productId: 1, code: CHOCOLATE });
    } });
    const [data, picture] = within(await block()).getAllByRole('listitem');
    expect(data).toHaveTextContent(new RegExp(`Open Food Facts, .*5.*2026.*barcode ${CHOCOLATE}`)); // the day of the installation
    const links = within(data!).getAllByRole('link');
    expect(links.map((link) => link.getAttribute('href')))
      .toEqual([`https://food.example.org/product/${CHOCOLATE}`, 'https://licences.example.org/odbl']);
    expect(links[1]).toHaveTextContent('ODbL 1.0');
    for (const link of [...links, ...within(picture!).getAllByRole('link')]) {
      expect(link).toHaveAttribute('rel', 'noopener noreferrer');
      expect(link).toHaveAttribute('target', '_blank');
    }
    expect(within(picture!).getByRole('link', { name: /CC BY-SA 3\.0/ })).toBeInTheDocument();
  });

  it('D34 (b): nothing is shown for a product without any', async () => {
    const { server } = await renderProduct(1, 'Milk');
    await vi.waitFor(() => expect(server.requestsTo('GET', `${PRODUCTS_PATH}/1/lookup-sources`)).toHaveLength(1));
    await settle();
    expect(screen.queryByText(TITLE)).toBeNull();
  });

  it('D34 (b), W00.7: what could not be loaded is loaded by "try again", also when there is nothing', async () => {
    let fails = true;
    const { user } = await renderProduct(1, 'Milk', { arrange: (_state, server) => {
      const path = `${PRODUCTS_PATH}/1/lookup-sources`;
      const answer = server.handlerFor('GET', path);
      server.on('GET', path, (request) => (fails ? new Response('', { status: 503 }) : answer(request)));
    } });
    await screen.findByText('Where data of this product come from could not be loaded.');
    fails = false;
    await user.click(button('Try again'));
    await vi.waitFor(() => expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull());
    await expectFocusOnPage();
  });

  it('D34 (b), W00.3: in German', async () => {
    await renderProduct(1, 'Milk', { german: true, arrange: (_state, _server, lookup) => {
      lookup.sources.push({ productId: 1, code: CHOCOLATE });
    } });
    expect(await block('Von Barcode-Diensten übernommen')).toHaveTextContent(/2026/);
  });
});

describe('the origin of a copy (W04.7, D34 (b))', () => {
  async function copy(options: Parameters<typeof renderProducts>[1] = {}) {
    const app = await renderProducts('/products/1/copy', { ...options, arrange(state, server, lookup) {
      lookup.sources.push({ productId: 1, code: CHOCOLATE });
      options.arrange?.(state, server, lookup);
    } });
    await vi.waitFor(() => expect(screen.getByRole('textbox', { name: 'Name' })).toHaveValue('Milk (copy)'));
    await settle();
    const arrived = arrivalAt(app.router, '/products/100');
    await app.user.click(button('Create'));
    await arrived;
    return app;
  }

  it('W04.7, D34 (b): the copy has the origin of the original, and shows it', async () => {
    const { server, lookup } = await copy();
    expect(await block()).toHaveTextContent('Open Food Facts');
    const [request] = server.requestsTo('PUT', `${PRODUCTS_PATH}/100/lookup-source`);
    expect(await request!.clone().json()).toEqual({ fromProductId: 1 });
    expect(lookup.sources).toEqual([{ productId: 1, code: CHOCOLATE }, { productId: 100, code: CHOCOLATE }]);
  });

  it('W04.7, W05.5: a failure is said on the page of the copy, which stays, and can be tried again there', async () => {
    let fails = true;
    const { user, lookup, state } = await copy({ arrange: (_state, server) => {
      const answer = server.handlerFor('PUT', `${PRODUCTS_PATH}/100/lookup-source`);
      server.on('PUT', SOURCE, (request) => (fails ? problem(409, 'CONCURRENT_MODIFICATION') : answer(request)));
    } });
    await screen.findByRole('heading', { level: 1, name: 'Milk (copy)' });
    expect(await screen.findByText(missing)).toBeInTheDocument();
    expect(state.products.at(-1)?.name).toBe('Milk (copy)');
    fails = false;
    await user.click(button('Try again'));
    await vi.waitFor(() => expect(lookup.sources).toHaveLength(2));
    await vi.waitFor(() => expect(screen.queryByText(missing)).toBeNull());
    expect(await block()).toHaveTextContent('Open Food Facts'); // shown without reloading the page
    await expectFocusOnPage();
  });

  it('W04.7: an original deleted meanwhile has nothing to give; the copy stays and it is said', async () => {
    const { state } = await copy({ arrange: (state_, server) => {
      const create = server.handlerFor('POST', PRODUCTS_PATH);
      server.on('POST', PRODUCTS_PATH, async (request) => {
        const answer = await create(request);
        state_.products.splice(0, 1);
        return answer;
      });
    } });
    expect(await screen.findByText(missing)).toBeInTheDocument();
    expect(state.products.at(-1)?.name).toBe('Milk (copy)');
  });
});
