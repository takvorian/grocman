import { screen, within } from '@testing-library/vue';
import type { Permission, ProductCreateRequest } from '@/api';
import { pageHas } from '@/test/events';
import type { FakeServer } from '@/test/fakeServer';
import type { User } from '@/test/pageActions';
import { created, focused } from './creationPage';
import { button, WRITER, type ProductPageOptions } from './productPages';
import { PRODUCTS_PATH } from './productsServer';

/** Test support only (W05.4): the first stock on the page that creates a product. */
export const BOOKER: Permission[] = [...WRITER, 'STOCK_READ', 'STOCK_BOOK'];
export const booker = (options: ProductPageOptions = {}): ProductPageOptions => ({ permissions: BOOKER, ...options });
export const ADD = 'Add a stock entry';
export const PREVIEW_PATH = `${PRODUCTS_PATH}/preview`;
/** W00.8: the confirmation, which names what the server has booked. */
export const BOOKED = 'Initial stock booked: ';

export const entry = (number: number) => within(screen.getByRole('group', { name: `Stock entry ${number}` }));
export const amount = (number: number) => entry(number).getByRole('textbox', { name: 'Amount' });
export const inEntry = (number: number, label: string, role = 'textbox') => entry(number).getByRole(role, { name: label });
export const dateOf = (number: number, label: string) => entry(number).getByLabelText(label);

/** The server has answered to what is entered now, so that a press saves at once. */
export const answered = () => pageHas(() => (screen.queryAllByRole('group', { name: /^Stock entry \d+$/ })
  .every((group) => group.textContent.includes('Goes into the stock as')) || undefined));
export async function save(user: User, label = 'Save & next'): Promise<void> {
  await answered();
  await user.click(button(label));
}

export async function add(user: User, number: number, entered?: string): Promise<void> {
  await user.click(button(ADD));
  await focused(() => amount(number));
  if (entered !== undefined) {
    await user.type(amount(number), entered);
  }
}
export async function bodyOf(server: FakeServer): Promise<ProductCreateRequest> {
  return await (created(server).at(-1) as Request).clone().json() as ProductCreateRequest;
}
