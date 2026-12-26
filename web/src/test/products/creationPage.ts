import { screen } from '@testing-library/vue';
import { expect } from 'vitest';
import { settle } from '@/test/app';
import { appeared, pageBecomes, pageHas } from '@/test/events';
import type { FakeServer } from '@/test/fakeServer';
import { plain, replace, type User } from '@/test/pageActions';
import { CHOCOLATE, LOOKUP_PATH } from './lookupServer';
import { button, choice, optionsOf, renderProducts, text, type ProductPageOptions } from './productPages';
import { defaultSettings, PRODUCTS_PATH } from './productsServer';
import { simulateKeys } from './scannerKeys';

/** Test support only (W05): the page that creates a product, as a user with a hand scanner works with it. */
export const MILK = '4001234567893';
export const code = () => text('Barcode');
export const name = () => text('Name');
export const lookupsOf = (server: FakeServer, barcode: string) => server.requestsTo('GET', `${LOOKUP_PATH}/${barcode}`);
export const created = (server: FakeServer) => server.requestsTo('POST', PRODUCTS_PATH);
export const pageShows = (expected: string) => pageHas(() => plain(document.body.textContent).includes(expected) || undefined);
/** A value the page fills in; its mark, set together with it, is the change of the page waited for. */
export const valued = (field: () => HTMLElement, value: string) => pageHas(() =>
  screen.queryByRole('textbox', { name: 'Name' }) !== null && (field() as HTMLInputElement).value === value || undefined);
export const focused = (field: () => HTMLElement) => pageBecomes(() => expect(field()).toHaveFocus());

export async function open(options: ProductPageOptions = {}) {
  const app = await renderProducts('/products/new', { ...options, arrange: (state, server, lookup) => {
    server.settings.push(...defaultSettings(1, 1));
    options.arrange?.(state, server, lookup);
  } });
  await appeared('.product-creation');
  await pageHas(() => optionsOf('Stock unit').includes('Gram') || undefined);
  await settle();
  return app;
}

export async function searchFor(user: User, barcode: string) {
  await replace(user, code(), barcode);
  await user.click(button('Search'));
}

/** Call it once in a test file: scans as a hand scanner does, wherever the focus is, several codes without a pause. */
export function handScanner() {
  const keys = simulateKeys();
  return async (user: User, ...barcodes: string[]) => {
    keys.likeScanner();
    await user.keyboard(barcodes.map((barcode) => `${barcode}{Enter}`).join(''));
    keys.likePerson();
  };
}

export async function openWithChocolate(options: ProductPageOptions = {}) {
  const app = await open(options);
  await searchFor(app.user, CHOCOLATE);
  await valued(name, 'Milk chocolate');
  await valued(() => choice('Default location'), '3');
  await settle();
  return app;
}

