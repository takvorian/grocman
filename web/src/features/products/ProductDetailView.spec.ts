import { screen, within } from '@testing-library/vue';
import { describe, expect, it, vi } from 'vitest';
import { defineComponent, h } from 'vue';
import { settle } from '@/test/app';
import { arrivalAt, pageBecomes, titleShown } from '@/test/events';
import { switchLanguage } from '@/test/languageSwitch';
import { answerDeletion, expectBusyWithFocus, expectReady, holdAnswers, lastQuery, plain, replace, sent } from '@/test/pageActions';
import {
  button, check, choice, expectFocusOnPage, optionsOf, READER, renderProduct, renderProducts, section, text, WRITER,
} from '@/test/products/productPages';
import { completeProducts, PRODUCTS_PATH, sentOf } from '@/test/products/productsServer';
import { PRODUCT_TABS, type ProductTab } from './productTabs';

/** The fields are complete once the choices are loaded. */
async function choicesLoaded(): Promise<void> {
  await pageBecomes(() => expect(optionsOf('Stock unit')).toContain('Gram'));
  await pageBecomes(() => expect(optionsOf('Parent product').length).toBeGreaterThan(2));
  await pageBecomes(() => expect(check('Organic')).toBeInTheDocument());
  await settle();
}

async function edit(...page: Parameters<typeof renderProduct>) {
  const app = await renderProduct(...page);
  await choicesLoaded();
  return { ...app, lastPut: () => sent(app.server.requestsTo('PUT', app.path).at(-1)) };
}

describe('the page of a product (W04.1)', () => {
  it('W04.1, W00.1: name, tags, the tabs with the number of their entries and the path to the page', async () => {
    await renderProduct(1, 'Milk');
    await vi.waitFor(() => expect(screen.getAllByRole('tab').map((tab) => plain(tab.textContent)))
      .toEqual(['Master data', 'Units & conversions (1)', 'Barcodes (2)', 'State changes (0)', 'Prices', 'QR code']));
    expect(screen.getByRole('tab', { selected: true })).toHaveTextContent('Master data');
    expect(within(screen.getByRole('list', { name: 'Tags' })).getByText('Organic')).toHaveStyle({ backgroundColor: '#2E7D32' });
    const path = within(screen.getByRole('navigation', { name: 'Path' }));
    expect(path.getByText('Master data')).toBeInTheDocument();
    expect(path.getByText('Products')).toBeInTheDocument();
    expect(path.getAllByRole('listitem').map((entry) => plain(entry.textContent)))
      .toEqual(['Master data', 'Products', 'Milk']); // W00.2: the name in place of "Product"
    expect(screen.getByRole('link', { name: 'Products' })).toHaveClass('app-nav__link--active');
  });

  it('W04.1: a further tab is one entry of the table; its number is shown, the tab stands in the address, input stays',
    async () => {
      const tabs = PRODUCT_TABS as unknown as ProductTab[];
      tabs.push({ name: 'test', label: PRODUCT_TABS[0].label, count: ({ usage }) => usage.stockEntries,
        component: defineComponent({ props: { product: { type: Object, required: true }, page: { type: Object, required: true } },
          setup: ({ product }) => () => h('p', `Tab of ${product.name}`) }) });
      try {
        const { user, router } = await edit(1, 'Milk');
        await user.type(text('Description'), ' 1 l');
        await user.click(screen.getByRole('tab', { name: 'Master data (2)' }));
        expect(await screen.findByText('Tab of Milk')).toBeInTheDocument();
        expect(router.currentRoute.value.query).toEqual({ tab: 'test' });
        await user.keyboard('{Home}{Enter}');
        await vi.waitFor(() => expect(text('Description')).toHaveValue('Whole milk 1 l'));
        expect(router.currentRoute.value.query).toEqual({});
        await router.push('/products/1?tab=unknown');
        expect(screen.getAllByRole('tab')[0]).toHaveAttribute('aria-selected', 'true');
      } finally {
        tabs.pop();
      }
    });

  it('W04.1, FM-P-4: the numbers in the tabs follow a saved product: without a package unit the conversion goes', async () => {
    const { user } = await edit(1, 'Milk');
    const label = () => plain(screen.getAllByRole('tab')[1]?.textContent);
    await vi.waitFor(() => expect(label()).toBe('Units & conversions (1)'));
    await user.selectOptions(choice('Purchase unit'), 'Kilogram');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(label()).toBe('Units & conversions (0)'));
  });

  it('W04.1, W00.7: a product that does not exist says so', async () => {
    await renderProducts('/products/999');
    expect(await titleShown('Not found')).toBeInTheDocument();
  });

  it('W04.1, W00.7: a product that cannot be loaded says so and is loaded by "try again"', async () => {
    let fails = true;
    const { user } = await renderProducts('/products/2', { arrange: (_state, server) => {
      const path = `${PRODUCTS_PATH}/2`;
      const answer = server.handlerFor('GET', path);
      server.on('GET', path, (request) => (fails ? new Response('', { status: 503 }) : answer(request)));
    } });
    await titleShown('Could not be loaded');
    fails = false;
    await user.click(button('Try again'));
    expect(await titleShown('Flour')).toBeInTheDocument();
    await expectFocusOnPage();
  });

  it('W04.1, W00.7: a late answer about the product left behind does not reach the next one', async () => {
    const [stew, vinegar] = completeProducts();
    const answers = holdAnswers('GET', `${PRODUCTS_PATH}/7`);
    const { router } = await renderProducts('/products/7', { arrange: ({ products }, server) => {
      products.push(stew, vinegar);
      answers.before(server);
    } });
    await router.push('/products/8');
    await titleShown('Vinegar');
    answers.open();
    await settle();
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Vinegar');
    expect(text('Name')).toHaveValue('Vinegar');
  });
});

