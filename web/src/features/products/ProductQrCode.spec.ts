import { screen, within } from '@testing-library/vue';
import { describe, expect, it, vi } from 'vitest';
import { arrivalAt } from '@/test/events';
import { settle } from '@/test/app';
import { ENTRIES_PATH, PRINT_PATH } from '@/test/labels/labelsServer';
import { renderQrCode } from '@/test/labels/productLabels';
import { switchLanguage } from '@/test/languageSwitch';
import { problem } from '@/test/masterData/masterDataServer';
import { holdAnswers, replace } from '@/test/pageActions';
import { button, expectFocusOnPage, READER, text } from '@/test/products/productPages';
import { PRODUCTS_PATH } from '@/test/products/productsServer';

type QrCodePage = Awaited<ReturnType<typeof renderQrCode>>;
const FIELD = 'Label text of Milk';
const EDIT = 'Change the label text of Milk';
const UNSAVED = /a label always shows the text that is saved/;
const part = () => within(screen.getByRole('region', { name: 'QR code' }));
const words = () => part().getByText(/^On a label of the format/);
const wordsAre = (expected: RegExp) => vi.waitFor(() => expect(words()).toHaveTextContent(expected));
const change = async (user: QrCodePage['user'], value: string) => {
  await user.click(await screen.findByRole('button', { name: EDIT }));
  await replace(user, text(FIELD), value);
};
/** What was sent for the product. */
const bodies = (server: QrCodePage['server']) =>
  Promise.all(server.requestsTo('PATCH', PRODUCTS_PATH).map(async (request) =>
    ((await request.clone().json()) as { products: unknown[] }).products[0]));

describe('the QR code of a product (W04.8)', () => {
  it('W04.8, FM-QR-1: the code is a picture with a name; without a label text the label shows the name', async () => {
    await renderQrCode(1, 'Milk', { arrange: ({ products }) => {
      delete products[0]!.labelText;
    } });
    expect(part().getByRole('img', { name: 'QR code of “Milk”' })).toHaveAttribute('src', expect.stringMatching(/\/api\/v1\/products\/1\/qr/));
    expect(part().getByText('Milk (name)')).toBeInTheDocument();
    await wordsAre(/^On a label of the format “A4 · 24 labels”: Milk$/);
    await expectFocusOnPage();
  });

  it('W04.8, FM-QR-3: the preview is the one of the default format and follows the text as it is typed', async () => {
    const { user, server } = await renderQrCode(1, 'Milk', { defaultFormat: 2 });
    await wordsAre(/A4 · 65 labels/);
    await change(user, 'Whole milk of the farm beside the river with a lot of cream');
    expect(text(FIELD)).toHaveFocus();
    await wordsAre(/… – shortened, as the text does not fit$/);
    expect(words()).toHaveAttribute('role', 'status');
    await replace(user, text(FIELD), 'Whole');
    await wordsAre(/: Whole$/);
    expect(server.requestsTo('PATCH', PRODUCTS_PATH)).toHaveLength(0);
  });

  it('W04.8, W27.2: an inactive default format gives way to the first active one; without any the tab says so', async () => {
    await renderQrCode(1, 'Milk', { defaultFormat: 4 });
    await wordsAre(/A4 · 24 labels/);
  });

  it('W04.8, W27.2: without an active format the tab says so and shows the code all the same', async () => {
    const { server } = await renderQrCode(1, 'Milk', { labels: (labels) => {
      labels.formats.splice(0);
    } });
    await vi.waitFor(() => expect(part().queryByText(/format/i)).toBeInTheDocument());
    expect(part().getByRole('img', { name: 'QR code of “Milk”' })).toBeInTheDocument();
    expect(server.requestsTo('POST', PRINT_PATH)).toHaveLength(0);
  });

  it('W04.8, Q-UX-1: saved with the keyboard; the focus returns, the label shows the text, an empty one shows the name',
    async () => {
      const { user, server, stored } = await renderQrCode(1, 'Milk');
      const { version } = stored();
      await change(user, 'Fresh milk');
      await user.keyboard('{Enter}'); // a scanner sends it: nothing is saved
      expect(server.requestsTo('PATCH', PRODUCTS_PATH)).toHaveLength(0);
      await user.keyboard('{Control>}{Enter}{/Control}');
      await vi.waitFor(() => expect(button(EDIT)).toHaveFocus());
      expect(await bodies(server)).toEqual([{ id: 1, version, labelText: 'Fresh milk' }]);
      expect(stored().labelText).toBe('Fresh milk');
      await wordsAre(/: Fresh milk$/);
      await user.click(button(EDIT));
      await user.clear(text(FIELD));
      await user.click(button('Save'));
      await vi.waitFor(() => expect(button(EDIT)).toHaveFocus());
      expect(stored().labelText).toBeUndefined();
      await wordsAre(/: Milk$/);
    });

  it('W04.8, FM-QR-3: more than 100 characters are refused at the field and not sent', async () => {
    const { user, server } = await renderQrCode(1, 'Milk');
    await change(user, 'x'.repeat(101));
    await user.click(button('Save'));
    await vi.waitFor(() => expect(text(FIELD)).toHaveAttribute('aria-invalid', 'true'));
    expect(text(FIELD)).toHaveFocus();
    expect(server.requestsTo('PATCH', PRODUCTS_PATH)).toHaveLength(0);
  });
});

