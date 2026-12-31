import { fireEvent, screen, waitFor, within } from '@testing-library/vue';
import { describe, expect, it } from 'vitest';
import { openBooking } from '@/shared/booking';
import { settle } from '@/test/app';
import { arrivalAt, onPage, pageBecomes, pageHas } from '@/test/events';
import { problem } from '@/test/masterData/masterDataServer';
import { expectBusyWithFocus, holdAnswers, plain, replace, sent } from '@/test/pageActions';
import {
  code, created, focused, handScanner, lookupsOf, MILK, name, open, openWithChocolate, pageShows, searchFor, valued,
} from '@/test/products/creationPage';
import { chocolate, CHOCOLATE, JUICE, LOOKUP_PATH, UNKNOWN } from '@/test/products/lookupServer';
import { button, check, choice, section, text, WRITER } from '@/test/products/productPages';
import { PRODUCTS_PATH } from '@/test/products/productsServer';

const scan = handScanner();

describe('step 1: the barcode (W05.1)', () => {
  it('W05.1, FM-BC-2: a barcode found fills in the fields, each marked with a text, and names its source (D34)', async () => {
    const { user } = await open();
    expect(code()).toHaveFocus();
    await searchFor(user, CHOCOLATE);
    await valued(name, 'Milk chocolate');
    expect(name()).toHaveAccessibleDescription('✓ From the barcode search');
    expect(name()).toHaveClass('ui-field-prefilled');
    expect(screen.queryByText(/The service states/)).toBeNull(); // per 100 g, as filled in
    expect(text('Description')).toHaveValue('Example Brand');
    expect(choice('Product group')).toHaveDisplayValue('Bread');
    expect(choice('Product group')).toHaveAccessibleDescription('✓ From the barcode search');
    expect(text('Amount')).toHaveValue('100');
    expect(choice('Unit')).toHaveDisplayValue('Gram');
    expect(choice('Stock unit')).not.toHaveAccessibleDescription();
    await focused(name);
    const found = section('Barcode');
    expect(found.getByText('“Milk chocolate” found at Open Food Facts.')).toBeInTheDocument();
    expect(found.getByRole('link', { name: 'Product page at Open Food Facts' }))
      .toHaveAttribute('href', `https://food.example.org/product/${CHOCOLATE}`);
    expect(found.getByRole('link', { name: 'Licence of the data: ODbL 1.0' })).toHaveAttribute('rel', 'noopener noreferrer');
    expect(found.getByRole('link', { name: 'Licence of the picture: CC BY-SA 3.0' })).toBeInTheDocument();
    expect(document.querySelector('img[src*="images.example.org"]')).toBeNull();
  });

  it('W05.1, D34 (b): an address of the service that is no web address is shown as text', async () => {
    const found = chocolate();
    found.source = { ...found.source, productAddress: 'javascript:alert(1)',
      dataLicence: { name: 'ODbL 1.0', address: 'data:text/html,x' }, pictureLicence: { name: 'CC BY-SA 3.0', address: '/x' } };
    const { user } = await open({ arrange: (_state, _server, { known }) => {
      known.set(CHOCOLATE, found);
    } });
    await searchFor(user, CHOCOLATE);
    await valued(name, 'Milk chocolate');
    expect(section('Barcode').getByText('Licence of the data: ODbL 1.0')).toBeInTheDocument();
    expect(section('Barcode').queryByRole('link')).toBeNull();
  });

  it('W05.1: screen readers hear what was found and what was filled in', async () => {
    const { user } = await open();
    await searchFor(user, CHOCOLATE);
    await pageHas(() => screen.queryAllByRole('status').some((region) => region.textContent
      === '“Milk chocolate” found at Open Food Facts. Filled in: Name, Product group, Description, Nutrition, '
        + 'Content. Please check it.') || undefined);
  });

  it('W05.1: a field filled in can be overwritten; its mark goes, and searching again keeps the input', async () => {
    const { user, server } = await openWithChocolate();
    await replace(user, name(), 'Chocolate');
    expect(name()).not.toHaveAccessibleDescription();
    await user.click(button('Search again'));
    await waitFor(() => expect(lookupsOf(server, CHOCOLATE)).toHaveLength(2));
    await waitFor(() => expect(server.requests.some(({ url }) => url.includes('refresh=true'))).toBe(true));
    await settle();
    expect(name()).toHaveValue('Chocolate');
    expect(text('Description')).toHaveValue('Example Brand');
  });

  it('W05.1: what was typed before the search is not overwritten', async () => {
    const { user } = await open();
    await user.type(name(), 'My chocolate');
    await searchFor(user, CHOCOLATE);
    await valued(() => text('Description'), 'Example Brand');
    expect(name()).toHaveValue('My chocolate');
  });

  it('W05.1: another barcode replaces what the first one filled in', async () => {
    const { user } = await openWithChocolate();
    await searchFor(user, JUICE);
    await valued(name, 'Apple juice');
    expect(text('Description')).toHaveValue('');
    expect(choice('Product group')).toHaveDisplayValue('No group');
    await valued(() => text('Amount'), '1000');
  });

  it('W05.1, FM-P-5: a barcode of an own product leads to it; it is not created a second time', async () => {
    const { user, server } = await open();
    await searchFor(user, MILK);
    await pageShows('This barcode belongs to “Milk”.');
    expect(screen.getByRole('link', { name: 'Go to “Milk”' })).toHaveAttribute('href', '/products/1?tab=barcodes');
    await user.type(name(), 'Second milk');
    await user.click(button('Save'));
    await focused(code);
    expect(code()).toHaveAccessibleDescription(/belongs to “Milk”/);
    expect(created(server)).toHaveLength(0);
  });

  it.each([
    { found: 'NOT_FOUND', barcode: UNKNOWN, shown: 'No service knows this barcode.', attempt: 'Open Food Facts: Not found' },
    { found: 'UNAVAILABLE', barcode: UNKNOWN, shown: 'not every service could be asked',
      attempt: 'Open Food Facts: Failed (Too many requests, try again later)' },
    { found: 'NOT_SEARCHABLE', barcode: 'FARM-77', shown: 'This is not an article number', attempt: undefined },
    { found: 'NO_SERVICE', barcode: UNKNOWN, shown: 'No barcode service is active.', attempt: undefined },
  ])('W05.1, FM-BC-3, FM-BC-4: $found is said, and the barcode is saved with what the user enters',
    async ({ found, barcode, shown, attempt }) => {
      const { user, state, router, lookup } = await open({ arrange: (_state, _server, known) => {
        known.noService = found === 'NO_SERVICE';
        if (found === 'UNAVAILABLE') {
          known.attempts.set(UNKNOWN, [{ service: 'Open Food Facts', result: 'FAILED', failure: 'RATE_LIMITED', cached: false }]);
        }
      } });
      await searchFor(user, barcode);
      await pageShows(shown);
      if (attempt !== undefined) {
        expect(within(screen.getByRole('list', { name: 'Answers of the services' })).getByText(attempt)).toBeInTheDocument();
      }
      await focused(name);
      await user.keyboard('Eggs');
      const arrived = arrivalAt(router, '/products/100');
      await user.click(button('Save'));
      await arrived;
      expect(state.barcodes.at(-1)).toMatchObject({ productId: 100, barcode });
      expect(lookup.sources).toEqual([]);
    });

  it('W05.1: no barcode, and one the server would refuse, are said at the field without a request', async () => {
    const { user, server } = await open();
    await user.click(button('Search'));
    expect(code()).toHaveAccessibleDescription(/Please enter a barcode first/);
    await searchFor(user, 'grocman:p:7');
    await waitFor(() => expect(code()).toHaveAccessibleDescription(/code of a printed label/));
    expect(server.requests.some(({ url }) => url.includes(LOOKUP_PATH))).toBe(false);
  });

  it('W05.1: the wait for the services is visible and can be ended; the late answer changes nothing', async () => {
    const answers = holdAnswers('GET', `${LOOKUP_PATH}/${CHOCOLATE}`);
    const { user } = await open({ before: answers.before });
    await searchFor(user, CHOCOLATE);
    await pageShows(`Searching for ${CHOCOLATE}.`);
    await user.click(button('Stop searching'));
    await focused(code);
    answers.open();
    await settle();
    expect(name()).toHaveValue('');
    expect(screen.queryByText(/Searching for/)).toBeNull();
  });

  it('W05.1: an answer that comes while the user goes on fills in the rest and leaves the focus alone', async () => {
    const answers = holdAnswers('GET', `${LOOKUP_PATH}/${CHOCOLATE}`);
    const { user } = await open({ before: answers.before });
    await searchFor(user, CHOCOLATE);
    await user.type(name(), 'Mine');
    answers.open();
    await valued(() => text('Description'), 'Example Brand');
    await settle();
    expect(name()).toHaveValue('Mine');
    expect(name()).toHaveFocus();
  });

  it('W05.1: a server that does not answer is said in place, with "search again"', async () => {
    let fails = true;
    const { user } = await open({ before: (server) => {
      const answer = server.handlerFor('GET', `${LOOKUP_PATH}/${CHOCOLATE}`);
      server.on('GET', `${LOOKUP_PATH}/${CHOCOLATE}`, (request) => {
        if (fails) {
          throw new TypeError('no connection');
        }
        return answer(request);
      });
    } });
    await searchFor(user, CHOCOLATE);
    await pageShows('The search did not answer.');
    fails = false;
    await user.click(button('Search again'));
    await valued(name, 'Milk chocolate');
  });

  it('W05.1, FM-P-5: the barcode can be added to a similar product instead of creating one', async () => {
    const held = holdAnswers('POST', `${PRODUCTS_PATH}/1/barcodes`);
    const { user, state, server } = await open({ before: held.before, arrange: (_state, _server, { known }) => {
      known.set(CHOCOLATE, { ...chocolate(), name: 'Whole Milk' });
    } });
    await searchFor(user, CHOCOLATE);
    await user.click(await screen.findByRole('button', { name: 'Add the barcode to “Milk”' }));
    await waitFor(() => expect(server.requestsTo('POST', `${PRODUCTS_PATH}/1/barcodes`)).toHaveLength(1));
    await settle();
    expectBusyWithFocus(button('Add the barcode to “Milk”')); // Q-UX-1
    held.open();
    await pageShows(`The barcode ${CHOCOLATE} now belongs to “Milk”.`);
    expect(state.barcodes.at(-1)).toMatchObject({ productId: 1, barcode: CHOCOLATE, amount: 100, unitId: 1 });
    expect(created(server)).toHaveLength(0);
    await focused(code);
    expect(code()).toHaveValue('');
    expect(name()).toHaveValue('');
  });
});

