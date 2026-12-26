import { screen, within } from '@testing-library/vue';
import { describe, expect, it, vi } from 'vitest';
import { plain, replace } from '@/test/pageActions';
import { button, optionsOf, READER, renderProduct, text, WRITER } from '@/test/products/productPages';
import { PRODUCTS_PATH } from '@/test/products/productsServer';

const facts = (name: string) => plain(screen.getByRole('region', { name: (title) => plain(title) === name }).textContent);
const MILK = 'Saved values for 1 Millilitre';

describe('the nutrition values of one stock unit (W04.2, FM-NU-5)', () => {
  it.each([['reader', READER], ['writer', WRITER]])('W04.2, FM-NU-5: a %s sees them below the table', async (_who, permissions) => {
    await renderProduct(1, 'Milk', { permissions });
    await vi.waitFor(() => expect(facts(MILK)).toContain('0.64'));
    expect(facts(MILK)).toContain('0.035');
    expect(facts(MILK)).toContain('Energy (kJ)3'); // of 0.64 kcal
  });

  it('W04.2, FM-NU-5: they follow a saved table, not the input', async () => {
    const { user } = await renderProduct(1, 'Milk');
    await vi.waitFor(() => expect(optionsOf('Stock unit')).toContain('Gram'));
    await vi.waitFor(() => expect(facts(MILK)).toContain('0.64'));
    await replace(user, text('Energy (kcal)'), '80');
    expect(facts(MILK)).toContain('0.64');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(facts(MILK)).toContain('0.8'));
  });

  it('W04.2, FM-NU-5: without a conversion it says so and leads to the conversions', async () => {
    const { user, router } = await renderProduct(1, 'Milk', { permissions: READER, arrange: ({ products }) => {
      products[0]!.stockUnitId = 8;
    } });
    const region = within(await screen.findByRole('region', { name: (title) => plain(title) === 'Saved values for 1 Piece' }));
    expect(await region.findByText(/no conversion from “Piece” to “Millilitre”/)).toBeInTheDocument();
    await user.click(region.getByRole('link', { name: 'Units & conversions of the product' }));
    await vi.waitFor(() => expect(router.currentRoute.value.query).toEqual({ tab: 'conversions' }));
  });

  it('W04.2: values too large are said in words', async () => {
    await renderProduct(1, 'Milk', { arrange: ({ products }) => {
      Object.assign(products[0]!.nutrition!, { refAmount: 0.0001, energyKcal: 99_999_999 });
    } });
    expect(await screen.findByText('The values are too large to be shown.')).toBeInTheDocument();
  });

  it('W04.2: a product without a table shows nothing and asks nothing', async () => {
    const { server } = await renderProduct(2, 'Flour', { permissions: READER });
    expect(screen.queryByRole('region', { name: /^Saved values/ })).not.toBeInTheDocument();
    expect(server.requestsTo('GET', `${PRODUCTS_PATH}/2/nutrition`)).toHaveLength(0);
  });

  it('W04.2, W00.7: a failure is said in place and tried again', async () => {
    let fails = true;
    const { user } = await renderProduct(1, 'Milk', { permissions: READER, arrange: (_state, server) => {
      const path = `${PRODUCTS_PATH}/1/nutrition`;
      const answer = server.handlerFor('GET', path);
      server.on('GET', path, (request) => (fails ? new Response('', { status: 503 }) : answer(request)));
    } });
    expect(await screen.findByText('The values for one stock unit could not be loaded.')).toBeInTheDocument();
    fails = false;
    await user.click(button('Try again'));
    await vi.waitFor(() => expect(facts(MILK)).toContain('0.64'));
  });
});