describe('the master data of a product (W04.2)', () => {
  it('W04.2, FM-P-1: every field of the product by group', async () => {
    await edit(1, 'Milk');
    expect(text('Name')).toHaveValue('Milk');
    expect(choice('Product group')).toHaveDisplayValue('Frozen');
    expect(choice('Parent product')).toHaveDisplayValue('None');
    expect(check('Organic')).toBeChecked();
    expect(check('Basic supply')).not.toBeChecked();
    expect(section('Quantities & purchase').getByRole('combobox', { name: 'Purchase unit' })).toHaveDisplayValue('Package');
    expect(text('Minimum stock (ml)')).toHaveValue('1000');
    expect(choice('Default store')).toHaveDisplayValue('ALDI');
    expect(section('Storage').getByRole('combobox', { name: 'Default location' })).toHaveDisplayValue('Fridge');
    expect(choice('Type of the due date')).toHaveDisplayValue('Use by');
    expect(text('Days after opening')).toHaveValue('3');
    expect(choice('To be chilled from')).toHaveDisplayValue('Days before the due date');
    expect(text('Days for chilling')).toHaveValue('2');
    expect(section('Nutrition').getByRole('textbox', { name: 'Fat (g)' })).toHaveValue('3.5');
  });

  it('W04.2, FM-CT-1: saving sends every property with the version, also those without a field; the focus stays', async () => {
    const { user, lastPut, stored } = await edit(1, 'Milk');
    const before = { ...stored() };
    await replace(user, text('Name'), ' Whole milk ');
    await user.selectOptions(choice('Default container type'), 'Clip jar 1 l');
    await user.type(text('Tare (g)'), '345.5');
    await user.click(check('Basic supply'));
    await user.click(button('Save'));
    await titleShown('Whole milk');
    expect(await lastPut()).toMatchObject({ version: 0, name: 'Whole milk', kind: 'FOOD', labelText: 'Milk 3.5',
      defaultContainerTypeId: 1, tareWeight: 345.5, keyIds: [81, 82] });
    expect(stored()).toEqual({ ...before, name: 'Whole milk', defaultContainerTypeId: 1, tareWeight: 345.5,
      keyIds: [81, 82], version: 1 });
    await settle();
    expect(button('Save')).toHaveFocus();
  });

  it.each(completeProducts())('W04.2: saving $name sends every other property as it was', async (complete) => {
    const { user, lastPut } = await edit(complete.id, complete.name, { arrange: ({ products }) => {
      products.push({ ...complete });
    } });
    await replace(user, text('Description'), 'Changed');
    await user.click(button('Save'));
    await vi.waitFor(async () => expect(await lastPut()).toEqual({ ...sentOf(complete), description: 'Changed' }));
  });

  it('FM-P-1: a name has at most 100 characters, a description 2,000; more is said at the field and not sent', async () => {
    const { user, server, path, stored } = await edit(2, 'Flour');
    const enter = async (name: string, characters: number) => {
      await user.clear(text(name));
      await user.click(text(name));
      await user.paste('x'.repeat(characters));
    };
    await enter('Name', 101);
    await enter('Description', 2001);
    await user.click(button('Save'));
    await vi.waitFor(() => expect(text('Name')).toHaveAccessibleDescription(/At most 100 characters/));
    expect(text('Description')).toHaveAccessibleDescription(/At most 2,000 characters/);
    expect(server.requestsTo('PUT', path)).toHaveLength(0);
    await enter('Name', 100);
    await enter('Description', 2000);
    await user.click(button('Save'));
    await vi.waitFor(() => expect(stored()).toMatchObject({ name: 'x'.repeat(100), description: 'x'.repeat(2000) }));
  });

  it('W04.2, W00.7: saving without a change changes nothing', async () => {
    const { user, stored } = await edit(1, 'Milk');
    const before = JSON.stringify(stored());
    await user.click(button('Save'));
    await settle();
    expect(JSON.stringify(stored())).toBe(before);
  });

  it('W04.2, W00.7: wrong amounts and days are said at their fields and not sent', async () => {
    const { user, server, path } = await edit(1, 'Milk');
    await user.type(text('Quick consumption (ml)'), '0');
    await replace(user, text('Days after opening'), '1.5');
    await replace(user, text('Days for chilling'), '40000');
    await user.type(text('Tare (g)'), '-1');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(text('Quick consumption (ml)')).toHaveAccessibleDescription(/greater than 0/));
    for (const name of ['Days after opening', 'Days for chilling', 'Tare (g)']) {
      expect(text(name)).toHaveAttribute('aria-invalid', 'true');
    }
    expect(text('Quick consumption (ml)')).toHaveFocus();
    expect(server.requestsTo('PUT', path)).toHaveLength(0);
  });

  it('FM-P-1, W00.7: a taken name is shown at the field', async () => {
    const { user } = await edit(2, 'Flour');
    await replace(user, text('Name'), 'MILK');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(text('Name')).toHaveAccessibleDescription(/This name is already used/));
    expect(text('Name')).toHaveFocus();
  });

  it('W00.7: a product changed by someone else is not overwritten; "reload" shows the current one', async () => {
    const { user, stored } = await edit(2, 'Flour');
    Object.assign(stored(), { name: 'Rye flour', version: 4 });
    await user.type(text('Description'), 'x');
    await user.click(button('Save'));
    await user.click(await screen.findByRole('button', { name: 'Reload' }));
    await titleShown('Rye flour');
    await vi.waitFor(() => expect(text('Description')).toHaveValue(''));
    expect(stored().description).toBeUndefined();
    await expectFocusOnPage();
  });

  it('FM-P-3: a product whose stock is not tracked has no minimum stock', async () => {
    const { user, lastPut } = await edit(1, 'Milk');
    await user.click(check('Track stock'));
    expect(screen.queryByRole('textbox', { name: /^Minimum stock/ })).toBeNull();
    await user.click(button('Save'));
    await vi.waitFor(async () => expect(await lastPut()).toMatchObject({ stockTracked: false }));
    expect(await lastPut()).not.toHaveProperty('minStockAmount');
  });

  it('W00.7: unsaved input is asked about before the page is left, "cancel" takes it back', async () => {
    const { user, router } = await edit(2, 'Flour');
    await user.type(text('Description'), 'Fine');
    await user.click(screen.getByRole('link', { name: 'Products' }));
    const question = await screen.findByRole('alertdialog');
    await user.click(within(question).getAllByRole('button')[0] as HTMLElement);
    await settle();
    expect(router.currentRoute.value.path).toBe('/products/2');
    await user.click(button('Cancel'));
    expect(text('Description')).toHaveValue('');
    const arrived = arrivalAt(router, '/products');
    await user.click(screen.getByRole('link', { name: 'Products' }));
    await arrived;
  });

  it('W04.2, W00.3: the page in German with German numbers', async () => {
    await renderProduct(1, 'Milk', { german: true });
    expect(await screen.findByRole('region', { name: 'Mengen & Einkauf' })).toBeInTheDocument();
    expect(text('Fett (g)')).toHaveValue('3,5');
    expect(choice('Art der Fälligkeit')).toHaveDisplayValue('Verbrauchsdatum');
    expect(text('Brennwert (kcal)')).toHaveAccessibleDescription('= 268 kJ');
  });

  it('Q-SEC-7: a reader sees the master data as text and nothing to change them', async () => {
    const { server } = await renderProduct(1, 'Milk', { permissions: READER, arrange: (state) => {
      state.createdAt = { 1: '2026-12-16T23:30:00Z' };
    } });
    expect(screen.getByText(/^You can view the products\./)).toBeInTheDocument();
    const facts = (name: string) => plain(screen.getByRole('region', { name }).textContent).replace(/\s+/g, ' ');
    expect(facts('General')).toMatch(/Name ?Milk.*Description ?Whole milk/);
    expect(facts('General')).toMatch(/Can be frozen ?\w+ ?Created ?12\/17\/2026, 12:30/); // in the zone of the installation
    expect(facts('Quantities & purchase')).toMatch(/Minimum stock ?1,000 ml/);
    expect(facts('Shelf life')).toMatch(/Days after opening ?3/);
    expect(facts('Nutrition')).toMatch(/Values for ?100 ml.*Energy \(kJ\) ?268/);
    expect(screen.queryByRole('textbox')).toBeNull();
    expect(screen.queryByRole('checkbox')).toBeNull();
    for (const name of ['Save', 'Copy', 'Delete', 'Deactivate', 'Remove picture']) {
      expect(screen.queryByRole('button', { name })).toBeNull();
    }
    expect(server.requestsTo('GET', '/api/v1/units')).toHaveLength(0);
  });
});