describe('the label text beside the master data (W04.8, W00.7)', () => {
  it('W04.8: input in the master data stays and can be saved after the label text', async () => {
    const { user, stored, server, path } = await renderQrCode(1, 'Milk');
    await user.click(screen.getByRole('tab', { name: 'Master data' }));
    await vi.waitFor(() => expect(text('Description')).toBeInTheDocument());
    await user.type(text('Description'), ' of the farm');
    await user.click(screen.getByRole('tab', { name: 'QR code' }));
    await change(user, 'Fresh milk');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(button(EDIT)).toHaveFocus());
    expect(stored().description).toBe('Whole milk');
    await user.click(screen.getByRole('tab', { name: 'Master data' }));
    await vi.waitFor(() => expect(text('Description')).toHaveValue('Whole milk of the farm'));
    await user.click(button('Save'));
    await vi.waitFor(() => expect(stored().description).toBe('Whole milk of the farm'));
    expect(stored().labelText).toBe('Fresh milk');
    expect(server.requestsTo('PUT', path)).toHaveLength(1);
  });

  it('W04.8: what someone else changed in the master data is not overwritten by a form with input', async () => {
    const { user, stored } = await renderQrCode(1, 'Milk');
    await user.click(screen.getByRole('tab', { name: 'Master data' }));
    await vi.waitFor(() => expect(text('Description')).toBeInTheDocument());
    await user.type(text('Description'), ' mine');
    Object.assign(stored(), { description: 'Theirs', version: stored().version + 1 });
    await user.click(screen.getByRole('tab', { name: 'QR code' }));
    await change(user, 'Fresh milk');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(button(EDIT)).toHaveFocus()); // no question: nobody else changed the label text
    expect(stored()).toMatchObject({ labelText: 'Fresh milk', description: 'Theirs' });
    await user.click(screen.getByRole('tab', { name: 'Master data' }));
    await vi.waitFor(() => expect(text('Description')).toHaveValue('Whole milk mine'));
    await user.click(button('Save'));
    expect(await screen.findByRole('button', { name: 'Reload' })).toBeInTheDocument();
    expect(stored().description).toBe('Theirs');
  });

  it('W04.8, W00.7: a form without input follows what someone else changed; its next change is no conflict', async () => {
    const { user, stored } = await renderQrCode(1, 'Milk');
    Object.assign(stored(), { name: 'Oat milk', version: stored().version + 1 });
    await change(user, 'Fresh milk');
    await user.click(button('Save'));
    expect(await screen.findByRole('heading', { level: 1, name: 'Oat milk' })).toBeInTheDocument();
    await vi.waitFor(() => expect(stored().labelText).toBe('Fresh milk'));
    await user.click(screen.getByRole('tab', { name: 'Master data' }));
    await vi.waitFor(() => expect(text('Name')).toHaveValue('Oat milk'));
    await user.type(text('Description'), ' of the farm');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(stored().description).toBe('Whole milk of the farm'));
    expect(stored()).toMatchObject({ name: 'Oat milk', labelText: 'Fresh milk' });
    expect(screen.queryByRole('button', { name: 'Reload' })).toBeNull();
  });

  it('W04.8, W00.7: "keep mine" after someone else changed text and name: the form without input has the name', async () => {
    const { user, stored } = await renderQrCode(1, 'Milk');
    await change(user, 'Mine');
    Object.assign(stored(), { name: 'Oat milk', labelText: 'Theirs', version: stored().version + 1 });
    await user.click(button('Save'));
    await user.click(await screen.findByRole('button', { name: 'Keep mine' }));
    await user.click(button('Save'));
    await vi.waitFor(() => expect(stored().labelText).toBe('Mine'));
    await user.click(screen.getByRole('tab', { name: 'Master data' }));
    await vi.waitFor(() => expect(text('Name')).toHaveValue('Oat milk'));
    await user.type(text('Description'), ' of the farm');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(stored().description).toBe('Whole milk of the farm'));
    expect(stored().labelText).toBe('Mine');
  });

  it('W04.8, W00.7: a write the server could not make, though nobody changed the product, is said at the text', async () => {
    const { user, server, stored } = await renderQrCode(1, 'Milk');
    server.on('PATCH', PRODUCTS_PATH, () => problem(409, 'CONCURRENT_MODIFICATION'));
    await change(user, 'Fresh milk');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(text(FIELD)).toHaveAttribute('aria-invalid', 'true'));
    expect(text(FIELD)).toHaveValue('Fresh milk');
    expect(screen.queryByRole('button', { name: 'Keep mine' })).toBeNull();
    expect(server.requestsTo('PATCH', PRODUCTS_PATH)).toHaveLength(1);
    expect(stored().labelText).not.toBe('Fresh milk');
  });

  it('W04.8: a label text someone else changed is shown; "use the current one" takes it, the focus stays on the page', async () => {
    const { user, stored } = await renderQrCode(1, 'Milk');
    await change(user, 'Mine');
    Object.assign(stored(), { labelText: 'Theirs', version: stored().version + 1 });
    await user.click(button('Save'));
    const take = await screen.findByRole('button', { name: 'Use the current one' });
    expect(screen.getByText(/Its label text now: Theirs/)).toBeInTheDocument();
    await vi.waitFor(() => expect(take).toHaveFocus());
    await user.click(take);
    await vi.waitFor(() => expect(button(EDIT)).toHaveFocus());
    expect(part().getByText('Theirs', { selector: '.label-text__value' })).toBeInTheDocument();
    expect(stored().labelText).toBe('Theirs');
  });

  it('W04.8: a label text someone else changed is noticed also when the page has already read it', async () => {
    const { user, stored, server } = await renderQrCode(1, 'Milk');
    await change(user, 'Mine');
    Object.assign(stored(), { labelText: 'Theirs', version: stored().version + 1 });
    await user.click(button('Deactivate')); // refused: the page reads the product again
    await vi.waitFor(() => expect(server.requestsTo('PUT', `${PRODUCTS_PATH}/1`)).toHaveLength(1));
    await settle();
    await user.click(button('Save'));
    expect(await screen.findByRole('button', { name: 'Keep mine' })).toBeInTheDocument();
    expect(server.requestsTo('PATCH', PRODUCTS_PATH)).toHaveLength(0);
  });

  it('W04.8: the preview follows a label text someone else changed as soon as the page has read it', async () => {
    const { user, stored } = await renderQrCode(1, 'Milk');
    Object.assign(stored(), { labelText: 'Theirs', version: stored().version + 1 });
    await user.click(button('Deactivate')); // refused: the page reads the product again
    await wordsAre(/: Theirs$/);
  });

  it('W04.8: a label text saved while the master data are being saved waits for them: neither gets a conflict', async () => {
    const path = `${PRODUCTS_PATH}/1`;
    const held = holdAnswers('PUT', path);
    const { user, server, stored } = await renderQrCode(1, 'Milk', { labels: (_labels, server_) => held.before(server_) });
    await user.click(screen.getByRole('tab', { name: 'Master data' }));
    await vi.waitFor(() => expect(text('Description')).toBeInTheDocument());
    await user.type(text('Description'), ' of the farm');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(server.requestsTo('PUT', path)).toHaveLength(1));
    await user.click(screen.getByRole('tab', { name: 'QR code' }));
    await change(user, 'Fresh milk');
    await user.click(button('Save'));
    await settle();
    expect(server.requestsTo('PATCH', PRODUCTS_PATH)).toHaveLength(0);
    held.open();
    await vi.waitFor(() => expect(button(EDIT)).toHaveFocus());
    expect(stored()).toMatchObject({ labelText: 'Fresh milk', description: 'Whole milk of the farm' });
  });

  it('W04.8: a text being typed survives a change of the tab, and leaving the page asks', async () => {
    const { user, router } = await renderQrCode(1, 'Milk');
    await change(user, 'Half a te');
    await user.click(screen.getByRole('tab', { name: /^Barcodes/ }));
    await user.click(screen.getByRole('tab', { name: 'QR code' }));
    await vi.waitFor(() => expect(text(FIELD)).toHaveValue('Half a te'));
    void router.push('/products');
    expect(await screen.findByRole('alertdialog')).toBeInTheDocument();
  });

  it('W04.8: after a lost answer the text stays; saving again does not write a text that had been saved', async () => {
    const { user, server, stored } = await renderQrCode(1, 'Milk');
    const save = server.handlerFor('PATCH', PRODUCTS_PATH);
    server.on('PATCH', PRODUCTS_PATH, async (request) => {
      await save(request);
      throw new TypeError('connection lost');
    });
    await change(user, 'Fresh milk');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(text(FIELD)).toHaveAttribute('aria-invalid', 'true'));
    expect(text(FIELD)).toHaveValue('Fresh milk');
    await settle();
    await user.click(button('Save'));
    await vi.waitFor(() => expect(button(EDIT)).toHaveFocus());
    expect(server.requestsTo('PATCH', PRODUCTS_PATH)).toHaveLength(1);
    expect(stored().labelText).toBe('Fresh milk');
  });

  /** The label text is saved, its answer lost, while the master data have input; `meanwhile`, then it is saved again. */
  async function saveAgainAfterLostAnswer(meanwhile: (app: QrCodePage) => Promise<unknown>) {
    const app = await loseAnswer();
    const { user } = app;
    await meanwhile(app);
    await settle();
    await user.click(button('Save'));
    await vi.waitFor(() => expect(button(EDIT)).toBeInTheDocument());
    await saveMasterData(app);
    return app;
  }

  /** The description has input, the label text was saved, its answer was lost. */
  async function loseAnswer(afterwards: (stored: ReturnType<QrCodePage['stored']>, server: QrCodePage['server']) => unknown = () => undefined) {
    const app = await renderQrCode(1, 'Milk');
    const { user, server } = app;
    await user.click(screen.getByRole('tab', { name: 'Master data' }));
    await vi.waitFor(() => expect(text('Description')).toBeInTheDocument());
    await user.type(text('Description'), ' of the farm');
    await user.click(screen.getByRole('tab', { name: 'QR code' }));
    const save = server.handlerFor('PATCH', PRODUCTS_PATH);
    server.on('PATCH', PRODUCTS_PATH, async (request) => {
      await save(request);
      afterwards(app.stored(), server);
      throw new TypeError('connection lost');
    });
    await change(user, 'Fresh milk');
    await user.click(button('Save'));
    await vi.waitFor(() => expect(text(FIELD)).toHaveAttribute('aria-invalid', 'true'));
    return app;
  }

  async function saveMasterData({ user, server }: QrCodePage) {
    expect(server.requestsTo('PATCH', PRODUCTS_PATH)).toHaveLength(1);
    await user.click(screen.getByRole('tab', { name: 'Master data' }));
    await vi.waitFor(() => expect(text('Description')).toHaveValue('Whole milk of the farm'));
    await user.click(button('Save'));
  }

  it.each([['without saving the text again', () => Promise.resolve()],
    ['after "Cancel" at the text', async (user: QrCodePage['user']) => {
      await user.click(button('Cancel'));
      await vi.waitFor(() => expect(button(EDIT)).toBeInTheDocument());
      expect(part().getByText('Fresh milk', { selector: '.label-text__value' })).toBeInTheDocument();
    }],
  ] as const)('W04.8, W00.7: the page notices itself that a text whose answer was lost was saved: no conflict for the '
    + 'master data %s', async (_case, before) => {
    const app = await loseAnswer();
    await settle(); // the page has read the product again
    await before(app.user);
    await saveMasterData(app);
    await vi.waitFor(() => expect(app.stored()).toMatchObject({ description: 'Whole milk of the farm', labelText: 'Fresh milk' }));
    expect(screen.queryByRole('button', { name: 'Reload' })).toBeNull();
  });

  it('W04.8, W00.7: noticed also when the page can read the product again only later', async () => {
    let answer: () => void = () => undefined;
    const gate = new Promise<void>((resolve) => {
      answer = resolve;
    });
    const app = await loseAnswer((_stored, server) => {
      const read = server.handlerFor('GET', `${PRODUCTS_PATH}/1`);
      server.on('GET', `${PRODUCTS_PATH}/1`, async (request) => {
        await gate;
        return read(request);
      });
    });
    await settle();
    answer();
    await settle();
    await saveMasterData(app);
    await vi.waitFor(() => expect(app.stored()).toMatchObject({ description: 'Whole milk of the farm', labelText: 'Fresh milk' }));
    expect(screen.queryByRole('button', { name: 'Reload' })).toBeNull();
  });

  it('W04.8, W00.7: noticed also when the server saved it only after the page had read the product again', async () => {
    let saved = {};
    const app = await loseAnswer((stored) => {
      saved = { labelText: stored.labelText, version: stored.version };
      Object.assign(stored, { labelText: 'Before', version: stored.version - 1 });
    });
    await settle();
    Object.assign(app.stored(), saved);
    await app.user.click(button('Deactivate')); // refused: the page reads the product again
    await vi.waitFor(() => expect(app.server.requestsTo('PUT', `${PRODUCTS_PATH}/1`)).toHaveLength(1));
    await settle();
    await saveMasterData(app);
    await vi.waitFor(() => expect(app.stored()).toMatchObject({ description: 'Whole milk of the farm', labelText: 'Fresh milk' }));
  });

  it('W04.8, W00.7: noticed by the page, too: what someone else changed besides is a conflict', async () => {
    const app = await loseAnswer();
    await settle();
    Object.assign(app.stored(), { description: 'Theirs', version: app.stored().version + 1 });
    await saveMasterData(app);
    expect(await screen.findByRole('button', { name: 'Reload' })).toBeInTheDocument();
    expect(app.stored().description).toBe('Theirs');
  });

  it('W04.8, W00.7: someone else changed the product before the page read it again: the form keeps its version', async () => {
    const app = await loseAnswer((stored) => Object.assign(stored, { description: 'Theirs', version: stored.version + 1 }));
    await settle();
    await saveMasterData(app);
    expect(await screen.findByRole('button', { name: 'Reload' })).toBeInTheDocument();
    expect(app.stored().description).toBe('Theirs');
  });

  it('W04.8, W00.7: a text whose answer was lost is the user\'s own change, no conflict for the master data', async () => {
    const { stored } = await saveAgainAfterLostAnswer(() => settle());
    await vi.waitFor(() => expect(stored()).toMatchObject({ description: 'Whole milk of the farm', labelText: 'Fresh milk' }));
    expect(screen.queryByRole('button', { name: 'Reload' })).toBeNull();
  });

  it('W04.8, W00.7: but if someone else changed more, the master data keep their version and get the conflict', async () => {
    const { stored } = await saveAgainAfterLostAnswer(async (app) => {
      Object.assign(app.stored(), { description: 'Theirs', version: app.stored().version + 1 });
      await app.user.click(button('Deactivate')); // refused: the page reads the product again
    });
    expect(await screen.findByRole('button', { name: 'Reload' })).toBeInTheDocument();
    expect(stored().description).toBe('Theirs');
  });

  it('W04.8: a product deleted after the user chose "keep mine" shows "not found"', async () => {
    const { user, state, stored } = await renderQrCode(1, 'Milk');
    await change(user, 'Mine');
    Object.assign(stored(), { labelText: 'Theirs', version: stored().version + 1 });
    await user.click(button('Save'));
    await user.click(await screen.findByRole('button', { name: 'Keep mine' }));
    state.products.splice(0, 1);
    await user.click(button('Save'));
    expect(await screen.findByRole('heading', { level: 1, name: 'Not found' })).toBeInTheDocument();
  });

  it('W04.8: a product deleted while the page looks for the other text shows "not found", too', async () => {
    const { user, state, stored } = await renderQrCode(1, 'Milk');
    await change(user, 'Mine');
    Object.assign(stored(), { labelText: 'Theirs', version: stored().version + 1 });
    await user.click(button('Deactivate')); // refused: the page knows the other text now
    await wordsAre(/: Mine$/);
    await settle();
    state.products.splice(0, 1);
    await user.click(button('Save'));
    expect(await screen.findByRole('heading', { level: 1, name: 'Not found' })).toBeInTheDocument();
  });

  it('W04.8, W00.7: when the other text cannot be read, that is said; the text stays and can be saved again', async () => {
    const { user, stored, server } = await renderQrCode(1, 'Milk');
    await change(user, 'Mine');
    Object.assign(stored(), { labelText: 'Theirs', version: stored().version + 1 });
    await user.click(button('Deactivate')); // refused: the page knows the other text now
    await wordsAre(/: Mine$/);
    await settle();
    const read = server.handlerFor('GET', `${PRODUCTS_PATH}/1`);
    server.on('GET', `${PRODUCTS_PATH}/1`, () => problem(500, 'INTERNAL_ERROR'));
    await user.click(button('Save'));
    expect(await screen.findByText('Something went wrong. Please try again.')).toBeInTheDocument();
    expect(text(FIELD)).toHaveValue('Mine');
    expect(screen.queryByRole('heading', { name: 'Not found' })).toBeNull();
    server.on('GET', `${PRODUCTS_PATH}/1`, read);
    await user.click(button('Save'));
    expect(await screen.findByRole('button', { name: 'Keep mine' })).toBeInTheDocument();
    expect(stored().labelText).toBe('Theirs');
  });

  it('W04.8: a product deleted meanwhile shows "not found"', async () => {
    const { user, state } = await renderQrCode(1, 'Milk');
    await change(user, 'Fresh milk');
    state.products.splice(0, 1);
    await user.click(button('Save'));
    expect(await screen.findByRole('heading', { level: 1, name: 'Not found' })).toBeInTheDocument();
    await vi.waitFor(() => expect(document.title).toBe('Not found – GrocMan')); // W00.2: not the name it had
  });
});

