import { fireEvent, screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { expect, vi } from 'vitest';
import type { Permission } from '@/api';
import type { Feature } from '@/app/features/feature';
import { renderApp } from '@/test/app';
import { onPage, pageBecomes, titleShown } from '@/test/events';
import { jsonResponse, withPermissions, type FakeServer } from '@/test/fakeServer';
import { household as labelsHousehold, installLabelsServer } from '@/test/labels/labelsServer';
import { chooseFrom, plain, sent, type User } from '@/test/pageActions';
import { completeProducts } from '@/test/products/productsServer';
import { BOOKER, named, renderStock } from '@/test/stock/stockPages';
import { installStockServer, stockHousehold } from '@/test/stock/stockServer';
import { bookingHousehold, bookingsTo, installBookingServer, type BookingState } from './bookingServer';
import { installEntryServer } from './entryServer';
import { installMergeServer } from './mergeServer';
import { installStateChangeServer, type StateChangesState } from './stateChangeServer';
import { installStockInServer } from './stockInServer';

/** Test support only: the forms of the bookings in the whole application, as pages and as dialogs. */
export const UNDOER: Permission[] = [...BOOKER, 'STOCK_REVERSE'];

export interface BookingPageOptions {
  permissions?: Permission[];
  german?: boolean;
  /** With test-only features beside the shipped ones. */
  features?: readonly Feature[];
  /** Before the page is shown; `changes`: the actions, states and state changes maintained. */
  arrange?: (state: BookingState, server: FakeServer, changes: StateChangesState) => void;
  /** What says that the page of a route is there; its search field unless it has none. */
  ready?: () => Element | null;
}

const searchField = (): Element | null => screen.queryByRole('searchbox');

/** The page of a route, with the search field on it. */
export async function renderBooking(path: string, { permissions = UNDOER, german = false, arrange, ready = searchField }: BookingPageOptions = {}) {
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
      installEntryServer(server, state);
      installMergeServer(server, state);
      const changes = installStateChangeServer(server, state);
      arrange?.(state, server, changes);
    },
  });
  await titleShown(/./);
  await onPage(ready);
  return { ...app, state, user: userEvent.setup({ delay: null }) };
}

/** The stock page, on which the dialogs open. */
export async function renderStockForBooking({ permissions = UNDOER, german = false, arrange, features }: BookingPageOptions = {}) {
  let state: BookingState | undefined;
  const app = await renderStock({ permissions, german, ...(features === undefined ? {} : { features }), arrange: (stock, server) => {
    state = installBookingServer(server, bookingHousehold(stock));
    installStockInServer(server, state);
    installEntryServer(server, state);
    installMergeServer(server, state);
    const changes = installStateChangeServer(server, state);
    arrange?.(state, server, changes);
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
export async function clockMovesOn(): Promise<void> {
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

/** Everything the confirmation says was booked, to the letter: a row too many is seen. */
export const confirmed = (): string => plain(document.querySelector('.booked-notice__content > span')?.textContent).trim();

/** A sentence of the form or the page, wherever it stands; an effect also stands in the region that announces it. */
export const said = (text: string): Promise<HTMLElement> => onPage(() => screen.queryAllByText((_, element) => element !== null
  && element.children.length === 0 && plain(element.textContent).includes(text))[0] ?? null);

/** Changes the input and changes it back, more than once: after a lost answer it is then the input that was sent. */
export async function changeAndChangeBack(user: User): Promise<void> {
  const note = screen.getByRole('textbox', { name: 'Note' });
  for (const text of ['x', 'other']) {
    await user.type(note, text);
    await said('What you have entered now would be booked in addition.');
    expect(screen.queryByText(/it is not booked twice/)).toBeNull();
    await user.clear(note);
    await said('If you book again without changing anything, it is not booked twice.');
  }
}

/** FM-BK-6, D54: the last two requests are one booking: the same key, the same body. */
export async function expectRepetition(server: FakeServer, path: string): Promise<void> {
  const [first, second] = bookingsTo(server, path).slice(-2);
  expect(second?.headers.get('Idempotency-Key')).toBe(first?.headers.get('Idempotency-Key'));
  expect(await sent(second)).toEqual(await sent(first));
}

export const pressButton = (user: User, name: string): Promise<void> => user.click(screen.getByRole('button', { name: named(name) }));

/** The sentences of an effect (`<EffectList>`) with this name; none while nothing is known. */
export const effectOf = (name: string): string[] => {
  const list = screen.queryByRole('list', { name });
  return list === null ? [] : within(list).getAllByRole('listitem').map(({ textContent }) => plain(textContent));
};

/** The stock page with every entry on a line of its own, where the actions of entries are. */
export async function renderEntries(options: BookingPageOptions = {}) {
  const app = await renderStockForBooking(options);
  await app.user.click(screen.getByRole('radio', { name: options.german === true ? 'Einzelne Sätze' : 'Single entries' }));
  await onPage(() => screen.queryAllByRole('button', { name: /^(Actions for|Aktionen für) / })[0] ?? null);
  return app;
}

/** Opens the dialog of an entry from its button: `Move: Flour, 1,250 g, Pantry, purchased 12/01/2026`. */
export async function openFromButton(user: User, button: string, dialog: string): Promise<HTMLElement> {
  await user.click(await onPage(() => screen.queryByRole('button', { name: named(button) })));
  return openedDialog(dialog);
}

/** Opens a dialog from the menu of an entry (W03.7). */
export async function openFromMenu(user: User, entry: string, item: string, dialog = item): Promise<HTMLElement> {
  await chooseFrom(user, await onPage(() => screen.queryByRole('button', { name: named(`Actions for ${entry}`) })), item);
  return openedDialog(dialog);
}

/** Gives up what was entered. */
export const discardInput = async (user: User): Promise<void> =>
  user.click(within(await onPage(() => screen.queryByRole('alertdialog'))).getByRole('button', { name: /Discard/ }));

/** Goes on with Tab, inside the dialog only, until `element` has the focus: a control the keyboard cannot reach fails here. */
export async function tabTo(user: User, element: () => HTMLElement): Promise<void> {
  const box = screen.getByRole('dialog');
  const passed = new Set<Element | null>();
  while (document.activeElement !== element()) {
    expect(passed.has(document.activeElement)).toBe(false); // once around
    passed.add(document.activeElement);
    await user.tab();
    expect(box).toContainElement(document.activeElement as HTMLElement);
  }
}

/** What a browser makes of the arrow keys on the select that has the focus; the DOM of the tests knows no such keys. */
export async function chooseWithKeys(user: User, select: () => HTMLElement, option: string): Promise<void> {
  await tabTo(user, select);
  const field = select() as HTMLSelectElement;
  field.value = within(field).getByRole<HTMLOptionElement>('option', { name: option }).value;
  await fireEvent(field, new Event('change', { bubbles: true }));
  expect(field).toHaveFocus();
}

/** Someone deactivates a location or a container type while a form is open. */
export function deactivate(server: FakeServer, path: string, id: number): void {
  const answer = server.handlerFor('GET', path);
  server.on('GET', path, async (request) => {
    const list = await (await answer(request)).json() as { content: { id: number; active: boolean }[] };
    return jsonResponse({ ...list, content: list.content.map((one) => (one.id === id ? { ...one, active: false } : one)) });
  });
}
