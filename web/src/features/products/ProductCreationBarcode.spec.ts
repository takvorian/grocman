import { screen, waitFor } from '@testing-library/vue';
import { describe, expect, it } from 'vitest';
import { settle } from '@/test/app';
import { arrivalAt } from '@/test/events';
import { holdAnswers, replace, sent } from '@/test/pageActions';
import {
  code, created, focused, handScanner, lookupsOf, name, open, openWithChocolate, pageShows, searchFor, valued,
} from '@/test/products/creationPage';
import { chocolate, CHOCOLATE, GRAMS, JUICE, LOOKUP_PATH, UNKNOWN } from '@/test/products/lookupServer';
import { button, check, choice, section, text } from '@/test/products/productPages';
import { PRODUCTS_PATH } from '@/test/products/productsServer';

const scan = handScanner();
const ENERGY = 'Energy (kcal)';
const PICTURE = 'Take over the picture from Open Food Facts';
const nothingFound = () => {
  expect(section('Barcode').queryByText(/found at Open Food Facts/)).toBeNull();
  expect(screen.queryByText('✓ From the barcode search')).toBeNull();
  expect(screen.queryByRole('checkbox', { name: PICTURE })).toBeNull();
};

describe('what the search gave belongs to its barcode (W05.1, W05.3)', () => {
  it('W05.1, FM-P-4: another barcode typed over it, not searched for, is saved without anything of the first', async () => {
    const { user, router, server, state, lookup } = await openWithChocolate();
    await user.type(text('Minimum stock (g)'), '3');
    await replace(user, code(), JUICE);
    nothingFound();
    expect(name()).toHaveValue('');
    expect(text('Description')).toHaveValue('');
    expect(choice('Product group')).toHaveDisplayValue('No group');
    expect(text('Amount')).toHaveValue('');
    expect(choice('Unit')).toHaveDisplayValue('Not specified');
    expect(text('Minimum stock (g)')).toHaveValue('3');
    await user.type(name(), 'Something else');
    const arrived = arrivalAt(router, '/products/100');
    await user.click(button('Save'));
    await arrived;
    const body = await sent(created(server)[0]) as Record<string, unknown>;
    expect(body).toMatchObject({ name: 'Something else', minStockAmount: 3, barcodes: [{ barcode: JUICE }] });
    expect(body).not.toHaveProperty('description');
    expect(body).not.toHaveProperty('nutrition');
    expect(state.barcodes.at(-1)).toMatchObject({ barcode: JUICE, amount: undefined, unitId: undefined });
    expect(lookup.sources).toEqual([]);
    expect(state.products.at(-1)?.pictureFileId).toBeUndefined();
  });

  it('W05.1: without a barcode nothing of the search stays; what the user typed does', async () => {
    const { user } = await openWithChocolate();
    await replace(user, name(), 'My chocolate');
    await user.clear(code());
    nothingFound();
    expect(name()).toHaveValue('My chocolate');
    expect(text('Description')).toHaveValue('');
  });

  it('W05.1, W05.3: a typing error put right brings it back, with the corrected content and the choice of the picture', async () => {
    const { user, server } = await openWithChocolate();
    await replace(user, text('Amount'), '450');
    await user.click(check(PICTURE));
    await user.type(code(), '9');
    nothingFound();
    await user.type(code(), '{Backspace}');
    expect(name()).toHaveValue('Milk chocolate');
    expect(name()).toHaveAccessibleDescription('✓ From the barcode search');
    expect(text('Amount')).toHaveValue('450');
    expect(text('Amount')).not.toHaveAccessibleDescription(/From the barcode search/);
    expect(choice('Unit')).toHaveDisplayValue('Gram');
    expect(check(PICTURE)).not.toBeChecked();
    expect(lookupsOf(server, CHOCOLATE)).toHaveLength(1);
  });

  it('W05.1, FM-P-4: the same barcode written in another way keeps everything', async () => {
    const { user } = await openWithChocolate();
    await user.type(code(), '0', { initialSelectionStart: 0, initialSelectionEnd: 0 });
    expect(code()).toHaveValue(`0${CHOCOLATE}`);
    expect(name()).toHaveValue('Milk chocolate');
    expect(section('Barcode').getByText(/found at Open Food Facts/)).toBeInTheDocument();
  });

  it('W05.3: a corrected content goes with its barcode, and so does the choice of the picture; a typed name stays', async () => {
    const { user } = await openWithChocolate({ arrange: (_state, _server, { known }) => {
      known.set(JUICE, { ...chocolate(), name: 'White chocolate', content: { amount: 200, unit: GRAMS } });
    } });
    await replace(user, name(), 'Mine');
    await replace(user, text('Amount'), '450');
    await user.click(check(PICTURE));
    await searchFor(user, JUICE);
    await valued(() => text('Amount'), '200');
    expect(choice('Unit')).toHaveDisplayValue('Gram');
    expect(check(PICTURE)).toBeChecked();
    expect(name()).toHaveValue('Mine');
  });

  it('W05.3: a content corrected as a whole does not stay beside a barcode nobody knows', async () => {
    const { user } = await openWithChocolate();
    await replace(user, text('Amount'), '0.45');
    await user.selectOptions(choice('Unit'), 'Kilogram');
    await searchFor(user, UNKNOWN);
    await pageShows('No service knows this barcode.');
    expect(text('Amount')).toHaveValue('');
    expect(choice('Unit')).toHaveDisplayValue('Not specified');
  });

  /** The nutrition values corrected and folded away again. */
  async function correctEnergy(user: Awaited<ReturnType<typeof open>>['user'], energy: string) {
    await user.click(button('Show nutrition values'));
    await replace(user, text(ENERGY), energy);
    await user.click(button('Hide nutrition values'));
  }
  const saved = async ({ user, router, server }: Awaited<ReturnType<typeof open>>) => {
    const arrived = arrivalAt(router, '/products/100');
    await user.click(button('Save'));
    await arrived;
    return await sent(created(server)[0]) as Record<string, unknown>;
  };

  it('W05.1, W05.2, FM-NU: corrected nutrition values go with their barcode; those of the other one are filled in', async () => {
    const app = await openWithChocolate();
    await correctEnergy(app.user, '110');
    await searchFor(app.user, JUICE);
    await valued(name, 'Apple juice');
    expect(await saved(app)).toMatchObject({ name: 'Apple juice',
      nutrition: { refAmount: 100, refUnitId: 3, energyKcal: 46, sugar: 10 } });
    expect(app.state.products.at(-1)?.nutrition).toEqual({ refAmount: 100, refUnitId: 3, energyKcal: 46, sugar: 10 });
    expect(app.lookup.sources).toEqual([{ productId: 100, code: JUICE }]);
  });

  it('W05.1, W05.2, FM-NU: nor do they stay beside a barcode that was not searched for', async () => {
    const app = await openWithChocolate();
    await correctEnergy(app.user, '110');
    await replace(app.user, code(), JUICE);
    await app.user.type(name(), 'Something else');
    expect(await saved(app)).not.toHaveProperty('nutrition');
    expect(app.lookup.sources).toEqual([]);
  });

  it('W05.1, W05.2: so do those entered for a barcode that was never searched for', async () => {
    const { user } = await open();
    await user.type(code(), UNKNOWN);
    await correctEnergy(user, '110');
    await replace(user, code(), JUICE);
    await user.click(button('Show nutrition values'));
    expect(text(ENERGY)).toHaveValue('');
  });

  it('W05.1, W05.2: corrected nutrition values come back with their barcode, an emptied one stays empty', async () => {
    const { user } = await openWithChocolate();
    await correctEnergy(user, '110');
    await user.click(button('Show nutrition values'));
    await user.clear(text('Fat (g)'));
    await user.type(code(), '9');
    expect(text(ENERGY)).toHaveValue('');
    await user.type(code(), '{Backspace}');
    expect(text(ENERGY)).toHaveValue('110');
    expect(text('Fat (g)')).toHaveValue('');
    expect(text('of which sugars (g)')).toHaveValue('57');
  });

  it('W05.1, W05.2: nutrition values entered before the barcode become those of the first one', async () => {
    const { user } = await open();
    await correctEnergy(user, '110');
    await user.type(code(), UNKNOWN);
    await user.click(button('Show nutrition values'));
    expect(text(ENERGY)).toHaveValue('110');
    await user.click(button('Search'));
    await pageShows('No service knows this barcode.');
    await replace(user, code(), JUICE);
    expect(text(ENERGY)).toHaveValue('');
  });

  it('W05.1: typing another barcode ends the search for the first; its answer changes nothing', async () => {
    const answers = holdAnswers('GET', `${LOOKUP_PATH}/${CHOCOLATE}`);
    const { user } = await open({ before: answers.before });
    await searchFor(user, CHOCOLATE);
    await pageShows(`Searching for ${CHOCOLATE}.`);
    await user.type(code(), '9');
    expect(screen.queryByText(/Searching for/)).toBeNull();
    answers.open();
    await settle();
    expect(name()).toHaveValue('');
    nothingFound();
  });

  it('W05.1, D34: searching again without an answer keeps what was found, with its source', async () => {
    let fails = false;
    const { user, lookup, router } = await openWithChocolate({ before: (server) => {
      const answer = server.handlerFor('GET', `${LOOKUP_PATH}/${CHOCOLATE}`);
      server.on('GET', `${LOOKUP_PATH}/${CHOCOLATE}`, (request) => {
        if (fails) {
          throw new TypeError('no connection');
        }
        return answer(request);
      });
    } });
    fails = true;
    await user.click(button('Search again'));
    await pageShows('The search did not answer.');
    const arrived = arrivalAt(router, '/products/100');
    await user.click(button('Save'));
    await arrived;
    expect(lookup.sources).toEqual([{ productId: 100, code: CHOCOLATE }]);
  });
});