describe('"print label" (W04.8, W27)', () => {
  it('W04.8, W27: puts one label on the print list and opens the page of the labels', async () => {
    const { user, router, labels } = await renderQrCode(1, 'Milk');
    const arrived = arrivalAt(router, '/labels');
    await user.click(button('Print label'));
    await arrived;
    expect(labels.entries).toEqual([expect.objectContaining({ productId: 1, copies: 1 })]);
    expect(await screen.findByRole('button', { name: EDIT })).toBeInTheDocument();
    await expectFocusOnPage();
  });

  it('D42 (s): with an unsaved label text it waits and says why; after saving or cancelling it is possible', async () => {
    const { user, labels } = await renderQrCode(1, 'Milk');
    await user.click(button(EDIT));
    expect(button('Print label')).toBeEnabled();
    await replace(user, text(FIELD), 'Fresh milk');
    expect(button('Print label')).toBeDisabled();
    expect(part().getByText(UNSAVED)).toBeInTheDocument();
    await user.click(button('Cancel'));
    expect(button('Print label')).toBeEnabled();
    expect(part().queryByText(UNSAVED)).toBeNull();
    expect(labels.entries).toHaveLength(0);
  });

  it('W04.8, W00.7: with input in the master data the user may stay; the tab says that the label is on the list', async () => {
    const { user, router, labels } = await renderQrCode(1, 'Milk');
    await user.click(screen.getByRole('tab', { name: 'Master data' }));
    await vi.waitFor(() => expect(text('Description')).toBeInTheDocument());
    await user.type(text('Description'), ' mine');
    await user.click(screen.getByRole('tab', { name: 'QR code' }));
    await user.click(await screen.findByRole('button', { name: 'Print label' }));
    const question = await screen.findByRole('alertdialog');
    await user.click(within(question).getByRole('button', { name: 'Keep editing' }));
    expect(await part().findByText('A label for “Milk” is on your print list.')).toBeInTheDocument();
    expect(part().getByRole('link', { name: 'To the print list' })).toHaveAttribute('href', '/labels');
    expect(router.currentRoute.value.path).toBe('/products/1');
    expect(labels.entries).toHaveLength(1);
    await expectFocusOnPage();
  });

  it('D42: a refusal of the print list is said, the page stays and the focus with it', async () => {
    const { user, router, labels } = await renderQrCode(1, 'Milk', { labels: ({ entries }) => {
      entries.push({ id: 11, version: 0, productId: 1, copies: 500 });
    } });
    await user.click(button('Print label'));
    expect(await part().findByRole('alert')).toHaveTextContent(/500/);
    expect(router.currentRoute.value.path).toBe('/products/1');
    expect(labels.entries[0]?.copies).toBe(500);
    await expectFocusOnPage();
  });

  it('W04.8, W00.7: after a lost answer nobody knows whether the label was added: said with the way to the list', async () => {
    const { user, router, server, labels } = await renderQrCode(1, 'Milk');
    const add = server.handlerFor('POST', ENTRIES_PATH);
    server.on('POST', ENTRIES_PATH, async (request) => {
      await add(request);
      throw new TypeError('connection lost');
    });
    await user.click(button('Print label'));
    const message = await part().findByRole('alert');
    expect(message).toHaveTextContent(/not known whether a label for “Milk” was added.*print list before you add another/);
    expect(within(message).getByRole('link', { name: 'To the print list' })).toHaveAttribute('href', '/labels');
    await settle();
    expect(screen.queryByText(/try again/i)).toBeNull(); // nothing else on the page invites to another click
    expect(server.requestsTo('POST', ENTRIES_PATH)).toHaveLength(1);
    expect(labels.entries).toHaveLength(1);
    expect(router.currentRoute.value.path).toBe('/products/1');
    await expectFocusOnPage();
  });

  it('W04.8, W00.7: whoever left the page before a lost answer is told, too', async () => {
    const held = holdAnswers('POST', ENTRIES_PATH);
    const { user, router } = await renderQrCode(1, 'Milk', { labels: (_labels, server) => {
      server.on('POST', ENTRIES_PATH, () => new Response('', { status: 502 }));
      held.before(server);
    } });
    await user.click(button('Print label'));
    const arrived = arrivalAt(router, '/products');
    void router.push('/products');
    await arrived;
    held.open();
    expect(await screen.findByText(/not known whether a label for “Milk” was added/)).toBeInTheDocument();
  });

  it('W04.8, W00.7: a product deleted meanwhile shows "not found" instead of a refusal of the print list', async () => {
    const { user, state } = await renderQrCode(1, 'Milk');
    state.products.splice(0, 1);
    await user.click(button('Print label'));
    expect(await screen.findByRole('heading', { level: 1, name: 'Not found' })).toBeInTheDocument();
    await expectFocusOnPage();
  });

  it('W04.8: whoever left the page before the answer is told, and is not taken to the labels', async () => {
    const held = holdAnswers('POST', ENTRIES_PATH);
    const { user, router } = await renderQrCode(1, 'Milk', { labels: (_labels, server) => held.before(server) });
    await user.click(button('Print label'));
    const arrived = arrivalAt(router, '/products');
    void router.push('/products');
    await arrived;
    held.open();
    expect(await screen.findByText('A label for “Milk” is on your print list.')).toBeInTheDocument();
    expect(router.currentRoute.value.path).toBe('/products');
  });

  it('Q-SEC-7, W04.8: a reader sees code, text and preview, may print, but not change the text', async () => {
    const { user, router } = await renderQrCode(1, 'Milk', { permissions: READER });
    await wordsAre(/A4 · 24 labels/);
    expect(screen.queryByRole('button', { name: EDIT })).toBeNull();
    const arrived = arrivalAt(router, '/labels');
    await user.click(button('Print label'));
    await arrived;
  });

  it('FM-QR-1, D42 (f): an inactive product has its label, too', async () => {
    const { user, router } = await renderQrCode(1, 'Milk', { arrange: ({ products }) => {
      products[0]!.active = false;
    } });
    const arrived = arrivalAt(router, '/labels');
    await user.click(button('Print label'));
    await arrived;
  });

  it('W04.8, W00.3: the tab in German', async () => {
    const { user, server } = await renderQrCode(1, 'Milk');
    await switchLanguage(server, user, 'Deutsch');
    expect(screen.getByRole('img', { name: 'QR-Code von „Milk“' })).toBeInTheDocument();
    expect(button('Etikett drucken')).toBeEnabled();
    await vi.waitFor(() => expect(screen.getByText(/^Auf einem Etikett des Formats/)).toBeInTheDocument());
  });

  it('W04.8, W00.7: a preview that could not be loaded says so and is loaded by "try again"', async () => {
    let fails = true;
    const { user } = await renderQrCode(1, 'Milk', { labels: (_labels, server) => {
      const answer = server.handlerFor('POST', PRINT_PATH);
      server.on('POST', PRINT_PATH, (request) => (fails ? new Response('', { status: 503 }) : answer(request)));
    } });
    expect(await part().findByText('The preview of the label could not be loaded.')).toBeInTheDocument();
    fails = false;
    await user.click(part().getByRole('button', { name: 'Try again' }));
    await wordsAre(/A4 · 24 labels/);
    await expectFocusOnPage();
  });
});