describe('what a product refers to (W04.2, FM-P-2, FM-K-4)', () => {
  it('FM-P-1: inactive records are offered only where the product has them', async () => {
    const { user, lastPut } = await edit(2, 'Flour', { arrange: ({ products }) => {
      products[1]!.productGroupId = 4;
    } });
    expect(choice('Product group')).toHaveDisplayValue('Household (inactive)');
    expect(optionsOf('Stock unit')).not.toContain('Pinch (inactive)');
    await user.click(button('Save'));
    await vi.waitFor(async () => expect(await lastPut()).toMatchObject({ productGroupId: 4 }));
    expect(choice('Product group')).not.toHaveAttribute('aria-invalid');
  });

  it('FM-P-1, W00.7: a record deactivated meanwhile (REFERENCE_INACTIVE) is read again and named; the input stays',
    async () => {
      const { user, state, stored } = await edit(2, 'Flour');
      await user.type(text('Description'), 'Fine');
      await user.selectOptions(choice('Default store'), 'REWE');
      state.stores.stores[1]!.active = false;
      await user.click(button('Save'));
      await vi.waitFor(() => expect(choice('Default store')).toHaveDisplayValue('REWE (inactive)'));
      await vi.waitFor(() => expect(choice('Default store')).toHaveAccessibleDescription(/no longer available/));
      expect(text('Description')).toHaveValue('Fine');
      await expectFocusOnPage();
      await user.selectOptions(choice('Default store'), 'Market');
      expect(optionsOf('Default store')).not.toContain('REWE (inactive)');
      await user.click(button('Save'));
      await vi.waitFor(() => expect(stored()).toMatchObject({ defaultStoreId: 3, description: 'Fine' }));
    });

  it('FM-P-1, W00.7: a record deleted meanwhile (UNKNOWN_ID, UNIT_UNKNOWN) stays named until another one is chosen',
    async () => {
      const { user, state } = await edit(2, 'Flour');
      await user.selectOptions(choice('Consume location'), 'Freezer');
      await user.selectOptions(choice('Consume unit'), 'Tablespoon');
      state.locations.locations.splice(1, 1);
      state.locations.units.units = state.locations.units.units.filter(({ id }) => id !== 5);
      await user.click(button('Save'));
      await vi.waitFor(() => expect(choice('Consume location')).toHaveDisplayValue('Freezer (no longer available)'));
      await vi.waitFor(() => expect(choice('Consume unit')).toHaveDisplayValue('Tablespoon (no longer available)'));
      expect(choice('Consume unit')).toHaveAttribute('aria-invalid', 'true');
      await user.selectOptions(choice('Consume unit'), 'As the stock unit');
      expect(choice('Consume unit')).not.toHaveAttribute('aria-invalid');
    });

  it('FM-K-4: a tag switched off meanwhile is named and refused at the tags; without it the product is saved', async () => {
    const { user, state, stored } = await edit(2, 'Flour');
    await user.click(check('Organic'));
    state.keys.keys.find(({ id }) => id === 81)!.active = false;
    await user.click(button('Save'));
    const tag = await screen.findByRole('checkbox', { name: 'Organic (inactive)' });
    expect(tag).toBeChecked();
    await vi.waitFor(() => expect(tag).toHaveAccessibleDescription(/A chosen tag is no longer available/));
    await user.click(tag);
    await user.click(check('Basic supply'));
    await user.click(button('Save'));
    await vi.waitFor(() => expect(stored().keyIds).toEqual([82]));
  });

  it('FM-P-2: only products without a parent are offered as parent, never the product itself', async () => {
    const { server } = await edit(3, 'Cheese');
    expect(optionsOf('Parent product')).toEqual(['None', 'Flour', 'Milk', 'Salt']);
    expect(lastQuery(server, PRODUCTS_PATH)).toMatchObject({ topLevel: 'true' });
  });

  it('FM-P-2: one level only: the server\'s refusal stands at the parent', async () => {
    const { user, state } = await edit(3, 'Cheese');
    await user.selectOptions(choice('Parent product'), 'Flour');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(choice('Parent product')).toHaveAttribute('aria-invalid', 'true'));
    expect(choice('Parent product')).toHaveFocus();
    expect(state.products[2]?.parentProductId).toBeUndefined();
  });

  it('FM-P-2: a parent that got one itself meanwhile is no longer offered', async () => {
    const { user, state } = await edit(5, 'Salt');
    await user.selectOptions(choice('Parent product'), 'Flour');
    state.products[1]!.parentProductId = 3;
    await user.click(button('Save'));
    await vi.waitFor(() => expect(choice('Parent product')).toHaveDisplayValue('Flour (no longer available)'));
  });

  it('W00.7: choices that could not be loaded say so and are loaded by "try again"', async () => {
    let fails = true;
    const { user } = await renderProduct(2, 'Flour', { arrange: (_state, server) => {
      const answer = server.handlerFor('GET', '/api/v1/stores');
      server.on('GET', '/api/v1/stores', (request) => (fails ? new Response('', { status: 503 }) : answer(request)));
    } });
    expect(await screen.findByText('The choices for “Default store” could not be loaded.')).toBeInTheDocument();
    fails = false;
    await user.click(button('Try again'));
    await vi.waitFor(() => expect(optionsOf('Default store')).toContain('ALDI'));
    expect(choice('Default store')).toHaveFocus();
  });

  it('FM-K-4: without any tag the page says so', async () => {
    await renderProduct(2, 'Flour', { arrange: ({ keys }) => {
      keys.keys = keys.keys.filter(({ keyType }) => keyType.id !== 8);
    } });
    expect(await screen.findByText(/^There are no tags yet/)).toBeInTheDocument();
  });
});

