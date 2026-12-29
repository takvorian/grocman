import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { expect } from 'vitest';
import type { Permission } from '@/api';
import { renderApp, settle, type AppOptions } from '@/test/app';
import { titleShown } from '@/test/events';
import { withPermissions, type FakeServer } from '@/test/fakeServer';
import { installLookupServer, type LookupState } from './lookupServer';
import { household as householdStates, installStatesServer, type StatesState } from '@/test/states/statesServer';
import { installTransitionsServer, type StoredTransition } from '@/test/states/transitionsServer';
import { household, installProductsServer, PRODUCTS_PATH, type ProductsState, type StoredProduct } from './productsServer';

/** Test support only: the pages of the products in the whole application against the test server. */
export const READER: Permission[] = ['MASTERDATA_READ'];
export const WRITER: Permission[] = ['MASTERDATA_READ', 'MASTERDATA_WRITE'];

export interface ProductPageOptions extends AppOptions {
  permissions?: Permission[];
  german?: boolean;
  /** The state changes of the products; none otherwise. */
  transitions?: StoredTransition[];
  /** Changes the records before the page reads them. */
  arrange?: (state: ProductsState, server: FakeServer, lookup: LookupState) => void;
}

export async function renderProducts(path: string, options: ProductPageOptions = {}) {
  const state = household();
  const states: StatesState = householdStates();
  const transitions = options.transitions ?? [];
  let lookup: LookupState | undefined;
  const user = withPermissions(...(options.permissions ?? WRITER));
  const app = await renderApp(path, {
    ...options, ...(options.german === true ? { storedLanguage: 'de' } : {}),
    user: options.german === true ? { ...user, language: 'de' } : user,
    before: (server) => {
      installProductsServer(server, state);
      installStatesServer(server, states);
      installTransitionsServer(server, states, state, transitions);
      lookup = installLookupServer(server, state);
      options.arrange?.(state, server, lookup);
      options.before?.(server);
    },
  });
  return { ...app, state, states, transitions, lookup: lookup as unknown as LookupState, user: userEvent.setup({ delay: null }) };
}

/** `id` may go on with a query: `1?tab=stock`. */
export async function renderProduct(id: number | string, name: string, options: ProductPageOptions = {}) {
  const app = await renderProducts(`/products/${id}`, options);
  await titleShown(name);
  return { ...app, path: `${PRODUCTS_PATH}/${id}`,
    stored: () => app.state.products.find((product) => product.id === Number.parseInt(String(id), 10)) as
    StoredProduct };
}

export const section = (name: string) => within(screen.getByRole('region', { name }));
/** A part of a tab with a list: the scrolling region of its table has the same name and stands inside it. */
export const listPart = (name: string) => screen.getAllByRole('region', { name })[0] as HTMLElement;
export const text = (name: string) => screen.getByRole('textbox', { name });
export const choice = (name: string) => screen.getByRole('combobox', { name });
export const check = (name: string) => screen.getByRole('checkbox', { name });
export const button = (name: string) => screen.getByRole('button', { name });
export const optionsOf = (name: string) => within(choice(name)).getAllByRole('option').map((option) => option.textContent?.trim());

/** Q-UX-1: whatever happened, the focus is somewhere on the page. */
export async function expectFocusOnPage(): Promise<void> {
  await settle();
  expect(document.body).not.toHaveFocus();
}
