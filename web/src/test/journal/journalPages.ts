import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import type { Permission } from '@/api';
import { renderApp, type AppOptions } from '@/test/app';
import { appeared } from '@/test/events';
import { withPermissions, type FakeServer } from '@/test/fakeServer';
import { plain } from '@/test/pageActions';
import { household, installProductsServer } from '@/test/products/productsServer';
import { installJournalServer, journalHousehold, type JournalState } from './journalServer';

/** Test support only: the journal in the whole application against the test server. */
export const READER: Permission[] = ['JOURNAL_READ', 'STOCK_READ', 'MASTERDATA_READ'];
export const REVERSER: Permission[] = [...READER, 'STOCK_REVERSE'];

export interface JournalPageOptions extends AppOptions {
  permissions?: Permission[];
  german?: boolean;
  /** Changes the bookings before the page reads them. */
  arrange?: (state: JournalState, server: FakeServer) => void;
}

/** The app at the journal, without waiting for its table: for a page that shows none (no access). */
export async function openJournal(path = '/journal', options: JournalPageOptions = {}) {
  const state = journalHousehold();
  const german = options.german === true;
  const signedIn = withPermissions(...(options.permissions ?? READER));
  const app = await renderApp(path, {
    ...options, ...(german ? { storedLanguage: 'de' } : {}), user: german ? { ...signedIn, language: 'de' } : signedIn,
    before: (server) => {
      installProductsServer(server, household());
      installJournalServer(server, state);
      options.arrange?.(state, server);
      options.before?.(server);
    },
  });
  return { ...app, state, user: userEvent.setup({ delay: null }) };
}

export async function renderJournal(path = '/journal', options: JournalPageOptions = {}) {
  const page = await openJournal(path, options);
  await appeared('tbody tr:not([aria-hidden])');
  return page;
}

export const table = (): HTMLElement => screen.getByRole('table', { name: 'Journal' });

/** The ids of the lines shown, as read from their elements: `12`, or `10/11` for a row unfolded below row 10. */
export const lines = (): string[] => [...table().querySelectorAll('[id^="journal-line-"]')]
  .map(({ id }) => id.replace('journal-line-', ''));

export function lineOf(id: number | string): HTMLElement {
  const row = document.getElementById(`journal-line-${id}`)?.closest('tr');
  if (row === null || row === undefined) {
    throw new Error(`no line ${id}`);
  }
  return row;
}

/** The text of a cell below its head. */
export function cellOf(id: number | string, head: string): string {
  const heads = within(table()).getAllByRole('columnheader').map((cell) => plain(cell.textContent));
  const cells = [...lineOf(id).querySelectorAll('th, td:not(.data-table__lead)')];
  return plain(cells[heads.indexOf(head)]?.textContent).replace(/\s+/g, ' ');
}

/** The sums below the list, by their names. */
export const sums = (): Record<string, string> => Object.fromEntries([...document.querySelectorAll('.journal-summary > div')]
  .map((part) => [plain(part.querySelector('dt')?.textContent),
    [...part.querySelectorAll('dd')].map((value) => plain(value.textContent)).join(' | ')]));