describe('what counts as entered by the user (W05.1)', () => {
  it('W05.1: a scan that went into the name and was taken out again leaves the name to the next result', async () => {
    const { user } = await open();
    await scan(user, UNKNOWN);
    await focused(name);
    await scan(user, CHOCOLATE);
    await valued(name, 'Milk chocolate');
    expect(name()).toHaveAccessibleDescription('✓ From the barcode search');
  });

  it('W05.1: a scan into a field that was filled in does not make its value one of the user', async () => {
    const { user } = await openWithChocolate();
    await focused(name);
    await scan(user, UNKNOWN);
    await pageShows(`Scanned: ${UNKNOWN}.`);
    expect(name()).toHaveAccessibleDescription('✓ From the barcode search');
    await searchFor(user, JUICE);
    await valued(name, 'Apple juice');
  });

  it('W05.1: a name typed and deleted again is filled in', async () => {
    const { user } = await open();
    await user.type(name(), 'Bre');
    await user.clear(name());
    await searchFor(user, CHOCOLATE);
    await valued(name, 'Milk chocolate');
  });

  it('W05.1: a field that still has what the search gave gets the newer value when the search is repeated', async () => {
    const { user, lookup } = await openWithChocolate();
    lookup.known.set(CHOCOLATE, { ...chocolate(), name: 'Dark chocolate' });
    await user.click(button('Search again'));
    await valued(name, 'Dark chocolate');
    expect(name()).toHaveAccessibleDescription('✓ From the barcode search');
  });

  it('W05.1: a field that was filled in and emptied is filled in again when the search is repeated', async () => {
    const { user } = await openWithChocolate();
    await user.clear(name());
    await user.click(button('Search again'));
    await valued(name, 'Milk chocolate');
  });

  it('W05.1, FM-NU: one value corrected keeps the others when the search is repeated', async () => {
    const { user } = await openWithChocolate();
    await user.click(button('Show nutrition values'));
    await replace(user, text('of which sugars (g)'), '55');
    await user.click(button('Search again'));
    await waitFor(() => expect(screen.queryByText(/Searching for/)).toBeNull());
    await settle();
    expect(text('of which sugars (g)')).toHaveValue('55');
    expect(text('Fat (g)')).toHaveValue('30');
  });
});