describe('the shelf life of a product (D35, FM-CH-1)', () => {
  it('D35: "never expires" hides the days and does not send them; a chill mode counted from the due date is refused',
    async () => {
      const { user, stored } = await edit(1, 'Milk');
      await user.click(check('Never expires'));
      expect(screen.queryByRole('textbox', { name: 'Days after opening' })).toBeNull();
      await vi.waitFor(() => expect(choice('To be chilled from')).toHaveAccessibleDescription(/no due date to count from/));
      await user.click(button('Save'));
      expect(choice('To be chilled from')).toHaveFocus();
      expect(stored().neverExpires).toBe(false);
      await user.selectOptions(choice('To be chilled from'), 'Days after the purchase');
      expect(optionsOf('To be chilled from')).toHaveLength(2);
      await user.click(button('Save'));
      await vi.waitFor(() => expect(stored()).toMatchObject({ neverExpires: true, chillMode: 'DAYS_AFTER_PURCHASE',
        chillDays: 2 }));
      expect(stored().defaultDueDays).toBeUndefined();
      expect(stored().dueDaysAfterOpen).toBeUndefined();
    });

  it('D35: taking it back before saving brings the days back', async () => {
    const { user } = await edit(1, 'Milk');
    await user.click(check('Never expires'));
    await user.click(check('Never expires'));
    expect(text('Days after opening')).toHaveValue('3');
    await vi.waitFor(() => expect(choice('To be chilled from')).not.toHaveAttribute('aria-invalid'));
  });

  it('D35: a product that never expired gets days again', async () => {
    const { user, stored } = await edit(5, 'Salt');
    expect(optionsOf('To be chilled from')).toEqual(['No', 'Days after the purchase']);
    await user.click(check('Never expires'));
    await user.type(text('Days after the purchase'), '30');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(stored()).toMatchObject({ neverExpires: false, defaultDueDays: 30 }));
  });

  it('FM-CH-1: a chill mode needs its days; without one they are not sent', async () => {
    const { user, stored } = await edit(2, 'Flour');
    await user.selectOptions(choice('To be chilled from'), 'Days before the due date');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(text('Days for chilling')).toHaveFocus());
    await user.type(text('Days for chilling'), '5');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(stored()).toMatchObject({ chillMode: 'DAYS_BEFORE_DUE', chillDays: 5 }));
    await user.selectOptions(choice('To be chilled from'), 'No');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(stored().chillMode).toBe('NONE'));
    expect(stored().chillDays).toBeUndefined();
  });
});

