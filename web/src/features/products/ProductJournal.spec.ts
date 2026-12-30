import { screen, within } from '@testing-library/vue';
import { describe, expect, it } from 'vitest';
import { stockChanged } from '@/shared/booking';
import { flushViewSaves } from '@/shared/list';
import { discardInput, openedDialog } from '@/test/booking/bookingPages';
import { appeared, onPage, pageBecomes, routeIs } from '@/test/events';
import { cellOf, lineOf, lines, sums, table } from '@/test/journal/journalPages';
import { booked, bookedRow, JOURNAL_PATH, TOTALS_PATH, type JournalState } from '@/test/journal/journalServer';
import { problem } from '@/test/masterData/masterDataServer';
import { holdAnswers, plain, type User } from '@/test/pageActions';
import { PRODUCTS_PATH } from '@/test/products/productsServer';
import { settle } from '@/test/app';
import { jsonResponse } from '@/test/fakeServer';
import { MILLILITRE } from '@/test/stock/stockServer';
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

  describe('W04.1, W04.6: a booking by someone else, seen when the list is read again', () => {
    const tab = () => plain(screen.getByRole('tab', { selected: true }).textContent);
    const PRODUCT = `${PRODUCTS_PATH}/1`;
    const elsewhere = (journal: JournalState) => journal.transactions.push(booked(900, 'CONSUME', '2026-12-26T08:00:00Z',
      [bookedRow(900, 101, { id: 1, name: 'Milk' }, MILLILITRE, { amount: -100, amountOld: 1000, amountNew: 900 })]));
    const sortAnew = (user: User) => user.click(within(table()).getByRole('button', { name: /^Amount/ }));

    it('W04.1, W04.6: ends the number until the product is read again, once', async () => {
      const held = holdAnswers('GET', PRODUCT, () => isHeld);
      let isHeld = false;
      const { user, server, journal } = await openJournal(1, 'Milk', { arrange: (_state, fake) => { held.before(fake); } });
      await pageBecomes(() => expect(tab()).toBe('Journal (3)'));
      const asked = server.requestsTo('GET', PRODUCT).length;
      elsewhere(journal);
      isHeld = true;
      await sortAnew(user);
      await pageBecomes(() => expect(lines()).toHaveLength(4));
      await pageBecomes(() => expect(tab()).toBe('Journal'));
      held.open();
      await pageBecomes(() => expect(tab()).toBe('Journal (4)'));
      await settle();
      expect(server.requestsTo('GET', PRODUCT)).toHaveLength(asked + 1);
    });

    it('W04.1, W04.6: a filtered list says nothing about the number', async () => {
      const { user, server } = await openJournal(1, 'Milk');
      const asked = server.requestsTo('GET', PRODUCT).length;
      await user.type(screen.getByLabelText('From'), '2026-12-27');
      await pageBecomes(() => expect(lines()).not.toHaveLength(3));
      await settle();
      expect(tab()).toBe('Journal (3)');
      expect(server.requestsTo('GET', PRODUCT)).toHaveLength(asked);
    });

    it('W04.1, W04.6: a number that keeps differing is asked for once per answer, and a product that cannot be read leaves none', async () => {
      let isDown = false;
      const { user, server, journal } = await openJournal(1, 'Milk', { arrange: (_state, fake) => {
        const answer = fake.handlerFor('GET', PRODUCT);
        fake.on('GET', PRODUCT, async (request) => {
          if (isDown) {
            return problem(503, 'INTERNAL_ERROR');
          }
          const product = await (await answer(request)).json() as { usage: object };
          return jsonResponse({ ...product, usage: { ...product.usage, bookings: 7 } });
        });
      } });
      await pageBecomes(() => expect(tab()).toBe('Journal (7)'));
      await settle();
      const asked = server.requestsTo('GET', PRODUCT).length;
      expect(asked).toBe(2);
      elsewhere(journal);
      isDown = true;
      await sortAnew(user);
      await pageBecomes(() => expect(tab()).toBe('Journal'));
      await settle();
      expect(server.requestsTo('GET', PRODUCT)).toHaveLength(asked + 1);
    });

    it('W04.1, W04.6: a product that could not be read is no message, and the next answer of the list tries again', async () => {
      let isDown = false;
      const { user, server, journal } = await openJournal(1, 'Milk', { arrange: (_state, fake) => {
        const answer = fake.handlerFor('GET', PRODUCT);
        fake.on('GET', PRODUCT, (request) => (isDown ? problem(503, 'INTERNAL_ERROR') : answer(request)));
      } });
      await pageBecomes(() => expect(tab()).toBe('Journal (3)'));
      const asked = server.requestsTo('GET', PRODUCT).length;
      elsewhere(journal);
      isDown = true;
      for (const failed of [1, 2]) {
        await sortAnew(user);
        await pageBecomes(() => expect(server.requestsTo('GET', PRODUCT)).toHaveLength(asked + failed));
        await settle();
        expect(tab()).toBe('Journal');
        expect(screen.queryByRole('alert')).toBeNull();
      }
      isDown = false;
      await sortAnew(user);
      await pageBecomes(() => expect(tab()).toBe('Journal (4)'));
      await settle();
      expect(server.requestsTo('GET', PRODUCT)).toHaveLength(asked + 3);
    });

    it('W04.6: what the list has read before a change of the stock is not compared with the number after it', async () => {
      let isHeld = false;
      const held = holdAnswers('GET', JOURNAL_PATH, () => isHeld);
      const { server, journal } = await openJournal(1, 'Milk', { arrange: (_state, fake) => { held.before(fake); } });
      await pageBecomes(() => expect(tab()).toBe('Journal (3)'));
      const asked = server.requestsTo('GET', PRODUCT).length;
      elsewhere(journal);
      isHeld = true;
      stockChanged();
      await pageBecomes(() => expect(tab()).toBe('Journal (4)'));
      await settle();
      held.open();
      await pageBecomes(() => expect(lines()).toHaveLength(4));
      await settle();
      expect(server.requestsTo('GET', PRODUCT)).toHaveLength(asked + 1);
    });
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