describe('the defaults of a group the search chose (W05.2)', () => {
  const days = () => text('Days after the purchase');

  /** Location and shelf life came from the group, and the user has emptied both. */
  async function openEmptied(options: Parameters<typeof openWithChocolate>[0] = {}) {
    const app = await openWithChocolate(options);
    expect(days()).toHaveValue('180');
    await app.user.selectOptions(choice('Default location'), 'No location');
    await app.user.clear(days());
    return app;
  }
  const bothEmpty = async () => {
    await settle();
    expect(choice('Product group')).toHaveDisplayValue('Bread');
    expect(choice('Default location')).toHaveDisplayValue('No location');
    expect(days()).toHaveValue('');
  };

  it('W05.1, W05.2: a scan into the field of the barcode, which waits, changes no field', async () => {
    const { user, router, server } = await openEmptied();
    await user.click(code());
    await scan(user, JUICE);
    await pageShows(`Scanned: ${JUICE}.`);
    expect(code()).toHaveValue(CHOCOLATE);
    await bothEmpty();
    await user.click(button('Forget ' + JUICE));
    const arrived = arrivalAt(router, '/products/100');
    await user.click(button('Save'));
    await arrived;
    const body = await sent(created(server)[0]);
    expect(body).not.toHaveProperty('defaultLocationId');
    expect(body).not.toHaveProperty('defaultDueDays');
  });

  it('W05.1, W05.2: nor does a typing error in the barcode that is put right', async () => {
    const { user } = await openEmptied();
    await user.type(code(), '9');
    await settle();
    expect(choice('Product group')).toHaveDisplayValue('No group');
    await user.type(code(), '{Backspace}');
    await bothEmpty();
  });

  it('W05.1, W05.2: defaults that were left as they are come back with the barcode, still marked', async () => {
    const { user } = await openWithChocolate();
    await user.type(code(), '9');
    await waitFor(() => expect(days()).toHaveValue(''));
    await user.type(code(), '{Backspace}');
    await settle();
    expect(days()).toHaveValue('180');
    expect(days()).toHaveAccessibleDescription('✓ As for “Flour”');
    expect(choice('Default location')).toHaveAccessibleDescription('✓ As for “Flour”');
  });

  it('W05.2: a typing error while they are still being read does not lose them', async () => {
    const answers = holdAnswers('GET', PRODUCTS_PATH);
    const { user } = await open({ before: answers.before });
    await searchFor(user, CHOCOLATE);
    await valued(name, 'Milk chocolate');
    await user.type(code(), '9');
    await settle();
    await user.type(code(), '{Backspace}');
    answers.open();
    await valued(days, '180');
  });

  it('W05.2: another group, from another barcode or chosen by the user, gives its own once', async () => {
    const { user } = await openEmptied({ arrange: (_state, _server, { known }) => {
      known.set(JUICE, { ...chocolate(), name: 'Shake', productGroup: { id: 3, name: 'Dairy' } });
    } });
    await searchFor(user, JUICE);
    await valued(name, 'Shake');
    await valued(days, '7');
    expect(days()).toHaveAccessibleDescription('✓ As for “Milk”');
    await user.clear(days());
    await user.selectOptions(choice('Product group'), 'Bread');
    await valued(days, '180');
    expect(days()).toHaveAccessibleDescription('✓ As for “Flour”');
  });
});

