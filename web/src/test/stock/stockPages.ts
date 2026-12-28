import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import type { Permission } from '@/api';
import { renderApp, type AppOptions } from '@/test/app';
import { onPage } from '@/test/events';
import { withPermissions, type FakeServer } from '@/test/fakeServer';
import { household as labelsHousehold, installLabelsServer, type LabelsState } from '@/test/labels/labelsServer';
import { plain } from '@/test/pageActions';
import { household as statesHousehold, installStatesServer } from '@/test/states/statesServer';
import { installStockServer, stockHousehold, type StockState } from './stockServer';

/** Test support only: the stock overview in the whole application against the test server. */
export const READER: Permission[] = ['STOCK_READ', 'MASTERDATA_READ'];
export const BOOKER: Permission[] = [...READER, 'STOCK_BOOK', 'SHOPPING_WRITE'];

export interface StockPageOptions extends AppOptions {
  permissions?: Permission[];
  german?: boolean;
  arrange?: (state: StockState, server: FakeServer) => void;
}

export async function renderStock(options: StockPageOptions = {}) {
  const state = stockHousehold();
  const labels: LabelsState = labelsHousehold();
  const german = options.german === true;
  const user = withPermissions(...(options.permissions ?? READER));
  const app = await renderApp('/stock', {
    ...options, ...(german ? { storedLanguage: 'de' } : {}), user: german ? { ...user, language: 'de' } : user,
    before: (server) => {
      installLabelsServer(server, labels);
      installStatesServer(server, statesHousehold());
      installStockServer(server, state);
      options.arrange?.(state, server);
      options.before?.(server);
    },
  });
  await onPage(() => screen.queryByText(german ? 'Warenwert' : 'Value', { selector: 'dt' }));
  return { ...app, state, labels, user: userEvent.setup({ delay: null }) };
}

export const table = (): HTMLElement => screen.getByRole('table', { name: /^(Stock|Bestand)$/ });

/** The heads of the rows, as read. */
export const heads = (): string[] => within(table()).queryAllByRole('rowheader')
  .map((head) => plain(head.textContent).replace(/\s+/g, ' '));

/** The row whose head begins like this. */
export function rowOf(start: string): HTMLElement {
  const found = within(table()).getAllByRole('rowheader').find((head) => plain(head.textContent).startsWith(start));
  if (found === undefined) {
    throw new Error(`no row "${start}"`);
  }
  return found.closest('tr') as HTMLElement;
}

export const buttonsOf = (row: HTMLElement): string[] => within(row).getAllByRole('button')
  .map((button) => plain(button.getAttribute('aria-label')));

/** A button by its name, with the amounts in it as read. */
export const named = (name: string) => (accessible: string): boolean => plain(accessible) === name;
