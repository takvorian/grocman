import { screen, waitFor, within } from '@testing-library/vue';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { FEATURES } from '@/app/features/registry';
import { createProductInDialog, openProductCreation } from '@/shared/composables/productCreation';
import { DIALOG_ACTIONS_CLASS } from '@/shared/ui';
import { settle } from '@/test/app';
import { callerFeature } from '@/test/creation/callerFeature';
import { replace } from '@/test/pageActions';
import { READER, renderProducts } from '@/test/products/productPages';
import { simulateKeys } from '@/test/products/scannerKeys';
import { CHOCOLATE } from '@/test/products/lookupServer';

const keys = simulateKeys();
const answers = () => [...document.querySelectorAll('output')].map(({ textContent }) => textContent);
afterEach(() => openProductCreation().value?.answer(undefined));

async function openFromCaller(entered: string) {
  const app = await renderProducts('/caller', { features: [...FEATURES, callerFeature] });
  await app.user.type(await screen.findByRole('textbox', { name: 'Note' }), entered);
  await app.user.click(screen.getByRole('button', { name: 'New product' }));
  const element = await screen.findByRole('dialog', { name: 'New product' });
  const dialog = within(element);
  await vi.waitFor(() => expect(dialog.getByRole('combobox', { name: 'Stock unit' })).toHaveTextContent('Gram'));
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
  async function openPlain() {
    const app = await renderProducts('/caller', { features: [...FEATURES, callerFeature] });
    await screen.findByRole('textbox', { name: 'Note' });
    const answer = createProductInDialog();
    await screen.findByRole('dialog', { name: 'New product' });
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

  it('W05.6: who may not create products gets no dialog, and the caller its answer', async () => {
    await renderProducts('/caller', { features: [...FEATURES, callerFeature], permissions: READER });
    await screen.findByRole('textbox', { name: 'Note' });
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
    await user.type(await screen.findByRole('textbox', { name: 'Name' }), 'Rice');
    await vi.waitFor(() => expect(screen.getByRole('combobox', { name: 'Stock unit' })).toHaveTextContent('Gram'));
    await user.selectOptions(screen.getByRole('combobox', { name: 'Stock unit' }), 'Gram');
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(router.currentRoute.value.path).toBe('/products/100'));
    expect(state.products.at(-1)?.name).toBe('Rice');
  });
});
