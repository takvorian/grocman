import { screen, within } from '@testing-library/vue';
import { expect } from 'vitest';
import type { StockEntriesPatchRequest, StockEntryResponse } from '@/api';
import { settle } from '@/test/app';
import { onPage, pageBecomes, removed } from '@/test/events';
import { plain, sent } from '@/test/pageActions';
import { clockMovesOn, openedDialog, renderBooking, type BookingPageOptions } from './bookingPages';
import { bookingsTo, ENTRIES, entriesOf } from './bookingServer';
import { installEntriesServer } from './entriesServer';

/** Test support only: the table of stock entries (W06.6) in the whole application. */
export const ENTRY_TABLE = '/stock/entries';
/** The entries of the household by what the table calls them. */
export const ROWS = {
  milkOld: 'Milk, 1,000 ml, Fridge', milk: 'Milk, 500 ml, Fridge', flour: 'Flour, 1,250 g, Pantry', cooked: 'Flour, 250 g, Fridge',
  cheesePantry: 'Cheese, 200 g, Pantry', cheeseFridge: 'Cheese, 300 g, Fridge', stew: 'Stew, 2 pcs, Freezer',
} as const;

export function row(entry: string): HTMLTableRowElement {
  const boxes = within(screen.getByRole('grid')).getAllByRole('checkbox', { name: (name) => plain(name).includes(entry) });
  expect(boxes, entry).toHaveLength(1);
  return boxes[0]?.closest('tr') as HTMLTableRowElement;
}

export function cell(entry: string, column: string): HTMLElement {
  const index = within(screen.getByRole('grid')).getAllByRole('columnheader').findIndex((head) => head.textContent.trim() === column);
  expect(index, `column ${column}`).toBeGreaterThan(0);
  return row(entry).cells[index] as HTMLElement;
}
export const shown = (entry: string, column: string): string => plain(cell(entry, column).textContent).trim();

/** The table; the household has flour that lasts 90 days when frozen and is chilled two days before it is due. */
export async function renderEntryTable({ address = ENTRY_TABLE, arrange,
  ready = () => screen.queryAllByRole('rowheader')[0] ?? null, ...options }: BookingPageOptions & { address?: string } = {}) {
  const app = await renderBooking(address, { ...options, ready,
    arrange: (state, server, changes) => {
      state.details[2] = { ...state.details[2], freezable: true, neverExpires: false, dueDaysAfterFreezing: 90, chillMode: 'DAYS_BEFORE_DUE', chillDays: 2 };
      installEntriesServer(server, state);
      arrange?.(state, server, changes);
    } });
  const { user, server, state } = app;
  const saves = () => bookingsTo(server, ENTRIES, 'PATCH');
  return { ...app, saves,
    entry: (id: number) => entriesOf(state).find((one) => one.id === id) as StockEntryResponse,
    body: async (index = -1) => await sent(saves().at(index)) as StockEntriesPatchRequest,
    /** Types into a cell. */
    enter: async (entry: string, column: string, text: string) => {
      await user.click(cell(entry, column));
      if (text === '') {
        await user.keyboard('{Delete}');
        return;
      }
      await user.keyboard(text.slice(0, 1)); // opens the editor, whose own keys then count
      await clockMovesOn();
      await user.keyboard(`${text.slice(1)}{Enter}`);
    },
    /** Opens the view that shows what will be booked, and waits until it does. */
    review: async () => {
      await user.click(screen.getByRole('button', { name: options.german === true ? 'Prüfen und speichern' : 'Check and save' }));
      const view = await openedDialog(options.german === true ? 'Prüfen und speichern' : 'Check and save');
      await onPage(() => within(view).queryByRole('list', { name: options.german === true ? 'Geänderte Bestandssätze' : 'Changed stock entries' }));
      return view;
    },
    /** Presses the button that saves, and waits until the view is gone. */
    book: async (name = 'Save and book') => {
      const view = screen.getByRole('dialog');
      await user.click(within(view).getByRole('button', { name }));
      await removed(view);
      await settle();
    } };
}

/** What the view says of its entries: a line for each, its sentences behind it. */
export const planned = (): string[] => Array.from(screen.getByRole('list', { name: /^(Changed stock entries|Geänderte Bestandssätze)$/ }).children)
  .map((item) => [...item.querySelectorAll('p:first-child, ul > li')].map(({ textContent }) => plain(textContent).trim()).join(' | '));

export const counted = (text: string): Promise<void> => pageBecomes(() => expect(plain(screen.getByText(/^(Changed cells|Geänderte Zellen): /).textContent).trim()).toBe(text));
