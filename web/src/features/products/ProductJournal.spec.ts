import { screen, within } from '@testing-library/vue';
import { describe, expect, it } from 'vitest';
import { flushViewSaves } from '@/shared/list';
import { discardInput, openedDialog } from '@/test/booking/bookingPages';
import { appeared, onPage, pageBecomes, routeIs } from '@/test/events';
import { cellOf, lineOf, lines, sums, table } from '@/test/journal/journalPages';
import { JOURNAL_PATH, TOTALS_PATH } from '@/test/journal/journalServer';
import { plain } from '@/test/pageActions';
import { renderStocked, STOCK_READER, type StockedPageOptions } from '@/test/products/stockedProductPages';

/** W04.6, W21, FM-BK-18: the bookings of one product on its page, from the same list as the journal. */
const queryOf = (request: Request | undefined) => Object.fromEntries(new URL(request?.url ?? '').searchParams);

async function openJournal(id: number, name: string, options: StockedPageOptions = {}) {
  const app = await renderStocked(`${id}?tab=journal`, name, options);
  await appeared('[id^="journal-line-"]');
  return app;
}

describe('the tab "journal" of a product (W04.6, W21)', () => {
  it('W04.6, FM-BK-18: list and sums are about the product only, which is no filter to choose', async () => {
    const { server } = await openJournal(1, 'Milk');
    expect(lines()).toEqual(['12', '2', '1']);
    expect(queryOf(server.requestsTo('GET', JOURNAL_PATH).at(-1))).toMatchObject({ productId: '1' });
    expect(queryOf(server.requestsTo('GET', TOTALS_PATH).at(-1))).toEqual({ productId: '1' });
    expect(cellOf(1, 'Booking type')).toContain('Purchase');
    expect(Object.keys(sums()).length).toBeGreaterThan(0);
    expect(screen.queryByRole('combobox', { name: 'Product' })).toBeNull();
  });

  it('W04.6: a filter is gone after another tab; that of the journal page stays what it was', async () => {
    const ofPage = { version: 4, content: { filters: { type: ['PURCHASE'] } } };
    const { user, server } = await openJournal(1, 'Milk', { arrange: (_state, fake) => {
      fake.views.set('journal.list', structuredClone(ofPage));
      fake.views.set('products.journal', { version: 1, content: { sort: 'amount,asc' } });
    } });
    expect(lines()).toHaveLength(3);
    await user.type(screen.getByLabelText('From'), '2026-12-27');
    await pageBecomes(() => expect(lines()).not.toHaveLength(3));
    await flushViewSaves();
    expect(server.views.get('products.journal')?.content).toEqual({ sort: 'amount,asc' });
    await user.click(screen.getByRole('tab', { name: 'Master data' }));
    await pageBecomes(() => expect(document.querySelector('[id^="journal-line-"]')).toBeNull());
    await user.click(screen.getByRole('tab', { name: /^Journal/ }));
    await appeared('[id^="journal-line-"]');
    await pageBecomes(() => expect(lines()).toHaveLength(3));
    expect(screen.getByLabelText('From')).toHaveValue('');
    expect(server.views.get('journal.list')).toEqual(ofPage);
  });

  it('W04.6: the tab leads to the journal with the product as its filter', async () => {
    const { user, router } = await openJournal(2, 'Flour');
    await user.click(screen.getByRole('link', { name: 'Open in the journal' }));
    await routeIs(router, (route) => expect(route.fullPath).toBe('/journal?productId=2'));
  });

  it('W21.3, W04.1: a booking undone in the tab is struck at once, and the number of the tab follows', async () => {
    const { user } = await openJournal(1, 'Milk');
    await pageBecomes(() => expect(screen.getByRole('tab', { selected: true })).toHaveTextContent('Journal (3)'));
    await user.click(within(lineOf(12)).getByRole('button', { name: /^Reverse/ }));
    const dialog = await openedDialog('Reverse booking');
    await user.click(within(dialog).getByRole('button', { name: /^Reverse/ }));
    await pageBecomes(() => expect(screen.getByRole('tab', { selected: true })).toHaveTextContent('Journal (4)'));
    await pageBecomes(() => expect(lines()).toHaveLength(4));
  });

  it('W00.7: the dialog of a reversal with input asks before "back" leaves the tab', async () => {
    const { user, router } = await openJournal(1, 'Milk');
    await user.click(screen.getByRole('tab', { name: 'Master data' }));
    await routeIs(router, (route) => expect(route.query).toEqual({}));
    await user.click(screen.getByRole('tab', { name: /^Journal/ }));
    await appeared('[id^="journal-line-"]');
    await user.click(within(lineOf(12)).getByRole('button', { name: /^Reverse/ }));
    const dialog = await openedDialog('Reverse booking');
    await user.type(within(dialog).getByRole('textbox', { name: 'Note' }), 'x');
    router.back();
    await discardInput(user);
    await pageBecomes(() => expect(screen.getByRole('tab', { selected: true })).toHaveTextContent('Master data'));
    expect(screen.queryByRole('dialog')).toBeNull();
  });

  it('W04.6, Q-SEC-7: who may read the stock may read the journal, without undoing', async () => {
    await openJournal(1, 'Milk', { permissions: STOCK_READER });
    expect(lines()).toHaveLength(3);
    expect(within(lineOf(12)).queryByRole('button', { name: /^Reverse/ })).toBeNull();
  });

  it('W04.6: a product without bookings has 0 and says so', async () => {
    await renderStocked('5?tab=journal', 'Salt');
    await onPage(() => screen.queryByText('There are no entries yet.'));
    expect(screen.getByRole('tab', { selected: true })).toHaveTextContent('Journal (0)');
  });

  it('W04.6: German', async () => {
    await openJournal(1, 'Milk', { german: true });
    expect(screen.getByRole('link', { name: 'Im Journal öffnen' })).toBeInTheDocument();
    expect(plain(table().textContent)).toContain('Einkauf');
  });
});