describe('the nutrition table of a product (FM-NU)', () => {
  it('FM-NU-1: kJ is what the server computed from the saved kcal, never a guess of the page', async () => {
    const { user } = await edit(1, 'Milk');
    const energy = text('Energy (kcal)');
    expect(energy).toHaveAccessibleDescription('= 268 kJ');
    await replace(user, energy, '155');
    expect(energy).toHaveAccessibleDescription('kJ are calculated when you save.');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(energy).toHaveAccessibleDescription('= 649 kJ'));
    await user.clear(energy);
    expect(energy).not.toHaveAccessibleDescription();
  });

  it('FM-NU-1, FM-NU-2: empty values are left out as unknown; without a reference the server takes 100 g', async () => {
    const { user, lastPut } = await edit(2, 'Flour');
    await user.type(text('Energy (kcal)'), '340');
    await user.type(text('Fibre (g)'), '0');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(text('Reference amount')).toHaveValue('100'));
    expect(choice('Unit of the reference amount')).toHaveDisplayValue('Gram');
    expect((await lastPut() as { nutrition: unknown }).nutrition).toEqual({ energyKcal: 340, fibre: 0 });
  });

  it('FM-NU-2: values can apply to any unit, also one package', async () => {
    const { user, stored } = await edit(1, 'Milk');
    await replace(user, text('Reference amount'), '1');
    await user.selectOptions(choice('Unit of the reference amount'), 'Package');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(stored().nutrition).toMatchObject({ refAmount: 1, refUnitId: 4 }));
  });

  it('FM-NU-1: a table with every value cleared is removed', async () => {
    const { user, stored } = await edit(2, 'Flour', { arrange: ({ products }) => {
      products[1]!.nutrition = { refAmount: 100, refUnitId: 1, fat: 1 };
    } });
    await user.clear(text('Fat (g)'));
    await user.click(button('Save'));
    await vi.waitFor(() => expect(stored().nutrition).toBeUndefined());
  });

  it('FM-NU-1: a reference amount without any value is no table: none is stored', async () => {
    const { user, lastPut } = await edit(2, 'Flour');
    await user.type(text('Reference amount'), '100');
    await user.selectOptions(choice('Unit of the reference amount'), 'Gram');
    await user.click(button('Save'));
    await vi.waitFor(async () => expect(await lastPut()).toBeDefined());
    expect(await lastPut()).not.toHaveProperty('nutrition');
    await vi.waitFor(() => expect(text('Reference amount')).toHaveValue(''));
  });

  it('FM-NU-1, Q-SEC-7: a reader sees no table where only the reference amount is stored', async () => {
    await renderProduct(2, 'Flour', { permissions: READER, arrange: ({ products }) => {
      products[1]!.nutrition = { refAmount: 100, refUnitId: 1 };
    } });
    expect(screen.getByRole('region', { name: 'General' })).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Nutrition' })).toBeNull();
  });

  it('FM-NU-4: implausible values are saved; the server\'s warnings follow the language and go with the next input',
    async () => {
      const { user, server, stored } = await edit(2, 'Flour');
      await user.type(text('Fat (g)'), '60');
      await user.type(text('of which saturates (g)'), '61');
      await user.type(text('Carbohydrates (g)'), '50');
      await user.click(button('Save'));
      const warning = await screen.findByText('The saved values look implausible. Please check them; values on labels are rounded.');
      expect(stored().nutrition).toMatchObject({ fat: 60, saturatedFat: 61 });
      const status = warning.closest('[role="status"]') as HTMLElement;
      expect(within(status).getAllByRole('listitem')).toHaveLength(2);
      expect(text('Fat (g)')).not.toHaveAttribute('aria-invalid');
      await switchLanguage(server, user, 'Deutsch');
      expect(await screen.findByText(/^Die gespeicherten Werte wirken unplausibel/)).toBeInTheDocument();
      await user.type(text('Fett (g)'), '1');
      expect(screen.queryByText(/^Die gespeicherten Werte wirken unplausibel/)).toBeNull();
    });
});

