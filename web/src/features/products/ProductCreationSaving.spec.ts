import { screen, waitFor } from '@testing-library/vue';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { createProductInDialog, openProductCreation } from '@/shared/composables/productCreation';
import { settle } from '@/test/app';
import { appeared, arrivalAt, pageBecomes } from '@/test/events';
import { withPermissions, type FakeServer } from '@/test/fakeServer';
import { problem } from '@/test/masterData/masterDataServer';
import { expectBusyWithFocus, expectReady, holdAnswers, replace, sent } from '@/test/pageActions';
import {
  code, created, focused, handScanner, lookupsOf, MILK, name, open, openWithChocolate, pageShows, searchFor, valued,
} from '@/test/products/creationPage';
import { chocolate, CHOCOLATE, JUICE, LOOKUP_PATH } from '@/test/products/lookupServer';
import { button, check, choice, renderProducts, text, WRITER } from '@/test/products/productPages';
import { defaultSettings, PRODUCTS_PATH, type ProductsState } from '@/test/products/productsServer';

const SOURCE = `${PRODUCTS_PATH}/100/lookup-source`;
const PICTURE = `${PRODUCTS_PATH}/100/lookup-picture`;
const scan = handScanner();
afterEach(() => openProductCreation().value?.answer(undefined));
const status = () => document.getElementById('product-status');
const unreachable = () => pageBecomes(() => expect(status()).toHaveTextContent('The server cannot be reached.'));
const namesIn = ({ products }: ProductsState) => products.slice(6).map((product) => product.name);

/**
 * What becomes of the requests: `lost`, the server does what was sent and only that answer does not arrive; `stored`, the
 * same, and it cannot be asked either; `offline`, nothing arrives.
 */
function connection() {
  let quality: 'good' | 'lost' | 'stored' | 'offline' = 'good';
  const troubled = (server: FakeServer, method: string, path: string | RegExp, sample: string) => {
    const answer = server.handlerFor(method, sample);
    server.on(method, path, async (request) => {
      if (quality !== 'offline') {
        const answered = await answer(request);
        if (quality === 'good' || (quality === 'lost' && method === 'GET')) {
          return answered;
        }
      }
      throw new TypeError('no connection');
    });
  };
  return {
    is: (now: typeof quality) => {
      quality = now;
    },
    before: (server: FakeServer) => {
      troubled(server, 'POST', PRODUCTS_PATH, PRODUCTS_PATH);
      troubled(server, 'GET', PRODUCTS_PATH, PRODUCTS_PATH);
      troubled(server, 'GET', `/api/v1/barcodes/${CHOCOLATE}`, `/api/v1/barcodes/${CHOCOLATE}`);
    },
  };
}

/** Another product of the name "Rice", created earlier today. */
const olderRice = (state: ProductsState) => {
  state.products.push({ ...state.products[1]!, id: 50, name: 'Rice', description: 'From the shop' });
  state.createdAt = { 50: new Date().toISOString() };
};

