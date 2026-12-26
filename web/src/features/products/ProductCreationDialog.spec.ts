import { screen, waitFor, within } from '@testing-library/vue';
import { afterEach, describe, expect, it } from 'vitest';
import { FEATURES } from '@/app/features/registry';
import { createProductInDialog, openProductCreation } from '@/shared/composables/productCreation';
import { textKey } from '@/shared/i18n';
import { DIALOG_ACTIONS_CLASS } from '@/shared/ui';
import { settle } from '@/test/app';
import { callerFeature } from '@/test/creation/callerFeature';
import { appeared, pageBecomes, pageHas, routeIs } from '@/test/events';
import { withPermissions } from '@/test/fakeServer';
import { problem } from '@/test/masterData/masterDataServer';
import { holdAnswers, replace } from '@/test/pageActions';
import { optionsOf, READER, renderProducts, WRITER, type ProductPageOptions } from '@/test/products/productPages';
import { simulateKeys } from '@/test/products/scannerKeys';
import { CHOCOLATE } from '@/test/products/lookupServer';
import { keepParts } from './keptParts';

const keys = simulateKeys();
const answers = () => [...document.querySelectorAll('output')].map(({ textContent }) => textContent);
afterEach(() => openProductCreation().value?.answer(undefined));

/** The page that asks for a product; both are loaded with their first use. */
async function openCaller(options: ProductPageOptions = {}) {
  const app = await renderProducts('/caller', { features: [...FEATURES, callerFeature], ...options });
  await appeared('#caller-note');
  return app;
}
async function dialogOpened(): Promise<HTMLElement> {
  await appeared('[role="dialog"] .product-creation');
  return screen.getByRole('dialog', { name: 'New product' });
}

async function openFromCaller(entered: string) {
  const app = await openCaller();
  await app.user.type(screen.getByRole('textbox', { name: 'Note' }), entered);
  await app.user.click(screen.getByRole('button', { name: 'New product' }));
  const element = await dialogOpened();
  const dialog = within(element);
  await pageHas(() => optionsOf('Stock unit').includes('Gram') || undefined);
  await settle();
  return { ...app, element, dialog, name: dialog.getByRole('textbox', { name: 'Name' }) };
}