describe('step 2: the master data (W05.2)', () => {
  it('W05.2: the most important fields first; "show all fields" brings in the others and leads there', async () => {
    const { user } = await open();
    expect(screen.queryByRole('combobox', { name: 'Parent product' })).toBeNull();
    expect(text('Days after the purchase')).toBeInTheDocument();
    await user.click(button('Show all fields'));
    await focused(() => choice('Parent product'));
    expect(check('Active')).toBeChecked();
    expect(screen.queryByRole('button', { name: 'Show all fields' })).toBeNull();
  });

  it('W05.2: locations and shelf life come from the product created last in the group, before the settings', async () => {
    const { user, state, router } = await open({ arrange: ({ products }) => {
      products.push({ ...products[1]!, id: 9, name: 'Rye bread', defaultLocationId: 2, consumeLocationId: 4,
        defaultDueDays: 5, dueDaysAfterOpen: 2, dueType: 'USE_BY' });
    } });
    expect(choice('Default location')).toHaveDisplayValue('Fridge');
    await user.type(name(), 'Toast');
    await user.selectOptions(choice('Product group'), 'Bread');
    await valued(() => choice('Default location'), '2');
    expect(choice('Default location')).toHaveAccessibleDescription('✓ As for “Rye bread”');
    expect(choice('Consume location')).toHaveDisplayValue('No location'); // the one of the last product is inactive
    expect(screen.getByDisplayValue('5')).toHaveAccessibleDescription('✓ As for “Rye bread”');
    const arrived = arrivalAt(router, '/products/100');
    await user.click(button('Save'));
    await arrived;
    expect(state.products.at(-1)).toMatchObject({ defaultLocationId: 2, defaultDueDays: 5, dueDaysAfterOpen: 2, dueType: 'USE_BY' });
  });

  it('W05.2: they never replace input, and go with the group', async () => {
    const { user } = await open();
    await user.selectOptions(choice('Default location'), 'Freezer');
    await user.selectOptions(choice('Product group'), 'Bread');
    await pageHas(() => screen.queryByDisplayValue('180') ?? undefined);
    expect(choice('Default location')).toHaveDisplayValue('Freezer');
    await user.selectOptions(choice('Product group'), 'No group');
    await waitFor(() => expect(screen.queryByDisplayValue('180')).toBeNull());
    expect(choice('Default location')).toHaveDisplayValue('Freezer');
  });

  it('W05.2, FM-NU-3, D41: the nutrition values are folded away and named with the reference of the service', async () => {
    const { user, state, router } = await open();
    await searchFor(user, JUICE);
    await valued(name, 'Apple juice');
    const nutrition = section('Nutrition');
    expect(plain(nutrition.getByText(/found values per/).textContent)).toBe('The barcode search found values per 100 ml.');
    expect(plain(nutrition.getByText(/The service states/).textContent)).toContain('states the values per 100 g; they are filled in per 100 ml');
    const toggle = nutrition.getByRole('button', { name: 'Show nutrition values' });
    expect(toggle).toHaveAttribute('aria-expanded', 'false');
    await user.click(toggle);
    expect(nutrition.getByRole('textbox', { name: /Energy/ })).toHaveValue('46');
    const arrived = arrivalAt(router, '/products/100');
    await user.click(button('Save'));
    await arrived;
    expect(state.products.at(-1)?.nutrition).toEqual({ refAmount: 100, refUnitId: 3, energyKcal: 46, sugar: 10 });
  });
});

