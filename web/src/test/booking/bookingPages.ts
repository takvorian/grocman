import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { expect, vi } from 'vitest';
import type { Permission } from '@/api';
import type { Feature } from '@/app/features/feature';
import { renderApp } from '@/test/app';
import { onPage, pageBecomes, titleShown } from '@/test/events';
import { withPermissions, type FakeServer } from '@/test/fakeServer';
import { household as labelsHousehold, installLabelsServer } from '@/test/labels/labelsServer';
import { plain, type User } from '@/test/pageActions';
import { completeProducts } from '@/test/products/productsServer';
import { BOOKER, renderStock } from '@/test/stock/stockPages';
import { installStockServer, stockHousehold } from '@/test/stock/stockServer';
import { bookingHousehold, installBookingServer, type BookingState } from './bookingServer';
import { installStockInServer } from './stockInServer';

/** Test support only: the forms of the bookings in the whole application, as pages and as dialogs. */
export const UNDOER: Permission[] = [...BOOKER, 'STOCK_REVERSE'];

export interface BookingPageOptions {
  permissions?: Permission[];
  german?: boolean;
  /** With test-only features beside the shipped ones. */
  features?: readonly Feature[];
  arrange?: (state: BookingState, server: FakeServer) => void;
}

/** The page of a route, with the search field on it. */
export async function renderBooking(path: string, { permissions = UNDOER, german = false, arrange }: BookingPageOptions = {}) {
  const state = bookingHousehold(stockHousehold());
  const signedIn = withPermissions(...permissions);
  const app = await renderApp(path, {
    user: german ? { ...signedIn, language: 'de' } : signedIn, ...(german ? { storedLanguage: 'de' } : {}),
    before: (server) => {
      const labels = labelsHousehold();
      labels.products.products.push(completeProducts()[0]);
      installLabelsServer(server, labels);
      installStockServer(server, state.stock);
      installBookingServer(server, state);
      installStockInServer(server, state);
      arrange?.(state, server);
    },
  });
  await titleShown(/./);
  await onPage(() => screen.queryByRole('searchbox'));
  return { ...app, state, user: userEvent.setup({ delay: null }) };
}

/** The stock page, on which the dialogs open. */
export async function renderStockForBooking({ permissions = UNDOER, arrange, features }: BookingPageOptions = {}) {
  let state: BookingState | undefined;
  const app = await renderStock({ permissions, ...(features === undefined ? {} : { features }), arrange: (stock, server) => {
    state = installBookingServer(server, bookingHousehold(stock));
    installStockInServer(server, state);
    arrange?.(state, server);
  } });
  return { ...app, booking: state as BookingState };
}

/** The dialog, once it has the focus: what is typed before would lose it to the dialog. */
export async function openedDialog(name: string): Promise<HTMLElement> {
  const dialog = await onPage(() => screen.queryByRole('dialog', { name }));
  await pageBecomes(() => expect(dialog).toContainElement(document.activeElement as HTMLElement));
  await clockMovesOn();
  return dialog;
}

/** With a faked clock: Vue takes an event for older than a handler added within the same millisecond, and drops it. */
async function clockMovesOn(): Promise<void> {
  const shown = Date.now();
  await vi.waitUntil(() => Date.now() > shown);
}

/** Finds a product by its name; the form then has it. */
export async function findProduct(user: User, name: string): Promise<void> {
  await user.type(screen.getByRole('searchbox'), `${name}{Enter}`);
  await onPage(() => screen.queryByText(name, { selector: 'strong' }));
}

/** Finds a product by its name and waits for its entries. */
export async function chooseProduct(user: User, name: string): Promise<void> {
  await findProduct(user, name);
  await onPage(() => screen.queryByRole('radiogroup', ENTRY_CHOICE));
}

/**
 * "Choose another product": the empty search field, ready to be typed into. Vue ignores an event that is not younger than the
 * handler it reaches, and the clock of these tests moves in steps: it has to have moved since the field appeared.
 */
export async function chooseAnother(user: User): Promise<HTMLElement> {
  await user.click(screen.getByRole('button', { name: 'Choose another product' }));
  // the one with the focus: the page behind a dialog has a search field as well
  const field = await onPage(() => document.activeElement?.closest<HTMLElement>('[type="search"]') ?? null);
  await clockMovesOn();
  return field;
}

const ENTRY_CHOICE = { name: /^(Stock entry|Bestandssatz)$/ };
export const entryRadios = (): HTMLElement[] =>
  within(screen.getByRole('radiogroup', ENTRY_CHOICE)).getAllByRole('radio');

/** The entries to choose from, as read. */
export const entryTexts = (): string[] => entryRadios()
  .map((radio) => plain(radio.closest('label')?.textContent).replace(/\s+/g, ' '));

/** The confirmation of a booking: the message that says this. */
export const confirmation = (text: string | RegExp): Promise<HTMLElement> => onPage(() => {
  const found = [...document.querySelectorAll<HTMLElement>('.booked-notice')]
    .find((notice) => (typeof text === 'string' ? plain(notice.textContent).includes(text) : text.test(plain(notice.textContent))));
  return found ?? null;
});