describe('the creation called by another page (W05.6)', () => {
  it('W05.6: saving returns the new product to the caller, which has kept its input', async () => {
    const { user, dialog, name, router } = await openFromCaller('Rice');
    expect(name).toHaveValue('Rice');
    expect(dialog.getByRole('textbox', { name: 'Barcode' })).toHaveFocus();
    expect(dialog.queryByRole('button', { name: 'Save & next' })).toBeNull();
    await user.selectOptions(dialog.getByRole('combobox', { name: 'Stock unit' }), 'Gram');
    await user.click(dialog.getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(answers()).toEqual(['100']));
    expect(router.currentRoute.value.path).toBe('/caller');
    expect(screen.queryByRole('dialog')).toBeNull();
    expect(screen.getByRole('textbox', { name: 'Note' })).toHaveValue('Rice');
    expect(screen.getByRole('button', { name: 'New product' })).toHaveFocus();
  });

  it('W05.6, FM-P-5: a barcode of a product there is already returns that product', async () => {
    const { user, dialog } = await openFromCaller('x');
    await user.type(dialog.getByRole('textbox', { name: 'Barcode' }), '4001234567893');
    keys.likePerson();
    await user.keyboard('{Enter}');
    await user.click(await dialog.findByRole('button', { name: 'Use “Milk”' }));
    await waitFor(() => expect(answers()).toEqual(['1']));
  });

  it('W05.6: giving up asks about input and returns nothing', async () => {
    const { user, dialog, name } = await openFromCaller('x');
    await replace(user, name, 'Rice');
    await user.click(dialog.getByRole('button', { name: 'Cancel' }));
    const question = await screen.findByRole('alertdialog');
    expect(answers()).toEqual([]);
    await user.click(within(question).getAllByRole('button').at(-1) as HTMLElement);
    await waitFor(() => expect(answers()).toEqual(['0']));
  });

  /** Asked for by the page below, with nothing entered that leaving would ask about. */
  async function openPlain(options: ProductPageOptions = {}) {
    const app = await openCaller(options);
    const answer = createProductInDialog();
    await dialogOpened();
    await settle();
    return { ...app, answer };
  }

  it('W05.6: when the page below changes, the caller is answered that nothing was created', async () => {
    const { router, answer } = await openPlain();
    await router.push('/products');
    await expect(answer).resolves.toBeUndefined();
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
  });

  it('W05.6: so it is when the application around it goes', async () => {
    const { view, answer } = await openPlain();
    view.unmount();
    await expect(answer).resolves.toBeUndefined();
  });

  describe('what a product still lacks when the dialog closes (W05.5, W05.6)', () => {
    const missing = /“Milk” has been created, but where its data come from could not be recorded/;
    const close = async (user: Awaited<ReturnType<typeof openPlain>>['user']) => {
      await user.click(screen.getByRole('button', { name: 'Cancel' }));
      await pageBecomes(() => expect(screen.queryByRole('dialog')).toBeNull());
    };
    /** The dialog names what the end of a session has left of "Milk". */
    async function openWithMissing(before?: ProductPageOptions['before']) {
      keepParts(withPermissions(...WRITER).id, [{ product: { id: 1, name: 'Milk' }, origin: { code: CHOCOLATE }, part: 'source',
        reason: { key: textKey('web.lookup.missing.signedOut') }, repeatable: true }]);
      const app = await openPlain({ before, arrange: ({ barcodes }) => {
        barcodes.push({ id: 90, version: 0, productId: 1, barcode: CHOCOLATE });
      } });
      expect(within(screen.getByRole('dialog')).getByText(missing)).toBeInTheDocument();
      return app;
    }

    it('W05.5, W05.6: is offered on the page below, and in the next dialog', async () => {
      const { user, lookup } = await openWithMissing();
      await close(user);
      expect(within(screen.getByRole('main')).getByText(missing)).toBeInTheDocument();

      void createProductInDialog();
      const again = await dialogOpened();
      expect(within(again).getByText(missing)).toBeInTheDocument();
      expect(screen.getAllByText(missing)).toHaveLength(1);
      await close(user);

      await user.click(screen.getByRole('button', { name: 'Try again' }));
      await waitFor(() => expect(lookup.sources).toEqual([{ productId: 1, code: CHOCOLATE }]));
      await waitFor(() => expect(screen.getByText('The origin of the data of “Milk” is recorded now.')).toHaveFocus());
      expect(screen.queryByText(missing)).toBeNull();
    });

    it('W05.5, W05.6: is said once, also when a new attempt fails after the dialog has closed', async () => {
      const path = '/api/v1/products/1/lookup-source';
      const answers = holdAnswers('PUT', path);
      const { user, server } = await openWithMissing((fake) => {
        fake.on('PUT', path, () => problem(422, 'LOOKUP_NOT_FOUND'));
        answers.before(fake);
      });
      await user.click(screen.getByRole('button', { name: 'Try again' }));
      await waitFor(() => expect(server.requestsTo('PUT', path)).toHaveLength(1));
      await close(user);
      answers.open();
      await settle();
      expect(screen.getAllByText(missing)).toHaveLength(1);
      expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument();
    });
  });

  it('W05.6: who may not create products gets no dialog, and the caller its answer', async () => {
    await openCaller({ permissions: READER });
    await expect(createProductInDialog({ name: 'Rice' })).resolves.toBeUndefined();
    await settle();
    expect(screen.queryByRole('dialog')).toBeNull();
  });

  it('W05.6, W00.7: the actions stay in view while the dialog scrolls', async () => {
    const { dialog } = await openFromCaller('x');
    expect(dialog.getByRole('button', { name: 'Save' }).closest(`.${DIALOG_ACTIONS_CLASS}`)).not.toBeNull();
  });

  it('W05.6: a second call while one is open is answered at once', async () => {
    await openFromCaller('x');
    await expect(createProductInDialog({ barcode: CHOCOLATE })).resolves.toBeUndefined();
    expect(screen.getAllByRole('dialog')).toHaveLength(1);
  });

  it('W05.6: an address opens the plain page and leads nowhere else', async () => {
    const { user, router, state } = await renderProducts('/products/new?return=https://evil.example.org&from=caller',
      { features: [...FEATURES, callerFeature] });
    await appeared('.product-creation');
    await user.type(screen.getByRole('textbox', { name: 'Name' }), 'Rice');
    await pageHas(() => optionsOf('Stock unit').includes('Gram') || undefined);
    await user.selectOptions(screen.getByRole('combobox', { name: 'Stock unit' }), 'Gram');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await routeIs(router, (route) => expect(route.path).toBe('/products/100'));
    expect(state.products.at(-1)?.name).toBe('Rice');
  });
});