describe('scans in quick succession (W05.1)', () => {
  it('W05.1: a second and a third scan right after the first are not typed anywhere; they wait', async () => {
    const answers = holdAnswers('GET', `${LOOKUP_PATH}/${CHOCOLATE}`);
    const { user } = await open({ before: answers.before });
    await scan(user, CHOCOLATE, JUICE, UNKNOWN);
    await pageShows(`Scanned: ${JUICE}, ${UNKNOWN}.`);
    answers.open();
    await valued(name, 'Milk chocolate');
    expect(code()).toHaveValue(CHOCOLATE);
    expect(name()).toHaveAccessibleDescription('✓ From the barcode search');
  });

  it('W05.1: two scans in a row while a product is being entered change none of its fields', async () => {
    const { user } = await openWithChocolate();
    await focused(name);
    await scan(user, JUICE, UNKNOWN);
    await pageShows(`Scanned: ${JUICE}, ${UNKNOWN}.`);
    expect(name()).toHaveValue('Milk chocolate');
  });

  it('W05.1: a scan into the field of the barcode leaves what was found there', async () => {
    const { user } = await openWithChocolate();
    await user.click(code());
    await scan(user, JUICE);
    await pageShows(`Scanned: ${JUICE}.`);
    expect(code()).toHaveValue(CHOCOLATE);
    expect(name()).toHaveValue('Milk chocolate');
    expect(section('Barcode').getByText(/found at Open Food Facts/)).toBeInTheDocument();
  });

  it.each(['grocman:p:7', 'grcy:p:7'])('W05.1, FM-QR: the label %s is refused at once with its reason, never kept', async (label) => {
    const { user, server } = await openWithChocolate();
    await scan(user, label);
    await pageShows(`Scanned, but not used: ${label}. `);
    expect(screen.getAllByRole('alert').some((alert) => alert.textContent.includes('code of a printed label'))).toBe(true);
    expect(screen.queryByText(/It is searched for once/)).toBeNull();
    expect(name()).toHaveValue('Milk chocolate');
    await scan(user, JUICE);
    await pageShows(`Scanned: ${JUICE}.`);
    expect(screen.queryByText(/Scanned, but not used/)).toBeNull();
    expect(lookupsOf(server, label)).toHaveLength(0);
  });
});