describe('step 3: barcode and package size (W05.3)', () => {
  it('W05.3, FM-P-4, D40: shows the conversion the server will make, or what it needs', async () => {
    const { user, state, router } = await openWithChocolate();
    const step = section('Package size and picture');
    expect(step.getByText(/Conversion for this barcode: Not needed/)).toBeInTheDocument();
    await user.selectOptions(choice('Stock unit'), 'Piece');
    expect(step.getByText(/Choose a purchase unit/)).toBeInTheDocument();
    await user.selectOptions(choice('Purchase unit'), 'Package');
    expect(plain(step.getByText(/Conversion for this barcode/).textContent)).toBe('Conversion for this barcode: 1 Package = 100 g');
    const arrived = arrivalAt(router, '/products/100');
    await user.click(button('Save'));
    await arrived;
    expect(state.locations.units.conversions.at(-1)).toMatchObject({ scope: 'BARCODE', fromUnitId: 4, toUnitId: 1, factor: 100 });
  });

  it('W05.3, D40: an amount without its unit is refused at the unit', async () => {
    const { user, server } = await open();
    await user.type(code(), UNKNOWN);
    await user.type(name(), 'Rice');
    await user.type(text('Amount'), '500');
    await user.click(button('Save'));
    await focused(() => choice('Unit'));
    expect(choice('Unit')).toHaveAccessibleDescription(/both an amount and a unit/);
    expect(created(server)).toHaveLength(0);
  });

  it('W05.3, FM-P-9, D34: picture and origin are taken over once the product exists', async () => {
    const { user, state, router, lookup, server } = await openWithChocolate();
    expect(check('Take over the picture from Open Food Facts')).toBeChecked();
    const arrived = arrivalAt(router, '/products/100');
    await user.click(button('Save'));
    await arrived;
    expect(state.products.at(-1)?.pictureFileId).toBeDefined();
    expect(lookup.sources).toEqual([{ productId: 100, code: CHOCOLATE }]);
    expect(await sent(created(server)[0])).toMatchObject({ name: 'Milk chocolate',
      barcodes: [{ barcode: CHOCOLATE, amount: 100, unitId: 1 }] });
  });

  it('W05.3: without the check mark no picture is taken over', async () => {
    const { user, state, router } = await openWithChocolate();
    await user.click(check('Take over the picture from Open Food Facts'));
    const arrived = arrivalAt(router, '/products/100');
    await user.click(button('Save'));
    await arrived;
    expect(state.products.at(-1)?.pictureFileId).toBeUndefined();
  });
});