describe('deleting a product (W04.7, FM-P-8)', () => {
  it('W04.7: an unused product is deleted after a question, also with input; the list follows', async () => {
    const { user, server, router, path } = await edit(2, 'Flour');
    await user.type(text('Description'), 'x');
    await user.click(button('Delete'));
    const arrived = arrivalAt(router, '/products');
    await answerDeletion(user, 'Flour');
    await arrived;
    await screen.findByRole('link', { name: 'Milk' });
    expect(screen.queryByRole('link', { name: 'Flour' })).toBeNull();
    expect(server.requestsTo('DELETE', path)[0]?.headers.get('If-Match')).toBe('"0"');
    expect(screen.queryByRole('alertdialog')).toBeNull();
    await expectFocusOnPage();
  });

  it('W04.7, FM-P-8: a product in use offers "deactivate" in place of "delete"', async () => {
    const { user, stored } = await edit(1, 'Milk');
    expect(screen.queryByRole('button', { name: 'Delete' })).toBeNull();
    await user.type(text('Description'), ' 1 l');
    await user.click(button('Deactivate'));
    await screen.findByText('Inactive');
    expect(stored()).toMatchObject({ active: false, description: 'Whole milk' });
    expect(check('Active')).not.toBeChecked();
    expect(text('Description')).toHaveValue('Whole milk 1 l');
    await expectFocusOnPage();
    await vi.waitFor(() => expectReady(button('Save')));
    await user.click(button('Save'));
    await vi.waitFor(() => expect(stored()).toMatchObject({ active: false, description: 'Whole milk 1 l', version: 2 }));
  });

  it('W04.7, FM-P-8: a deletion refused because the product came into use offers to deactivate it', async () => {
    const { user, stored } = await edit(2, 'Flour');
    stored().stockEntries = 1;
    await user.click(button('Delete'));
    await answerDeletion(user, 'Flour');
    const alert = (await screen.findByText('The product is in use and cannot be deleted. Deactivate it instead.'))
      .closest('[role="alert"]') as HTMLElement;
    await vi.waitFor(() => expectReady(within(alert).getByRole('button', { name: 'Deactivate' })));
    await user.click(within(alert).getByRole('button', { name: 'Deactivate' }));
    await vi.waitFor(() => expect(stored().active).toBe(false));
    await vi.waitFor(() => expect(screen.queryByText(/^The product is in use/)).toBeNull());
    await expectFocusOnPage();
  });

  it('W04.7: deactivating sends every other property as it was', async () => {
    const [stew] = completeProducts();
    const { user, server, path } = await edit(stew.id, stew.name, { arrange: ({ products }) => {
      products.push({ ...stew, stockEntries: 1 });
    } });
    await user.click(button('Deactivate'));
    await vi.waitFor(() => expect(server.requestsTo('PUT', path)).toHaveLength(1));
    expect(await sent(server.requestsTo('PUT', path)[0])).toEqual({ ...sentOf(stew), active: false });
  });

  it('Q-UX-1, W04.7: while the product is deactivated its button is busy and has the focus; other actions only block it', async () => {
    const held = holdAnswers('PUT', `${PRODUCTS_PATH}/1`);
    const { user, server, path, stored } = await edit(1, 'Milk', { before: held.before });
    await user.type(text('Description'), ' 1 l');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(server.requestsTo('PUT', path)).toHaveLength(1));
    expect(button('Deactivate')).toBeDisabled();
    expect(button('Deactivate')).not.toHaveAttribute('aria-busy');
    held.open();
    await vi.waitFor(() => expectReady(button('Deactivate')));
    const again = holdAnswers('PUT', path);
    again.before(server);
    await user.click(button('Deactivate'));
    await vi.waitFor(() => expect(server.requestsTo('PUT', path)).toHaveLength(2));
    await settle();
    expectBusyWithFocus(button('Deactivate'));
    await user.click(button('Deactivate'));
    again.open();
    await vi.waitFor(() => expect(stored().active).toBe(false));
    expect(server.requestsTo('PUT', path)).toHaveLength(2);
    await expectFocusOnPage();
  });

  it('W04.7, W00.7: someone else changed the product under a form with input: the refusal says so, the next try succeeds',
    async () => {
      const { user, stored } = await edit(1, 'Milk');
      await user.type(text('Description'), ' 1 l');
      Object.assign(stored(), { tareWeight: 5, pictureFileId: 9, version: 4 });
      await user.click(button('Deactivate'));
      const message = await screen.findByText(/^The product was not changed: someone else has changed it/);
      expect(message).not.toHaveTextContent(/list|entries/);
      expect(stored().active).toBe(true);
      // the page read the product again: its picture is the current one, the input stays
      await vi.waitFor(() => expect(screen.getByRole('img')).toHaveAttribute('src', '/api/v1/files/9'));
      expect(text('Description')).toHaveValue('Whole milk 1 l');
      await user.click(button('Deactivate'));
      await screen.findByText('Inactive');
      expect(stored()).toMatchObject({ active: false, tareWeight: 5, version: 5 });
      expect(screen.queryByText(/^The product was not changed/)).toBeNull();
      expect(screen.queryByRole('button', { name: 'Deactivate' })).toBeNull();
      expect(text('Description')).toHaveValue('Whole milk 1 l');
      await expectFocusOnPage();
      await vi.waitFor(() => expectReady(button('Save')));
      await user.click(button('Save')); // the form is of the state before: it must not replace the other change unseen
      await user.click(await screen.findByRole('button', { name: 'Reload' }));
      await vi.waitFor(() => expect(text('Tare (g)')).toHaveValue('5'));
      expect(check('Active')).not.toBeChecked();
    });

  it('W04.7, W00.7: "reload" of the form takes the refusal of an action away, too', async () => {
    const { user, stored } = await edit(1, 'Milk');
    await user.type(text('Description'), ' 1 l');
    Object.assign(stored(), { tareWeight: 5, version: 4 });
    await user.click(button('Deactivate'));
    await screen.findByText(/^The product was not changed/);
    await vi.waitFor(() => expectReady(button('Save')));
    await user.click(button('Save'));
    await user.click(await screen.findByRole('button', { name: 'Reload' }));
    await vi.waitFor(() => expect(text('Tare (g)')).toHaveValue('5'));
    await vi.waitFor(() => expect(screen.queryByText(/^The product was not changed/)).toBeNull());
    await expectFocusOnPage();
  });

  it('W04.7, W00.7: an older answer that comes later does not replace the newer state', async () => {
    const { user, server, stored, path } = await edit(1, 'Milk');
    await user.type(text('Description'), ' 1 l');
    let release: () => void = () => undefined;
    const gate = new Promise<void>((resolve) => {
      release = resolve;
    });
    const answer = server.handlerFor('GET', path);
    let held = 0;
    server.on('GET', path, async (request) => {
      const response = await answer(request); // the state of now, sent later
      if (held === 0) {
        held += 1;
        await gate;
      }
      return response;
    });
    Object.assign(stored(), { name: 'Milk A', version: 4 });
    await user.click(button('Deactivate'));
    await vi.waitFor(() => expect(held).toBe(1));
    Object.assign(stored(), { name: 'Milk B', version: 5 });
    await vi.waitFor(() => expectReady(button('Deactivate')));
    await user.click(button('Deactivate'));
    await titleShown('Milk B');
    release();
    await settle();
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Milk B');
    await user.click(button('Deactivate'));
    await vi.waitFor(() => expect(stored()).toMatchObject({ active: false, version: 6 }));
  });

  it('W04.7, W00.7: a deletion refused because of a change by someone else succeeds the next time, also with input',
    async () => {
      const { user, stored, state } = await edit(2, 'Flour');
      await user.type(text('Description'), 'x');
      Object.assign(stored(), { name: 'Rye flour', version: 4 });
      await user.click(button('Delete'));
      await answerDeletion(user, 'Flour');
      await screen.findByText(/^“Flour” was changed meanwhile/);
      await titleShown('Rye flour');
      await user.click(button('Delete'));
      await answerDeletion(user, 'Rye flour');
      await vi.waitFor(() => expect(state.products.some(({ id }) => id === 2)).toBe(false));
    });

  it('W04.7, W00.7: deactivating a product someone else deleted shows "not found"', async () => {
    const { user, server, state, path } = await edit(1, 'Milk');
    await user.type(text('Description'), 'x');
    state.products.splice(0, 1);
    const reread = holdAnswers('GET', path);
    reread.before(server);
    await user.click(button('Deactivate'));
    await vi.waitFor(() => expect(server.requestsTo('PUT', path)).toHaveLength(1));
    await settle();
    expect(screen.queryByText(/The list shows/)).toBeNull(); // the page has no list
    reread.open();
    expect(await titleShown('Not found')).toBeInTheDocument();
    await expectFocusOnPage();
  });

  it('W04.7: writers copy from here', async () => {
    const { user, router } = await edit(1, 'Milk', { permissions: WRITER });
    const arrived = arrivalAt(router, '/products/1/copy');
    await user.click(button('Copy'));
    await arrived;
  });
});

