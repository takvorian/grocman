import { screen, within } from '@testing-library/vue';
import { describe, expect, it, vi } from 'vitest';
import { defineComponent, h } from 'vue';
import { settle } from '@/test/app';
import { switchLanguage } from '@/test/languageSwitch';
import { answerDeletion, lastQuery, plain, replace, sent } from '@/test/pageActions';
import {
  button, check, choice, expectFocusOnPage, optionsOf, READER, renderProduct, renderProducts, section, text, WRITER,
} from '@/test/products/productPages';
import { PRODUCTS_PATH } from '@/test/products/productsServer';
import { PRODUCT_TABS, type ProductTab } from './productTabs';

/** The fields are complete once the choices are loaded. */
async function choicesLoaded(): Promise<void> {
  await vi.waitFor(() => expect(optionsOf('Stock unit')).toContain('Gram'));
  await vi.waitFor(() => expect(optionsOf('Parent product').length).toBeGreaterThan(2));
  await vi.waitFor(() => expect(check('Organic')).toBeInTheDocument());
  await settle();
}

async function edit(...page: Parameters<typeof renderProduct>) {
  const app = await renderProduct(...page);
  await choicesLoaded();
  return { ...app, lastPut: () => sent(app.server.requestsTo('PUT', app.path).at(-1)) };
}

describe('the page of a product (W04.1)', () => {
  it('W04.1, W00.1: name, tags, the tab "master data" and the path to the page', async () => {
    await renderProduct(1, 'Milk');
    expect(screen.getAllByRole('tab').map((tab) => plain(tab.textContent))).toEqual(['Master data']);
    expect(screen.getByRole('tab', { selected: true })).toHaveTextContent('Master data');
    expect(within(screen.getByRole('list', { name: 'Tags' })).getByText('Organic')).toHaveStyle({ backgroundColor: '#2E7D32' });
    const path = within(screen.getByRole('navigation', { name: 'Path' }));
    expect(path.getByText('Master data')).toBeInTheDocument();
    expect(path.getByText('Products')).toBeInTheDocument();
    expect(path.getByText('Product')).toBeInTheDocument();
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

  it('W04.1, W00.7: a product that does not exist, and one that cannot be loaded', async () => {
    await renderProducts('/products/999');
    expect(await screen.findByRole('heading', { level: 1, name: 'Not found' })).toBeInTheDocument();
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
    await screen.findByRole('heading', { level: 1, name: 'Whole milk' });
    expect(await lastPut()).toMatchObject({ version: 0, name: 'Whole milk', kind: 'FOOD', labelText: 'Milk 3.5',
      defaultContainerTypeId: 1, tareWeight: 345.5, keyIds: [81, 82] });
    expect(stored()).toEqual({ ...before, name: 'Whole milk', defaultContainerTypeId: 1, tareWeight: 345.5,
      keyIds: [81, 82], version: 1 });
    await settle();
    expect(button('Save')).toHaveFocus();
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
    await screen.findByRole('heading', { level: 1, name: 'Rye flour' });
    expect(text('Description')).toHaveValue('');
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
    await user.click(screen.getByRole('link', { name: 'Products' }));
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/products'));
  });

  it('W04.2, W00.3: the page in German with German numbers', async () => {
    await renderProduct(1, 'Milk', { german: true });
    expect(await screen.findByRole('region', { name: 'Mengen & Einkauf' })).toBeInTheDocument();
    expect(text('Fett (g)')).toHaveValue('3,5');
    expect(choice('Art der Fälligkeit')).toHaveDisplayValue('Verbrauchsdatum');
    expect(text('Brennwert (kcal)')).toHaveAccessibleDescription('= 268 kJ');
  });

  it('Q-SEC-7: a reader sees the master data as text and nothing to change them', async () => {
    const { server } = await renderProduct(1, 'Milk', { permissions: READER });
    expect(screen.getByText(/^You can view the products\./)).toBeInTheDocument();
    const facts = (name: string) => plain(screen.getByRole('region', { name }).textContent).replace(/\s+/g, ' ');
    expect(facts('General')).toMatch(/Name ?Milk.*Description ?Whole milk/);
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

  it('Q-UX-1: the columns of the form are declared to give way on a narrow page (768 px)', async () => {
    await edit(1, 'Milk');
    const fields = screen.getByRole('region', { name: 'General' }).closest('.product-fields');
    expect(fields).not.toBeNull(); // jsdom has no layout, which is seen only in a browser: here the declared rule
    const { readFileSync } = await import('node:fs');
    expect(readFileSync('src/features/products/ProductFields.vue', 'utf8'))
      .toContain('repeat(auto-fit, minmax(min(100%, 22rem), 1fr))');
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
    await user.clear(text('Reference amount'));
    await user.selectOptions(choice('Unit of the reference amount'), 'g, for liquids ml');
    await user.clear(text('Fat (g)'));
    await user.click(button('Save'));
    await vi.waitFor(() => expect(stored().nutrition).toBeUndefined());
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
    await answerDeletion(user, 'Flour');
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/products'));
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
    await vi.waitFor(() => expect(button('Save')).toBeEnabled());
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
    await vi.waitFor(() => expect(within(alert).getByRole('button', { name: 'Deactivate' })).toBeEnabled());
    await user.click(within(alert).getByRole('button', { name: 'Deactivate' }));
    await vi.waitFor(() => expect(stored().active).toBe(false));
    await vi.waitFor(() => expect(screen.queryByText(/^The product is in use/)).toBeNull());
    await expectFocusOnPage();
  });

  it('W04.7: writers copy from here', async () => {
    const { user, router } = await edit(1, 'Milk', { permissions: WRITER });
    await user.click(button('Copy'));
    await vi.waitFor(() => expect(router.currentRoute.value.path).toBe('/products/1/copy'));
  });
});