describe('saving (W05.5)', () => {
  it('W05.5: "save & next" empties the form for the next barcode, several times in a row', async () => {
    const { user, state, lookup } = await openWithChocolate();
    await user.click(button('Save & next'));
    await pageShows('“Milk chocolate” has been created.');
    await focused(code);
    expect(code()).toHaveValue('');
    expect(name()).toHaveValue('');
    expect(choice('Default location')).toHaveDisplayValue('Fridge');
    await scan(user, JUICE);
    await valued(name, 'Apple juice');
    await focused(name);
    await user.keyboard('{Control>}{Enter}{/Control}');
    await pageShows('“Apple juice” has been created.');
    await focused(code);
    await waitFor(() => expect(lookup.sources).toHaveLength(2));
    expect(state.products.slice(-2).map((product) => product.name)).toEqual(['Milk chocolate', 'Apple juice']);
    await waitFor(() => expect(state.products.at(-2)?.pictureFileId).toBeDefined());
  });

  it.each([
    { failure: 'LOOKUP_PICTURE_NOT_LOADED' as const, repeatable: true },
    { failure: 'LOOKUP_PICTURE_UNUSABLE' as const, repeatable: false },
  ])('W05.5: $failure after "save & next": the product stays, what is missing is said', async ({ failure, repeatable }) => {
    const { user, state, server, lookup } = await openWithChocolate({ arrange: (_state, _server, { pictureProblems }) => {
      pictureProblems.set(CHOCOLATE, failure);
    } });
    await user.click(button('Save & next'));
    await pageShows('“Milk chocolate” has been created, but without the picture');
    expect(code()).toHaveFocus();
    expect(screen.queryAllByRole('button', { name: 'Try again' })).toHaveLength(repeatable ? 1 : 0);
    if (repeatable) {
      lookup.pictureProblems.clear();
      await user.click(button('Try again'));
      await waitFor(() => expect(screen.queryByText(/but without the picture/)).toBeNull());
      expect(state.products.at(-1)?.pictureFileId).toBeDefined();
      await waitFor(() => expect(document.body).not.toHaveFocus());
    }
    expect(created(server)).toHaveLength(1);
  });

  it('W05.5: a picture that fails after "save" is said on the page of the product', async () => {
    const { user, router } = await openWithChocolate({ arrange: (_state, _server, { known }) => {
      const suggestion = known.get(CHOCOLATE)!;
      known.set(CHOCOLATE, suggestion);
    }, before: (server) => {
      server.on('PUT', `${PRODUCTS_PATH}/100/lookup-picture`, () => problem(422, 'LOOKUP_WITHOUT_PICTURE'));
      server.on('PUT', `${PRODUCTS_PATH}/100/lookup-source`, () => problem(422, 'LOOKUP_NOT_FOUND'));
    } });
    const arrived = arrivalAt(router, '/products/100');
    await user.click(button('Save'));
    await arrived;
    await pageShows('“Milk chocolate” has been created, but without the picture');
    await pageShows('where its data come from could not be recorded');
  });

  it('W05.5, FM-P-1: a taken name is shown at the field; nothing is created, nothing is lost', async () => {
    const { user, state } = await openWithChocolate();
    const before = state.products.length;
    await replace(user, name(), 'milk');
    await user.click(button('Save & next'));
    await waitFor(() => expect(name()).toHaveAccessibleDescription(/already used/));
    expect(name()).toHaveFocus();
    expect(state.products).toHaveLength(before);
    expect(code()).toHaveValue(CHOCOLATE);
  });

  it('W05.5, FM-P-4: a barcode another product got meanwhile is refused at its field, with that product', async () => {
    const { user, state } = await openWithChocolate();
    const before = state.products.length;
    state.barcodes.push({ id: 90, version: 0, productId: 2, barcode: CHOCOLATE });
    await user.click(button('Save'));
    await pageShows('This barcode belongs to “Flour”.');
    expect(screen.getByRole('link', { name: 'Go to “Flour”' })).toBeInTheDocument();
    expect(code()).toHaveFocus();
    expect(state.products).toHaveLength(before);
    expect(name()).toHaveValue('Milk chocolate');
  });

  it('W05.5: when the answer of the save is lost, the product is found again and not created twice', async () => {
    const { user, state, server } = await openWithChocolate({ before: (fake) => {
      const create = fake.handlerFor('POST', PRODUCTS_PATH);
      fake.on('POST', PRODUCTS_PATH, async (request) => {
        await create(request);
        throw new TypeError('connection lost');
      });
    } });
    await user.click(button('Save & next'));
    await pageShows('“Milk chocolate” has been created.');
    expect(created(server)).toHaveLength(1);
    expect(state.products.filter((product) => product.name === 'Milk chocolate')).toHaveLength(1);
    await waitFor(() => expect(state.products.at(-1)?.pictureFileId).toBeDefined());
  });

  it('W05.5: a save that did not arrive is said; the input stays and can be saved again', async () => {
    let fails = true;
    const { user, state } = await openWithChocolate({ before: (fake) => {
      const create = fake.handlerFor('POST', PRODUCTS_PATH);
      fake.on('POST', PRODUCTS_PATH, (request) => {
        if (fails) {
          throw new TypeError('no connection');
        }
        return create(request);
      });
    } });
    await user.click(button('Save & next'));
    await waitFor(() => expect(document.getElementById('product-status')).not.toBeEmptyDOMElement());
    expect(name()).toHaveValue('Milk chocolate');
    fails = false;
    await user.click(button('Save & next'));
    await pageShows('“Milk chocolate” has been created.');
    expect(state.products.at(-1)).toMatchObject({ id: 100, name: 'Milk chocolate' });
  });

  it('W00.7, W05.1: leaving with a suggestion that is not saved asks first', async () => {
    const { user } = await openWithChocolate();
    await user.click(button('Cancel'));
    expect(await screen.findByRole('alertdialog')).toBeInTheDocument();
  });
});