describe('a save whose answer is lost (W05.5)', () => {
  it('W05.5: (a) a plain refusal afterwards is one: a product of the same name from today is not "created"', async () => {
    const line = connection();
    const { user, state, lookup } = await openWithChocolate({ before: line.before, arrange: olderRice });
    line.is('offline');
    await user.click(button('Save & next'));
    await unreachable();
    line.is('good');
    await replace(user, name(), 'Rice');
    await user.click(button('Save & next'));
    await waitFor(() => expect(name()).toHaveAccessibleDescription(/already used/));
    expect(screen.queryByText(/“.+” has been created/)).toBeNull();
    expect(code()).toHaveValue(CHOCOLATE);
    expect(namesIn(state)).toEqual(['Rice']);
    expect(lookup.sources).toEqual([]);
  });

  it('W05.5: (b) nor when the refusal itself is lost', async () => {
    const line = connection();
    const { user, state } = await openWithChocolate({ before: line.before, arrange: olderRice });
    await replace(user, name(), 'Rice');
    line.is('lost');
    await user.click(button('Save & next'));
    await unreachable();
    expect(name()).toHaveValue('Rice');
    expect(screen.queryByText(/“.+” has been created/)).toBeNull();
    line.is('good');
    await user.click(button('Save & next'));
    await waitFor(() => expect(name()).toHaveAccessibleDescription(/already used/));
    expect(namesIn(state)).toEqual(['Rice']);
  });

  it('W05.5: (b) without a barcode the name alone does not make a product the one that was sent', async () => {
    const line = connection();
    const { user } = await open({ before: line.before, arrange: olderRice });
    await user.type(name(), 'Rice');
    line.is('lost');
    await user.click(button('Save & next'));
    await unreachable();
    expect(screen.queryByText(/“.+” has been created/)).toBeNull();
    expect(name()).toHaveValue('Rice');
  });

  it('W05.5: the same product saved again after a lost answer is found, not created twice', async () => {
    const line = connection();
    const { user, server } = await open({ before: line.before });
    await user.type(name(), 'Barley');
    line.is('stored');
    await user.click(button('Save & next'));
    await unreachable();
    line.is('good');
    await user.click(button('Save & next'));
    await pageShows('“Barley” has been created.');
    expect(created(server)).toHaveLength(1);
    await focused(code);
    expect(name()).toHaveValue('');
  });

  it('W05.5: (c) the uncertainty ends with the product: the next one is judged for itself', async () => {
    const line = connection();
    const { user } = await openWithChocolate({ before: line.before });
    await replace(user, name(), 'Barley');
    line.is('stored');
    await user.click(button('Save & next'));
    await unreachable();
    line.is('good');
    await scan(user, JUICE);
    await user.click(await screen.findByRole('button', { name: 'Discard this product and search' }));
    await valued(name, 'Apple juice');
    await replace(user, name(), 'Barley');
    await user.click(button('Save & next'));
    await waitFor(() => expect(name()).toHaveAccessibleDescription(/already used/));
    expect(screen.queryByText(/“Barley” has/)).toBeNull();
    expect(code()).toHaveValue(JUICE);
  });

  it('W05.5: (d) what was entered after the lost answer is not reported as saved; the product is named, the input stays', async () => {
    const line = connection();
    const { user, state, server } = await open({ before: line.before });
    await user.type(name(), 'Barley');
    line.is('stored');
    await user.click(button('Save & next'));
    await unreachable();
    line.is('good');
    await user.type(text('Description'), 'Pearled');
    await user.click(button('Save & next'));
    await pageShows('“Barley” has already been created by your earlier attempt to save.');
    await waitFor(() => expect(document.activeElement).toHaveTextContent('“Barley” has already been created'));
    expect(screen.getByRole('link', { name: 'Go to “Barley”' })).toHaveAttribute('href', '/products/100');
    expect(screen.queryByText('“Barley” has been created.')).toBeNull();
    expect(text('Description')).toHaveValue('Pearled');
    expect(created(server)).toHaveLength(1);
    expect(state.products.at(-1)?.description).toBeUndefined();
    await user.click(button('Discard the input and go on'));
    await pageShows('“Barley” has been created.');
    await focused(code);
    expect(text('Description')).toHaveValue('');
  });

  it('W05.5: (d) picture and origin follow for the product of the earlier attempt', async () => {
    const line = connection();
    const { user, state, lookup } = await openWithChocolate({ before: line.before });
    line.is('stored');
    await user.click(button('Save & next'));
    await unreachable();
    line.is('good');
    await replace(user, name(), 'Chocolate bar');
    await user.click(button('Save & next'));
    await pageShows('“Milk chocolate” has already been created by your earlier attempt');
    await waitFor(() => expect(lookup.sources).toEqual([{ productId: 100, code: CHOCOLATE }]));
    await waitFor(() => expect(state.products.at(-1)?.pictureFileId).toBeDefined());
    expect(name()).toHaveValue('Chocolate bar');
  });

  it('W05.5: (d) the notice stays when what was entered is refused, until the product is opened or the input discarded', async () => {
    const line = connection();
    const { user, server } = await open({ before: line.before });
    await user.type(name(), 'Barley');
    line.is('stored');
    await user.click(button('Save & next'));
    await unreachable();
    line.is('good');
    await user.type(text('Description'), 'Pearled');
    await user.click(button('Save & next'));
    await pageShows('“Barley” has already been created by your earlier attempt to save.');
    await user.click(button('Save & next'));
    await waitFor(() => expect(name()).toHaveAccessibleDescription(/already used/));
    expect(created(server)).toHaveLength(2);
    expect(name()).toHaveFocus();
    expect(screen.getByText(/“Barley” has already been created/)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Go to “Barley”' })).toHaveAttribute('href', '/products/100');
    await replace(user, name(), 'Pearl barley');
    await user.click(button('Save & next'));
    await pageShows('“Pearl barley” has been created.');
    expect(screen.queryByText(/“Barley” has already been created/)).toBeNull();
  });

  it('W05.5, D74: a product of which nobody knows whose it is gets neither picture nor origin', async () => {
    const line = connection();
    const { user, server, state } = await openWithChocolate({ before: line.before });
    line.is('stored');
    await user.click(button('Save & next'));
    await unreachable();
    state.createdAt[100] = new Date(Date.now() - 6 * 60_000).toISOString();
    line.is('good');
    await user.click(button('Save & next'));
    await pageShows('“Milk chocolate” is there with everything you entered, but it is not known whether');
    await settle();
    expect(server.requests.filter(({ method, url }) => method === 'PUT' && url.includes('/lookup-'))).toEqual([]);
  });

  it('W05.5, D74: it stays unknown whose it is, however often the name is refused', async () => {
    const line = connection();
    const { user, server, state } = await open({ before: line.before });
    await user.type(name(), 'Barley');
    line.is('stored');
    await user.click(button('Save & next'));
    await unreachable();
    state.createdAt[100] = new Date(Date.now() - 6 * 60_000).toISOString();
    line.is('good');
    for (const requests of [1, 2, 3]) { // found before anything is sent, then twice after a refusal
      await user.click(button('Save & next'));
      await waitFor(() => expect(created(server)).toHaveLength(requests));
      await waitFor(() => expect(button('Save & next')).not.toHaveAttribute('aria-busy'));
      await settle();
      await pageShows('“Barley” is there with everything you entered, but it is not known whether');
      expect(document.body).not.toHaveTextContent('is already used');
    }
  });

  it('W05.5: (d) the product of the earlier attempt gets the picture and origin of its own barcode', async () => {
    const line = connection();
    const { user, state, lookup } = await openWithChocolate({ before: line.before });
    line.is('stored');
    await user.click(button('Save & next'));
    await unreachable();
    line.is('good');
    await searchFor(user, JUICE);
    await valued(name, 'Apple juice');
    await user.click(button('Save & next'));
    await pageShows('“Milk chocolate” has already been created by your earlier attempt');
    await waitFor(() => expect(lookup.sources).toEqual([{ productId: 100, code: CHOCOLATE }]));
    await waitFor(() => expect(state.products.at(-1)?.pictureFileId).toBeDefined());
    expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull();
  });

  it('W05.5: the uncertainty ends with a definite answer: an equal product somebody creates later is not "created"', async () => {
    const line = connection();
    const { user, state } = await open({ before: line.before, arrange: olderRice });
    await user.type(name(), 'Barley');
    line.is('offline');
    await user.click(button('Save & next'));
    await unreachable();
    line.is('good');
    await replace(user, name(), 'Rice');
    await user.click(button('Save & next'));
    await waitFor(() => expect(name()).toHaveAccessibleDescription(/already used/));
    state.products.push({ ...state.products[1]!, id: 60, name: 'Barley', defaultLocationId: 1,
      productGroupId: undefined, defaultDueDays: undefined }); // what was sent first
    await replace(user, name(), 'Barley');
    await user.click(button('Save & next'));
    await waitFor(() => expect(name()).toHaveAccessibleDescription(/already used/));
    expect(screen.queryByText(/“Barley” has/)).toBeNull();
  });

  it('W05.5: a request that was still on its way when the page asked is found by the next save', async () => {
    let arrives: (() => Response | Promise<Response>) | undefined;
    const { user, server } = await open({ before: (fake) => {
      const create = fake.handlerFor('POST', PRODUCTS_PATH);
      fake.on('POST', PRODUCTS_PATH, (request) => {
        if (arrives !== undefined) {
          return create(request);
        }
        const late = request.clone();
        arrives = () => create(late);
        throw new TypeError('no connection');
      });
    } });
    await user.type(name(), 'Barley');
    await user.click(button('Save & next'));
    await unreachable();
    await arrives?.();
    await user.click(button('Save & next'));
    await pageShows('“Barley” has been created.');
    expect(created(server)).toHaveLength(1);
  });

  it('W05.5, FM-NU-2: the reference the server adds to nutrition values does not make it another product', async () => {
    const line = connection();
    const { user, server, state } = await open({ before: line.before });
    await user.type(name(), 'Barley');
    await user.click(button('Show nutrition values'));
    await user.type(text('Fat (g)'), '2');
    line.is('lost');
    await user.click(button('Save & next'));
    await pageShows('“Barley” has been created.');
    const body = await sent(created(server)[0]) as { nutrition: object };
    expect(body.nutrition).toEqual({ fat: 2 });
    expect(state.products.at(-1)?.nutrition).toEqual({ refAmount: 100, refUnitId: 1, fat: 2 });
  });

  it('W05.5: a product is the one that was sent only with the same content of its barcode', async () => {
    const line = connection();
    const { user, server, state } = await openWithChocolate({ before: line.before });
    line.is('stored');
    await user.click(button('Save & next'));
    await unreachable();
    // the same in every property but the content of the barcode
    state.barcodes.splice(0, state.barcodes.length, ...state.barcodes.map((entry) =>
      (entry.barcode === CHOCOLATE ? { ...entry, amount: 250 } : entry)));
    line.is('good');
    await user.click(button('Save & next'));
    await waitFor(() => expect(created(server)).toHaveLength(2));
    await waitFor(() => expect(status()).toHaveTextContent('Please correct the marked fields.'));
    expect(screen.queryByText(/“.+” has/)).toBeNull();
    expect(name()).toHaveValue('Milk chocolate');
  });

  it('W05.5, W00.7: an answer of a proxy without a reason is said with a text of the page', async () => {
    const { user } = await open({ before: (server) => server.on('POST', PRODUCTS_PATH, () =>
      new Response('bad gateway', { status: 502 })) });
    await user.type(name(), 'Barley');
    await user.click(button('Save'));
    await waitFor(() => expect(status()).toHaveTextContent('The server could not process this.'));
  });
});

describe('after "save & next" (W05.5)', () => {
  it('Q-UX-1, W05.5: while "Save & next" runs it keeps the focus and takes no second press', async () => {
    const held = holdAnswers('POST', PRODUCTS_PATH);
    const { user, server } = await openWithChocolate({ before: held.before });
    button('Save & next').focus();
    await user.keyboard('{Enter}');
    await waitFor(() => expect(created(server)).toHaveLength(1));
    await settle();
    expectBusyWithFocus(button('Save & next'));
    expect(button('Save')).toHaveAttribute('aria-disabled', 'true');
    expect(button('Save')).not.toHaveAttribute('aria-busy');
    await user.click(button('Save & next'));
    await user.click(button('Save'));
    held.open();
    await pageShows('“Milk chocolate” has been created');
    expect(created(server)).toHaveLength(1);
  });

  it('Q-UX-1, W05.5: "Save & next" by its keys while the focus is on "Save": it stays there, only the other one is busy', async () => {
    const held = holdAnswers('POST', PRODUCTS_PATH);
    const { user, server } = await openWithChocolate({ before: held.before });
    button('Save').focus();
    await user.keyboard('{Control>}{Enter}{/Control}');
    await waitFor(() => expect(created(server)).toHaveLength(1));
    await settle();
    expect(button('Save')).toHaveFocus();
    expect(button('Save')).not.toHaveAttribute('aria-busy');
    expect(button('Save & next')).toHaveAttribute('aria-busy', 'true');
    held.open();
    await pageShows('“Milk chocolate” has been created');
  });

  it('W05.1, W05.5: a barcode scanned into the empty field while the product is saved waits for the next one', async () => {
    const answers = holdAnswers('POST', PRODUCTS_PATH);
    const { user, server } = await open({ before: answers.before });
    await user.type(name(), 'My chocolate');
    await user.selectOptions(choice('Stock unit'), 'Gram');
    await user.click(code());
    await user.keyboard('{Control>}{Enter}{/Control}');
    await waitFor(() => expect(created(server)).toHaveLength(1));
    expect(code()).toHaveFocus();
    await scan(user, CHOCOLATE);
    await pageShows(`Scanned: ${CHOCOLATE}.`);
    await settle();
    expect(code()).toHaveValue('');
    expect(lookupsOf(server, CHOCOLATE)).toHaveLength(0);
    answers.open();
    await pageShows('“My chocolate” has been created.');
    await valued(name, 'Milk chocolate');
    expect(code()).toHaveValue(CHOCOLATE);
    expect(screen.queryByText(new RegExp(`Scanned: ${CHOCOLATE}`))).toBeNull();
  });

  describe('a button that has the focus when Ctrl+Enter saves (Q-UX-1)', () => {
    type Page = Awaited<ReturnType<typeof open>>;

    /** Saves by the keys; the button keeps the focus, takes no press and is not said to be busy. */
    async function savesBeside({ user, server }: Page, label: string, answers: ReturnType<typeof holdAnswers>) {
      expectReady(button(label));
      const before = created(server).length;
      button(label).focus();
      await user.keyboard('{Control>}{Enter}{/Control}');
      await waitFor(() => expect(created(server)).toHaveLength(before + 1));
      await settle();
      const requests = server.requests.length;
      expect(button(label)).toHaveFocus();
      expect(button(label)).toHaveAttribute('aria-disabled', 'true');
      expect(button(label)).not.toHaveAttribute('aria-busy');
      await user.click(button(label));
      await settle();
      expect(server.requests).toHaveLength(requests);
      expect(button(label)).toHaveFocus();
      answers.open();
      await settle();
      await pageBecomes(() => expectReady(button('Save & next')));
      expect(document.body).not.toHaveFocus();
    }

    it.each(['Search again', 'Add the barcode to “Milk”'])('W05.1, Q-UX-1: "%s" keeps it', async (label) => {
      const answers = holdAnswers('POST', PRODUCTS_PATH);
      const page = await open({ before: answers.before, arrange: (_state, _server, { known }) => {
        known.set(CHOCOLATE, { ...chocolate(), name: 'Whole Milk' });
      } });
      await searchFor(page.user, CHOCOLATE);
      await valued(name, 'Whole Milk');
      await settle();
      await savesBeside(page, label, answers);
    });

    it('W05.1, W05.5, Q-UX-1: "Discard this product and search" of a waiting barcode keeps it', async () => {
      const answers = holdAnswers('POST', PRODUCTS_PATH);
      const page = await openWithChocolate({ before: answers.before });
      await scan(page.user, JUICE);
      await pageShows(`Scanned: ${JUICE}.`);
      await savesBeside(page, 'Discard this product and search', answers);
    });

    it('W05.1, W05.5, Q-UX-1: so does "Search for it now", and it stays that button', async () => {
      const answers = holdAnswers('POST', PRODUCTS_PATH);
      const page = await open({ before: answers.before });
      await page.user.type(name(), 'My chocolate');
      await page.user.selectOptions(choice('Stock unit'), 'Gram');
      await scan(page.user, CHOCOLATE);
      await pageShows(`Scanned: ${CHOCOLATE}.`);
      await savesBeside(page, 'Search for it now', answers);
      await valued(() => text('Description'), 'Example Brand');
    });

    it('W05.5, Q-UX-1: so does "Discard the input and go on" beside a product created before', async () => {
      const line = connection();
      const answers = holdAnswers('POST', PRODUCTS_PATH, () => isHeld);
      let isHeld = false;
      const page = await open({ before: (server) => {
        line.before(server);
        answers.before(server);
      } });
      await page.user.type(name(), 'Barley');
      line.is('stored');
      await page.user.click(button('Save & next'));
      await unreachable();
      line.is('good');
      await page.user.type(text('Description'), 'Pearled');
      await page.user.click(button('Save & next'));
      await pageShows('“Barley” has already been created by your earlier attempt to save.');
      await replace(page.user, name(), 'Pearl barley');
      isHeld = true;
      await savesBeside(page, 'Discard the input and go on', answers);
    });

    it('W05.1, FM-P-5, Q-UX-1: so it does while a barcode is being added to a product there is', async () => {
      const path = `${PRODUCTS_PATH}/1/barcodes`;
      const answers = holdAnswers('POST', path);
      const { user, server } = await open({ before: answers.before, arrange: (_state, _server, { known }) => {
        known.set(CHOCOLATE, { ...chocolate(), name: 'Whole Milk' });
      } });
      await searchFor(user, CHOCOLATE);
      await valued(name, 'Whole Milk');
      await settle();
      await scan(user, JUICE);
      await pageShows(`Scanned: ${JUICE}.`);
      await user.click(button('Add the barcode to “Milk”'));
      await waitFor(() => expect(server.requestsTo('POST', path)).toHaveLength(1));
      const discard = button('Discard this product and search');
      discard.focus();
      await user.keyboard('{Enter}');
      await user.click(discard);
      await settle();
      expect(discard).toHaveFocus();
      expect(discard).toHaveAttribute('aria-disabled', 'true');
      expect([(code() as HTMLInputElement).value, (name() as HTMLInputElement).value]).toEqual([CHOCOLATE, 'Whole Milk']);
      answers.open();
      await pageShows(`The barcode ${CHOCOLATE} now belongs to “Milk”.`);
      await valued(code, JUICE);
    });

    /** The creation as a dialog above another page, with a product ready to be saved. */
    async function openCalled(entered: { name?: string }, before: (server: FakeServer) => void) {
      const app = await renderProducts('/products', { before, arrange: (_state, server, { known }) => {
        server.settings.push(...defaultSettings(1, 1));
        known.set(CHOCOLATE, { ...chocolate(), name: 'Whole Milk' });
      } });
      const answered = vi.fn();
      void createProductInDialog(entered).then(answered);
      await appeared('[role="dialog"] .product-creation');
      await pageBecomes(() => expect(choice('Stock unit')).toHaveDisplayValue('Gram'));
      await settle();
      return { ...app, answered };
    }

    it('W05.5, W05.6, Q-UX-1: "Use …" of a product created before hands nothing over while another is saved', async () => {
      const line = connection();
      const answers = holdAnswers('POST', PRODUCTS_PATH, () => isHeld);
      let isHeld = false;
      const page = await openCalled({ name: 'Barley' }, (server) => {
        line.before(server);
        answers.before(server);
      });
      line.is('stored');
      await page.user.click(button('Save'));
      await unreachable();
      line.is('good');
      await page.user.type(text('Description'), 'Pearled');
      await page.user.click(button('Save'));
      await pageShows('“Barley” has already been created by your earlier attempt to save.');
      await replace(page.user, name(), 'Pearl barley');
      isHeld = true;
      const use = button('Use “Barley”');
      const before = created(page.server).length;
      use.focus();
      await page.user.keyboard('{Control>}{Enter}{/Control}');
      await waitFor(() => expect(created(page.server)).toHaveLength(before + 1));
      await settle();
      await page.user.click(use);
      await settle();
      expect(page.answered).not.toHaveBeenCalled();
      expect(use).toHaveFocus();
      expect(use).toHaveAttribute('aria-disabled', 'true');
      expect(name()).toHaveValue('Pearl barley');
      answers.open();
      await waitFor(() => expect(page.answered).toHaveBeenCalledWith(expect.objectContaining({ name: 'Pearl barley' })));
    });

    it.each(['its button', 'Enter'])('W05.1, W05.6, FM-P-5: while a barcode is being added to a product, no other is searched '
      + 'for (%s), so none hands its product over', async (how) => {
      const path = `${PRODUCTS_PATH}/1/barcodes`;
      const answers = holdAnswers('POST', path);
      const { user, server, answered } = await openCalled({}, answers.before);
      await searchFor(user, CHOCOLATE);
      await user.click(await screen.findByRole('button', { name: 'Add the barcode to “Milk”' }));
      await waitFor(() => expect(server.requestsTo('POST', path)).toHaveLength(1));
      await replace(user, code(), MILK);
      if (how === 'Enter') {
        await user.keyboard('{Enter}');
      } else {
        await user.click(button('Search'));
        expect(button('Search')).toHaveFocus();
        expect(button('Search')).toHaveAttribute('aria-disabled', 'true');
      }
      await settle();
      const use = screen.queryByRole('button', { name: 'Use “Milk”' });
      if (use !== null) {
        await user.click(use);
        await settle();
      }
      expect(answered).not.toHaveBeenCalled();
      expect(lookupsOf(server, MILK)).toHaveLength(0);
      answers.open();
      await waitFor(() => expect(answered).toHaveBeenCalledTimes(1));
      expect(answered).toHaveBeenCalledWith(expect.objectContaining({ id: 1 }));
    });

    it('W05.1, Q-UX-1: "Stop searching" goes with its search; the field of the barcode has the focus then', async () => {
      const lookup = holdAnswers('GET', `${LOOKUP_PATH}/${CHOCOLATE}`);
      const answers = holdAnswers('POST', PRODUCTS_PATH);
      const { user, server } = await open({ before: (fake) => {
        lookup.before(fake);
        answers.before(fake);
      } });
      await user.type(name(), 'My chocolate');
      await user.selectOptions(choice('Stock unit'), 'Gram');
      await searchFor(user, CHOCOLATE);
      await pageShows(`Searching for ${CHOCOLATE}.`);
      button('Stop searching').focus();
      await user.keyboard('{Control>}{Enter}{/Control}');
      await waitFor(() => expect(created(server)).toHaveLength(1));
      await settle();
      expect(code()).toHaveFocus();
      answers.open();
      lookup.open();
      await pageShows('“My chocolate” has been created.');
    });
  });

  it('W05.5, W00.7: the emptied form shows no message, wherever the focus was', async () => {
    const { user } = await openWithChocolate();
    await user.click(name());
    await user.keyboard('{Control>}{Enter}{/Control}');
    await pageShows('“Milk chocolate” has been created.');
    await focused(code);
    await settle();
    expect(name()).toHaveValue('');
    expect(name()).not.toHaveAttribute('aria-invalid', 'true');
    expect(screen.queryByText('Please fill in this field.')).toBeNull();
  });

  it('W05.5: nothing of the last products comes back with a barcode typed for the next one', async () => {
    const { user } = await openWithChocolate();
    await replace(user, code(), JUICE);
    await user.type(name(), 'Mine');
    await user.click(button('Save & next'));
    await pageShows('“Mine” has been created.');
    await focused(code);
    await user.type(code(), CHOCOLATE);
    expect(name()).toHaveValue('');
    expect(screen.queryByText('✓ From the barcode search')).toBeNull();
  });

  it('W05.5: saving ends a search that still runs; its answer does not reach the next product', async () => {
    const answers = holdAnswers('GET', `${LOOKUP_PATH}/${CHOCOLATE}`);
    const { user } = await open({ before: answers.before });
    await searchFor(user, CHOCOLATE);
    await user.type(name(), 'Mine');
    await user.click(button('Save & next'));
    await pageShows('“Mine” has been created.');
    answers.open();
    await settle();
    expect(name()).toHaveValue('');
    expect(text('Description')).toHaveValue('');
  });

  it('W05.5: an answer of the search that comes while the save runs fills in nothing', async () => {
    const answers = holdAnswers('GET', `${LOOKUP_PATH}/${CHOCOLATE}`);
    const saves = holdAnswers('POST', PRODUCTS_PATH);
    const { user, server } = await open({ before: (fake) => {
      answers.before(fake);
      saves.before(fake);
    } });
    await searchFor(user, CHOCOLATE);
    await user.type(name(), 'Mine');
    await user.click(button('Save & next'));
    await waitFor(() => expect(created(server)).toHaveLength(1));
    answers.open();
    await settle();
    expect(text('Description')).toHaveValue('');
    saves.open();
    await pageShows('“Mine” has been created.');
  });

  it('W05.5, D34: no origin is recorded when nothing of the service is left', async () => {
    const { user, lookup, server, router } = await openWithChocolate();
    await replace(user, name(), 'Mine');
    await user.clear(text('Description'));
    await user.selectOptions(choice('Product group'), 'No group');
    await user.clear(text('Amount'));
    await user.selectOptions(choice('Unit'), 'Not specified');
    await user.click(check('Take over the picture from Open Food Facts'));
    await user.click(button('Show nutrition values'));
    for (const field of ['Energy (kcal)', 'Fat (g)', 'of which saturates (g)', 'Carbohydrates (g)', 'of which sugars (g)', 'Protein (g)',
      'Salt (g)']) {
      await user.clear(text(field));
    }
    const arrived = arrivalAt(router, '/products/100');
    await user.click(button('Save'));
    await arrived;
    expect(server.requestsTo('PUT', SOURCE)).toHaveLength(0);
    expect(lookup.sources).toEqual([]);
  });

  it('W05.5: "try again" leads the focus to what it brought', async () => {
    const { user, lookup } = await openWithChocolate({ arrange: (_state, _server, { pictureProblems }) => {
      pictureProblems.set(CHOCOLATE, 'LOOKUP_PICTURE_NOT_LOADED');
    } });
    await user.click(button('Save & next'));
    await pageShows('has been created, but without the picture');
    await user.click(button('Try again'));
    await focused(() => screen.getByText(/but without the picture/).closest<HTMLElement>('[tabindex]')!);
    lookup.pictureProblems.clear();
    await user.click(button('Try again'));
    await pageShows('“Milk chocolate” has its picture now.');
    await focused(() => screen.getByText('“Milk chocolate” has its picture now.'));
  });

  it('W05.5: "try again" does not ask for a picture that is already there', async () => {
    const { user, server, state } = await openWithChocolate({ before: (fake) => {
      const take = fake.handlerFor('PUT', PICTURE);
      fake.on('PUT', PICTURE, async (request) => {
        await take(request);
        throw new TypeError('connection lost');
      });
    } });
    await user.click(button('Save & next'));
    await pageShows('but without the picture: The server did not answer.');
    expect(state.products.at(-1)?.pictureFileId).toBeDefined();
    await user.click(button('Try again'));
    await pageShows('“Milk chocolate” has its picture now.');
    expect(server.requestsTo('PUT', PICTURE)).toHaveLength(1);
  });

  it('W05.5: what is missing is said on the next page when the user has left meanwhile', async () => {
    const answers = holdAnswers('PUT', PICTURE);
    const { user, router } = await openWithChocolate({ arrange: (_state, server, { pictureProblems }) => {
      pictureProblems.set(CHOCOLATE, 'LOOKUP_PICTURE_NOT_LOADED');
      answers.before(server);
    } });
    await user.click(button('Save & next'));
    await pageShows('“Milk chocolate” has been created.');
    await focused(code);
    await router.push('/products');
    answers.open();
    await pageShows('“Milk chocolate” has been created, but without the picture');
  });
});

describe('the session ends before picture and origin (W05.5)', () => {
  const me = withPermissions(...WRITER);
  const other = { ...me, id: me.id + 1, username: 'other' };

  /** Saves, is signed out by the answer to the origin, and signs in as `next`. */
  async function signInAgain(action: string, next: typeof me, ...waiting: string[]) {
    const app = await openWithChocolate({ before: (server) => {
      const record = server.handlerFor('PUT', SOURCE);
      let isFirst = true;
      server.on('PUT', SOURCE, (request) => {
        if (isFirst) {
          isFirst = false;
          server.user = null;
          return problem(401, 'UNAUTHENTICATED');
        }
        return record(request);
      });
      server.on('POST', '/api/v1/auth/login', () => {
        server.user = next;
        return Response.json(next);
      });
    } });
    if (waiting.length > 0) {
      await scan(app.user, ...waiting);
      await pageShows(`Scanned: ${waiting.join(', ')}.`);
    }
    await app.user.click(button(action));
    await appeared('input[type="password"]');
    await app.user.type(screen.getByLabelText('User name'), 'somebody');
    await app.user.type(screen.getByLabelText('Password'), 'something');
    await app.user.click(button('Sign in'));
    await appeared('.product-creation');
    await settle();
    return app;
  }

  it.each(['Save', 'Save & next'])('W05.5: after "%s" the same user is told what is missing and can make up for it', async (action) => {
    const { user, state, lookup } = await signInAgain(action, me);
    await pageShows('“Milk chocolate” has been created, but without the picture: Your session had ended.');
    await pageShows('where its data come from could not be recorded: Your session had ended.');
    expect(screen.getAllByText(/but without the picture/)).toHaveLength(1); // not in the notice area as well
    await user.click(screen.getAllByRole('button', { name: 'Try again' })[0]!);
    await waitFor(() => expect(lookup.sources).toEqual([{ productId: 100, code: CHOCOLATE }]));
    await user.click(await screen.findByRole('button', { name: 'Try again' }));
    await waitFor(() => expect(state.products.at(-1)?.pictureFileId).toBeDefined());
    expect(screen.queryByRole('button', { name: 'Try again' })).toBeNull();
  });

  it.each(['Save', 'Save & next'])('W05.5, H10: after "%s" another user is told nothing of it', async (action) => {
    await signInAgain(action, other);
    expect(document.body).not.toHaveTextContent('Milk chocolate');
    expect(document.body).not.toHaveTextContent('without the picture');
    expect(document.body).not.toHaveTextContent('web.lookup.');
  });

  it('W05.5: nor of the barcodes that waited', async () => {
    await signInAgain('Save', other, JUICE);
    expect(document.body).not.toHaveTextContent(JUICE);
  });
});

describe('the product created last in the group (W05.2)', () => {
  it('W05.2: an inactive product and a dish are no example', async () => {
    const { user } = await open({ arrange: ({ products }) => {
      const flour = products[1]!;
      products.push({ ...flour, id: 9, name: 'Rye bread', defaultDueDays: 5 },
        { ...flour, id: 10, name: 'Old bread', defaultDueDays: 6, active: false },
        { ...flour, id: 11, name: 'Bread soup', defaultDueDays: 7, kind: 'DISH' });
    } });
    await user.selectOptions(choice('Product group'), 'Bread');
    await waitFor(() => expect(screen.getByDisplayValue('5')).toHaveAccessibleDescription('✓ As for “Rye bread”'));
  });
});