describe('records the page does not know yet (W05.1)', () => {
  const NEW_GROUP = { id: 77, name: 'Sweets' };

  it('W05.1: a suggested group created after the page was opened is read, chosen and marked', async () => {
    const { user, state } = await open({ arrange: (_state, _server, { known }) => {
      known.set(CHOCOLATE, { ...chocolate(), productGroup: NEW_GROUP });
    } });
    state.stores.groups.push({ ...state.stores.groups[0]!, ...NEW_GROUP });
    await searchFor(user, CHOCOLATE);
    await valued(name, 'Milk chocolate');
    expect(choice('Product group')).toHaveDisplayValue('Sweets');
    expect(choice('Product group')).toHaveAccessibleDescription('✓ From the barcode search');
  });

  it('W05.1: a suggested record that cannot be chosen is neither filled in nor marked nor saved', async () => {
    const unit = { ...GRAMS, id: 78, name: 'Pound' };
    const { user, server, router } = await open({ arrange: (_state, _server, { known }) => {
      known.set(CHOCOLATE, { ...chocolate(), productGroup: NEW_GROUP, content: { amount: 1, unit } });
    } });
    await searchFor(user, CHOCOLATE);
    await valued(name, 'Milk chocolate');
    expect(choice('Product group')).toHaveValue('');
    expect(choice('Product group')).not.toHaveAccessibleDescription();
    expect(text('Amount')).toHaveValue('');
    expect(section('Barcode').getByText('Filled in: Name, Description, Nutrition. Please check it.')).toBeInTheDocument();
    const arrived = arrivalAt(router, '/products/100');
    await user.click(button('Save'));
    await arrived;
    const body = await sent(created(server)[0]) as Record<string, unknown>;
    expect(body).not.toHaveProperty('productGroupId');
    expect(body).toMatchObject({ barcodes: [{ barcode: CHOCOLATE }] });
  });

  it('W05.3: a unit of the content that is no longer available is refused at its field', async () => {
    const { user, server, state } = await openWithChocolate();
    state.locations.units.units.find(({ id }) => id === GRAMS.id)!.active = false;
    await user.selectOptions(choice('Stock unit'), 'Piece');
    await user.click(button('Save')); // refused by the server: the units are read again
    await waitFor(() => expect(choice('Unit')).toHaveAccessibleDescription(/no longer available/));
    const requests = created(server).length;
    await user.click(button('Save'));
    await focused(() => choice('Unit'));
    expect(created(server)).toHaveLength(requests);
  });
});