describe('a hand scanner in every step (W05.1, W05.5)', () => {
  it('W05.1: a scan searches and never saves, wherever the focus is', async () => {
    const { user, server } = await open();
    button('Save').focus();
    await scan(user, CHOCOLATE);
    await valued(name, 'Milk chocolate');
    expect(code()).toHaveValue(CHOCOLATE);
    expect(created(server)).toHaveLength(0);
  });

  it('W05.1: a scan into another field gives it back what it had, and waits until the product is saved', async () => {
    const { user, state } = await openWithChocolate();
    await replace(user, text('Minimum stock (g)'), '3');
    await scan(user, JUICE);
    await pageShows(`Scanned: ${JUICE}.`);
    expect(text('Minimum stock (g)')).toHaveValue('3');
    expect(text('Minimum stock (g)')).toHaveFocus();
    expect(name()).toHaveValue('Milk chocolate');
    await scan(user, JUICE); // the same once more
    await scan(user, UNKNOWN);
    await pageShows(`Scanned: ${JUICE}, ${UNKNOWN}.`);
    await user.click(button('Save & next'));
    await valued(name, 'Apple juice');
    expect(state.products.at(-1)).toMatchObject({ name: 'Milk chocolate', minStockAmount: 3 });
    await pageShows(`Scanned: ${UNKNOWN}.`);
    await user.click(button(`Forget ${UNKNOWN}`));
    await waitFor(() => expect(screen.queryByText(/Scanned:/)).toBeNull());
    await waitFor(() => expect(document.body).not.toHaveFocus());
  });

  it('W05.1: a scan into the empty field of the barcode belongs to the product already begun', async () => {
    const { user } = await open();
    await user.type(name(), 'My chocolate');
    await user.click(code());
    await scan(user, CHOCOLATE);
    await valued(() => text('Description'), 'Example Brand');
    expect(code()).toHaveValue(CHOCOLATE);
    expect(name()).toHaveValue('My chocolate');
  });

  it('W05.1: a scan elsewhere is offered to a product begun without a barcode', async () => {
    const { user } = await open();
    await user.type(name(), 'My chocolate');
    await scan(user, CHOCOLATE);
    await user.click(await screen.findByRole('button', { name: 'Search for it now' }));
    await valued(() => text('Description'), 'Example Brand');
    expect(name()).toHaveValue('My chocolate');
  });

  it('W05.1: a waiting barcode can be searched for at once in place of the product entered', async () => {
    const { user, state } = await openWithChocolate();
    const before = state.products.length;
    await scan(user, JUICE);
    await user.click(await screen.findByRole('button', { name: 'Discard this product and search' }));
    await valued(name, 'Apple juice');
    expect(state.products).toHaveLength(before);
  });

  it('W05.1: a scan on a button does not press it', async () => {
    const { user, state } = await openWithChocolate();
    const before = state.products.length;
    button('Save & next').focus();
    await scan(user, JUICE);
    await pageShows(`Scanned: ${JUICE}.`);
    await settle();
    expect(state.products).toHaveLength(before);
  });

  it('W05.5: a scan while a save runs is kept and searched for afterwards', async () => {
    const answers = holdAnswers('POST', PRODUCTS_PATH);
    const { user } = await openWithChocolate({ before: answers.before });
    await user.click(button('Save & next'));
    await scan(user, JUICE);
    await pageShows(`Scanned: ${JUICE}.`);
    answers.open();
    await valued(name, 'Apple juice');
    expect(code()).toHaveValue(JUICE);
  });

  it('W05.5: barcodes that wait when the product is opened are named there', async () => {
    const { user, router } = await openWithChocolate();
    await scan(user, JUICE);
    await pageShows(`Scanned: ${JUICE}.`);
    const arrived = arrivalAt(router, '/products/100');
    await user.click(button('Save'));
    await arrived;
    await pageShows(`Scanned, but not entered: ${JUICE}`);
  });

  it('W05.1, Q-UX-1: a scan with the focus on the navigation is searched for and follows no link', async () => {
    const { user, server, router } = await open();
    const link = within(screen.getByRole('navigation', { name: 'Navigation' })).getByRole('link', { name: 'Units' });
    link.focus();
    await scan(user, CHOCOLATE);
    await valued(name, 'Milk chocolate');
    expect(lookupsOf(server, CHOCOLATE)).toHaveLength(1);
    expect(router.currentRoute.value.path).toBe('/products/new');
  });

  it('W05.1, W04.4, Q-UX-1: with the drawer of the navigation above the page a refused and a waiting scan are named in the notice area, too', async () => {
    const { user } = await openWithChocolate();
    await user.click(button('Open navigation'));
    await onPage(() => screen.queryByRole('dialog', { name: 'Navigation' }));
    const area = within(document.querySelector<HTMLElement>('.notice-area') as HTMLElement);
    await scan(user, 'grocman:p:2');
    await onPage(() => area.queryByText(/^Scanned, but not used: grocman:p:2/));
    await scan(user, JUICE);
    await onPage(() => area.queryByText(`Scanned: ${JUICE}.`));
    expect(area.queryByText(/^Scanned, but not used/)).toBeNull();
  });

  it('W05.1, W04.4: a barcode that waits already, scanned again, is said again, also above the drawer', async () => {
    const { user } = await openWithChocolate();
    const said = (within: ParentNode) => [...within.querySelectorAll('span')].find(({ textContent }) => textContent.startsWith(`Scanned: ${JUICE}.`) && !textContent.includes('Forget'));
    const page = screen.getByRole('main');
    await scan(user, JUICE);
    const before = await onPage(() => said(page.querySelector('.creation-notices__row') ?? page) ?? null);
    await scan(user, JUICE);
    await pageBecomes(() => expect(said(page.querySelector('.creation-notices__row') as HTMLElement)).not.toBe(before));
    await user.click(button('Open navigation'));
    await onPage(() => screen.queryByRole('dialog', { name: 'Navigation' }));
    const area = within(document.querySelector<HTMLElement>('.notice-area') as HTMLElement);
    expect(area.queryByText(/^Scanned/)).toBeNull();
    await scan(user, JUICE);
    await onPage(() => area.queryByText(`Scanned: ${JUICE}.`));
  });

  it('W05.1, W04.4: a label that is refused, scanned again, is said again: the text is drawn anew', async () => {
    const { user } = await openWithChocolate();
    const said = () => screen.queryByText(/^Scanned, but not used: grocman:p:2/);
    await scan(user, 'grocman:p:2');
    const before = await onPage(said);
    await scan(user, 'grocman:p:2');
    await pageBecomes(() => expect(said()).not.toBe(before));
    expect(said()).toBeInTheDocument();
  });

  it('W05.1, W04.4: the barcode of the product being entered, scanned again, is said each time, until it is another one', async () => {
    const { user, server } = await openWithChocolate();
    const said = () => screen.queryByText(`Scanned: ${CHOCOLATE}. This is already the barcode of the product being entered.`);
    await scan(user, CHOCOLATE);
    const before = await onPage(said);
    expect(before.closest('[role="status"]')).not.toBeNull();
    await scan(user, CHOCOLATE);
    await pageBecomes(() => expect(said()).not.toBe(before));
    expect(said()).toBeInTheDocument();
    expect(lookupsOf(server, CHOCOLATE)).toHaveLength(1);
    await replace(user, code(), JUICE);
    await pageBecomes(() => expect(said()).toBeNull());
  });

  it('W05.1, Q-UX-1: a scan that replaces the message whose close button has the focus never leaves the focus on the body', async () => {
    const { user } = await openWithChocolate();
    const closeOf = (text: RegExp) => within(screen.getByText(text).closest('.ui-message') as HTMLElement).getByRole('button', { name: 'Close message' });
    const refusal = /^Scanned, but not used: grocman:p:2/;
    const expectFocusKept = () => {
      expect(document.body).not.toHaveFocus();
      expect(document.querySelector('main')).toContainElement(document.activeElement as HTMLElement);
    };
    // the same kind of message: its button stays
    await scan(user, 'grocman:p:2');
    await onPage(() => screen.queryByText(refusal));
    closeOf(refusal).focus();
    await scan(user, 'grocman:p:3');
    await onPage(() => screen.queryByText(/^Scanned, but not used: grocman:p:3/));
    expect(closeOf(/^Scanned, but not used: grocman:p:3/)).toHaveFocus();
    // another kind: the barcode of this product, then a refusal again, then a barcode that waits
    await scan(user, CHOCOLATE);
    const repeated = /This is already the barcode of the product being entered\.$/;
    await onPage(() => screen.queryByText(repeated));
    await settle();
    expectFocusKept();
    closeOf(repeated).focus();
    await scan(user, 'grocman:p:2');
    await onPage(() => screen.queryByText(refusal));
    await settle();
    expectFocusKept();
    closeOf(refusal).focus();
    await scan(user, JUICE);
    await pageShows(`Scanned: ${JUICE}.`);
    await settle();
    expectFocusKept();
  });

  it('W05.1, W00.5: a scan in a booking dialog above the page is none of the page', async () => {
    const { user, server } = await open({ permissions: [...WRITER, 'STOCK_READ', 'STOCK_BOOK'] });
    void openBooking({ kind: 'consumption' });
    await onPage(() => screen.queryByRole('dialog', { name: 'Consume' }));
    await settle();
    await scan(user, CHOCOLATE);
    await settle();
    expect(lookupsOf(server, CHOCOLATE)).toHaveLength(0);
    expect(code()).toHaveValue('');
  });

  it('W00.7: a scan while a question is open answers nothing', async () => {
    const { user } = await openWithChocolate();
    await user.click(button('Cancel'));
    const question = await screen.findByRole('alertdialog');
    await scan(user, JUICE);
    expect(question).toBeInTheDocument();
    await user.keyboard('{Escape}');
    await pageShows(`Scanned: ${JUICE}.`);
    expect(name()).toHaveValue('Milk chocolate');
  });

  it('W00.7: nor does it replace the barcode the question is about', async () => {
    const { user, server } = await open();
    await user.type(code(), CHOCOLATE);
    await user.click(button('Cancel'));
    await screen.findByRole('alertdialog');
    await scan(user, JUICE);
    await user.keyboard('{Escape}');
    await pageShows(`Scanned: ${JUICE}.`);
    expect(code()).toHaveValue(CHOCOLATE);
    expect(lookupsOf(server, JUICE)).toHaveLength(0);
  });

  it('W04.4: Enter typed in a field does not save', async () => {
    const { user, server } = await open();
    await user.type(name(), 'Rice{Enter}');
    await fireEvent.keyDown(name(), { key: 'Enter' });
    await settle();
    expect(created(server)).toHaveLength(0);
  });
});