describe('the name of the product in the path and in the document title (W00.1, W00.2)', () => {
  const path = () => within(screen.getByRole('navigation', { name: /^(Path|Pfad)$/ })).getAllByRole('listitem')
    .map((entry) => plain(entry.textContent));

  it('W00.2, H5: it stands there, follows a saved new name and a language switch, and goes with the page', async () => {
    const { user, server, router } = await edit(2, 'Flour');
    expect(path().at(-1)).toBe('Flour');
    expect(document.title).toBe('Flour – GrocMan');
    await replace(user, text('Name'), 'Wheat flour');
    expect(document.title).toBe('Flour – GrocMan'); // what is only typed does not count
    await user.click(button('Save'));
    await vi.waitFor(() => expect(document.title).toBe('Wheat flour – GrocMan'));
    expect(path().at(-1)).toBe('Wheat flour');
    await switchLanguage(server, user, 'Deutsch');
    expect(path()).toEqual(['Stammdaten', 'Lebensmittel', 'Wheat flour']);
    expect(document.title).toBe('Wheat flour – GrocMan');
    const arrived = arrivalAt(router, '/products');
    void router.push('/products');
    await arrived;
    await vi.waitFor(() => expect(document.title).toBe('Lebensmittel – GrocMan'));
    expect(path().at(-1)).toBe('Lebensmittel');
  });

  it('W00.2, W00.7: from one product to the next; one that does not exist is "not found", never the last name', async () => {
    const { router } = await renderProduct(1, 'Milk');
    await router.push('/products/2');
    await vi.waitFor(() => expect(document.title).toBe('Flour – GrocMan'));
    await router.push('/products/999');
    await vi.waitFor(() => expect(document.title).toBe('Not found – GrocMan'));
    expect(path().at(-1)).not.toBe('Flour');
  });
});
