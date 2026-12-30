import { screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { ProductResponse } from '@/api';
import { stockChanged } from '@/shared/booking';
import { flushViewSaves } from '@/shared/list';
import { useUp } from '@/test/booking/bookingServer';
import { confirmation, openedDialog, pressButton } from '@/test/booking/bookingPages';
import { onPage, pageBecomes, routeIs } from '@/test/events';
import { problem } from '@/test/masterData/masterDataServer';
import { holdAnswers, plain, type User } from '@/test/pageActions';
import { settle } from '@/test/app';
import { jsonResponse } from '@/test/fakeServer';
import { renderStocked, STOCK_READER, type StockedPageOptions } from '@/test/products/stockedProductPages';
import { buttonsOf, heads, named, rowOf, table } from '@/test/stock/stockPages';
import { figuresPath } from '@/test/stock/figuresServer';
import { STOCK_PATH } from '@/test/stock/stockServer';

/** W04.6, W03, D73: the stock of one product on its page, from the same list as the stock page. */
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], shouldAdvanceTime: true, now: new Date('2026-12-28T12:00:00Z') });
});
afterEach(() => {
  vi.useRealTimers();
});

const tabs = (): string[] => screen.getAllByRole('tab').map((tab) => plain(tab.textContent));
const tabOf = (name: string): string | undefined => tabs().find((label) => label.startsWith(name));
const lastStock = (server: { requestsTo(method: string, path: string): Request[] }) =>
  Object.fromEntries(new URL(server.requestsTo('GET', STOCK_PATH).at(-1)?.url ?? '').searchParams);

/** Nothing of Milk is there. */
async function filterByPantry(user: User): Promise<void> {
  await onPage(() => screen.queryByRole('option', { name: 'Pantry' }));
  await user.selectOptions(screen.getByRole('combobox', { name: 'Location' }), 'Pantry');
  await pageBecomes(() => expect(heads()).toEqual([]));
}

async function showEverywhere(user: User): Promise<void> {
  // an empty list offers it, too
  await user.click(screen.getAllByRole('button', { name: 'Reset filters' })[0] as HTMLElement);
}

async function showTab(user: User, name: string): Promise<void> {
  await user.click(screen.getByRole('tab', { name: new RegExp(`^${name}`) }));
  await pageBecomes(() => expect(screen.getByRole('tab', { selected: true })).toHaveTextContent(name));
}

/** Everything of the opened Milk, from its row. */
async function consumeOpened(user: User): Promise<void> {
  const ofEntry = named('Consume: Milk, 500 ml, Fridge, Opened, purchased 12/15/2026, due 12/29/2026');
  await user.click(await onPage(() => screen.queryByRole('button', { name: ofEntry })));
  const dialog = await openedDialog('Consume');
  await user.click(await within(dialog).findByRole('button', { name: named('Everything (500 ml)') }));
  await user.click(within(dialog).getByRole('button', { name: 'Consume' }));
}

async function openStock(id: number, name: string, options: StockedPageOptions = {}) {
  const app = await renderStocked(`${id}?tab=stock`, name, options);
  await onPage(() => screen.queryByText(options.german === true ? 'Warenwert' : 'Value', { selector: 'dt' }));
  return app;
}

describe('the tab "stock" of a product (W04.6, W03)', () => {
  it('W04.6: only the entries of the product, by due date, with their actions, their sums and no needless column',
    async () => {
    const { server } = await openStock(1, 'Milk');
    expect(heads()).toEqual(['MilkPurchased 12/14/2026 · ALDI', 'MilkPurchased 12/15/2026']);
    expect(lastStock(server)).toMatchObject({ productId: '1', grouped: 'false', sort: 'dueDate,asc' });
    expect(within(table()).getAllByRole('columnheader').map((head) => plain(head.textContent)))
      .toEqual(expect.arrayContaining(['Entry', 'Amount', 'Location', 'Due date', 'Status', 'Value']));
    expect(within(table()).queryByRole('columnheader', { name: 'Product' })).toBeNull();
    expect(buttonsOf(rowOf('MilkPurchased 12/14/2026'))).toEqual(expect.arrayContaining(
      [expect.stringMatching(/^Consume: Milk/), expect.stringMatching(/^Move: Milk/),
        expect.stringMatching(/^Actions for Milk/)]));
    const summary = [...document.querySelectorAll('.stock-summary > div')].map((part) => plain(part.textContent));
    expect(summary).toEqual(['Stock entries2', 'Value€1.79']);
  });

  it('W04.6: what tells no entry of one product apart is no filter', async () => {
    const { server, user } = await openStock(1, 'Milk');
    expect(screen.queryByRole('searchbox')).toBeNull();
    expect(screen.queryByRole('combobox', { name: 'Product group' })).toBeNull();
    expect(screen.queryByRole('checkbox', { name: /^Below/ })).toBeNull();
    await filterByPantry(user);
    expect(lastStock(server)).toMatchObject({ locationId: '3', productId: '1' });
  });

  it('W04.6: a filter is gone after another tab and for another product; that of the stock page stays what it was',
    async () => {
    const ofPage = { version: 4, content: { filters: { location: '3' } } };
    const { user, server, router } = await openStock(1, 'Milk', { arrange: (_state, fake) => {
      fake.views.set('stock.overview', structuredClone(ofPage));
      fake.views.set('products.stock', { version: 1, content: { sort: 'amount,asc' } });
    } });
    const location = () => screen.getByRole('combobox', { name: 'Location' });
    expect(location()).toHaveValue('');
    await filterByPantry(user);
    await flushViewSaves();
    expect(server.views.get('products.stock')?.content).toEqual({ sort: 'amount,asc' });
    await showTab(user, 'Master data');
    await showTab(user, 'Stock');
    await pageBecomes(() => expect(heads()).toHaveLength(2));
    expect(location()).toHaveValue('');
    await filterByPantry(user);
    await router.push('/products/2?tab=stock');
    await pageBecomes(() => expect(heads().every((head) => head.startsWith('Flour'))).toBe(true));
    await pageBecomes(() => expect(heads()).toHaveLength(2));
    expect(location()).toHaveValue('');
    expect(lastStock(server)).toMatchObject({ productId: '2', sort: 'amount,asc' });
    expect(lastStock(server)).not.toHaveProperty('locationId');
    expect(server.views.get('stock.overview')).toEqual(ofPage);
  });

  it('W04.1, W04.6: a booking made in the tab is seen at once in list, numbers and journal, and so is undoing it',
    async () => {
    const { user } = await openStock(1, 'Milk');
    expect([tabOf('Stock'), tabOf('Journal')]).toEqual(['Stock (2)', 'Journal (3)']);
    await consumeOpened(user);
    const notice = await confirmation('Milk');
    await pageBecomes(() => expect(heads()).toEqual(['MilkPurchased 12/14/2026 · ALDI']));
    await pageBecomes(() => expect([tabOf('Stock'), tabOf('Journal')]).toEqual(['Stock (1)', 'Journal (4)']));
    await user.click(within(notice).getByRole('button', { name: /^Undo/ }));
    await pageBecomes(() => expect(heads()).toHaveLength(2));
    await pageBecomes(() => expect([tabOf('Stock'), tabOf('Journal')]).toEqual(['Stock (2)', 'Journal (5)']));
  });

  it('W03.4: a purchase and a consumption of the product are opened beside the heading, with the product given',
    async () => {
    const { user } = await openStock(2, 'Flour');
    await user.click(screen.getByRole('button', { name: 'Consume' }));
    expect(await within(await openedDialog('Consume')).findByText('Flour', { selector: 'strong' })).toBeInTheDocument();
    await user.keyboard('{Escape}');
    await onPage(() => (screen.queryByRole('dialog') === null ? document.body : null));
    await user.click(screen.getByRole('button', { name: 'Book stock' }));
    expect(await within(await openedDialog('Purchase')).findByText('Flour', { selector: 'strong' }))
      .toBeInTheDocument();
  });

  it('W04.6, Q-SEC-7: a reader sees the stock without any booking', async () => {
    await openStock(1, 'Milk', { permissions: STOCK_READER });
    expect(within(rowOf('MilkPurchased 12/14/2026')).queryAllByRole('button')).toEqual([]);
    expect(screen.queryByRole('button', { name: 'Book stock' })).toBeNull();
  });

  it('W04.6: a product without stock says so, and its number is 0', async () => {
    await openStock(5, 'Salt');
    expect(screen.getByText('There are no entries yet.')).toBeInTheDocument();
    expect(tabOf('Stock')).toBe('Stock (0)');
    expect(screen.queryByRole('button', { name: 'Consume' })).toBeNull();
  });

  it('W03.4: nothing can be consumed once everything is used up, as the whole list says; stock that returns can be',
    async () => {
    const { user, server, booking } = await openStock(1, 'Milk');
    const consume = () => screen.queryByRole('button', { name: 'Consume' });
    await filterByPantry(user);
    expect(consume()).toBeInTheDocument(); // there is some elsewhere
    await user.selectOptions(screen.getByRole('combobox', { name: 'Location' }), 'Fridge');
    await pageBecomes(() => expect(heads()).toHaveLength(2));
    const entries = [...booking.stock.products[0]?.entries ?? []];
    [101, 102].forEach((id) => useUp(booking, id));
    stockChanged();
    await pageBecomes(() => expect(heads()).toEqual([]));
    expect(consume()).toBeInTheDocument(); // the filter could hide some
    await showEverywhere(user);
    await pageBecomes(() => expect(consume()).toBeNull());
    await filterByPantry(user);
    await pageBecomes(() => expect(lastStock(server)).toHaveProperty('locationId'));
    await new Promise((resolve) => { setTimeout(resolve, 20); }); // the filtered answer has been read
    expect(consume()).toBeNull(); // known since then
    await showEverywhere(user);
    booking.stock.products[0]?.entries.push(...entries);
    stockChanged();
    await pageBecomes(() => expect(consume()).toBeInTheDocument());
  });

  it.each([['more of what is there', 2, 'Flour'], ['the first stock', 5, 'Salt']] as const)(
    'W03.4: what a filter hides after a booking can be consumed: %s', async (_name, id, name) => {
    const { user } = await openStock(id, name, { arrange: ({ details }) => {
      details[5] = { ...details[5], stockTracked: true };
    } });
    await user.selectOptions(await onPage(() => screen.queryByRole('combobox', { name: 'Location' })), 'Freezer');
    await pageBecomes(() => expect(heads()).toEqual([]));
    await user.click(screen.getByRole('button', { name: 'Book stock' }));
    const dialog = await openedDialog('Purchase');
    await user.type(await within(dialog).findByRole('textbox', { name: 'Amount' }), '5');
    await user.selectOptions(await within(dialog).findByRole('combobox', { name: 'Location' }), 'Pantry');
    await pageBecomes(() => expect(dialog).toHaveTextContent('Goes into the stock as 5 g'));
    await user.click(within(dialog).getByRole('button', { name: 'Book purchase' }));
    await confirmation(`Purchased: 5 g ${name}`);
    await pageBecomes(() => expect(tabOf('Journal')).not.toBe('Journal (0)'));
    expect(heads()).toEqual([]);
    await pageBecomes(() => expect(screen.getByRole('button', { name: 'Consume' })).toBeInTheDocument());
  });

  it('FM-P-3: without stock tracking the tab says why nothing can be booked in', async () => {
    await openStock(5, 'Salt');
    expect(screen.getByText('No stock is tracked for this product, so none can be booked. '
      + 'It can be turned on in the master data with “Track stock”.'))
      .toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Book stock' })).toBeNull();
  });

  it('FM-P-8: an inactive product takes no stock, which the tab says; what is there can be used up', async () => {
    await openStock(2, 'Flour', { arrange: ({ details }) => {
      details[2] = { ...details[2], active: false };
    } });
    expect(screen.getByText('An inactive product takes no stock. '
      + 'It can be turned on in the master data with “Active”.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Book stock' })).toBeNull();
    expect(screen.getByRole('button', { name: 'Consume' })).toBeInTheDocument();
  });

  it.each<[string, Partial<ProductResponse>, string]>([
    ['untracked', { stockTracked: false }, 'No stock is tracked for this product, so none can be booked.'],
    ['inactive', { active: false }, 'An inactive product takes no stock.'],
  ])('FM-P-3, Q-SEC-7: who may book but not edit the product is told the reason alone: %s', async (_name, change,
    reason) => {
    await openStock(2, 'Flour', { permissions: [...STOCK_READER, 'STOCK_BOOK'], arrange: ({ details }) => {
      details[2] = { ...details[2], ...change };
    } });
    expect(screen.getByText(reason)).toBeInTheDocument();
    expect(document.body).not.toHaveTextContent('It can be turned on');
  });

  it('FM-P-3: what is left of a product that is not tracked any more is consumed entry by entry, never as the product',
    async () => {
    await openStock(2, 'Flour', { arrange: ({ details }) => {
      details[2] = { ...details[2], stockTracked: false };
    } });
    expect(heads()).toHaveLength(2);
    expect(screen.queryByRole('button', { name: 'Consume' })).toBeNull();
    expect(buttonsOf(rowOf('FlourPurchased'))).toContainEqual(expect.stringMatching(/^Consume: Flour/));
  });

  it('FM-P-3, Q-SEC-7: who may not book is not told why nothing can be booked', async () => {
    await openStock(5, 'Salt', { permissions: STOCK_READER });
    expect(screen.queryByText(/none can be booked/)).toBeNull();
  });

  it('FM-CK-9: a dish can be booked in as the server takes it', async () => {
    const { user } = await openStock(2, 'Flour', { arrange: ({ details }) => {
      details[2] = { ...details[2], kind: 'DISH' };
    } });
    await pressButton(user, 'Book stock');
    const dialog = await openedDialog('Purchase');
    await user.type(await within(dialog).findByRole('textbox', { name: 'Amount' }), '1');
    await pageBecomes(() => expect(dialog).toHaveTextContent('Goes into the stock as 1 g'));
    await user.click(within(dialog).getByRole('button', { name: 'Book purchase' }));
    await confirmation('Purchased: 1 g Flour');
  });

  it('D73, FM-P-2: the stock of child products is not included, which is said, and led to', async () => {
    const { router, user } = await openStock(3, 'Cheese');
    expect(screen.getByText(/not that of its child products/)).toBeInTheDocument();
    const child = await onPage(() => screen.queryByRole('link', { name: 'Gouda' }));
    await user.click(child);
    await routeIs(router, (route) => expect(route.fullPath).toBe('/products/4?tab=stock'));
    expect(await onPage(() => screen.queryByRole('link', { name: 'Cheese' })))
      .toHaveAttribute('href', '/products/3?tab=stock');
  });

  it('D73: child products that cannot be read are said, and can be tried again', async () => {
    let isDown = true;
    const { user } = await openStock(3, 'Cheese', { arrange: (_state, server) => {
      const list = server.handlerFor('GET', '/api/v1/products');
      server.on('GET', '/api/v1/products',
        (request) => (isDown && request.url.includes('parentProductId') ? problem(503, 'INTERNAL_ERROR')
        : list(request)));
    } });
    await onPage(() => screen.queryByText('The child products could not be loaded.'));
    isDown = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await onPage(() => screen.queryByRole('link', { name: 'Gouda' }))).toBeInTheDocument();
  });

  it('W04.6: German', async () => {
    await openStock(1, 'Milk', { german: true });
    expect(heads()).toEqual(['MilkGekauft 14.12.2026 · ALDI', 'MilkGekauft 15.12.2026']);
    expect(tabOf('Bestand')).toBe('Bestand (2)');
  });
});

describe('the numbers in the tabs (W04.1)', () => {
  it('W04.1, D73, D79: the entries in stock are known when the page opens, from the key figures; the tab need not be opened', async () => {
    const { server } = await renderStocked('1', 'Milk');
    await pageBecomes(() => expect([tabOf('Stock'), tabOf('Journal')]).toEqual(['Stock (2)', 'Journal (3)']));
    expect(server.requestsTo('GET', STOCK_PATH)).toEqual([]);
    expect(server.requestsTo('GET', figuresPath(1))).toHaveLength(1);
  });

  describe('W04.1: what is not known any more is not shown', () => {
    /** The key figures are answered only once `answer` is called; `fail`: never. */
    function interrupted() {
      const state = { isDown: false, open: (): void => undefined };
      let gate: Promise<void> | undefined;
      return {
        hold: () => {
          gate = new Promise((resolve) => {
            state.open = resolve;
          });
        },
        answer: () => state.open(),
        fail: () => {
          state.isDown = true;
        },
        recover: () => {
          state.isDown = false;
        },
        arrange: ((_booking, server) => {
          const figures = server.handlerFor('GET', figuresPath(1));
          server.on('GET', figuresPath(1), async (request) => {
            await gate;
            return state.isDown ? problem(500, 'INTERNAL_ERROR') : figures(request);
          });
        }) satisfies StockedPageOptions['arrange'],
      };
    }

    it('W04.1: after a booking there is no number until the server has answered, whatever tab is shown', async () => {
      const figures = interrupted();
      const { user } = await openStock(1, 'Milk', figures);
      await pageBecomes(() => expect(tabOf('Stock')).toBe('Stock (2)'));
      figures.hold();
      await consumeOpened(user);
      await pageBecomes(() => expect(tabOf('Journal')).toBe('Journal (4)')); // the booking is known, the stock is not
      expect(tabOf('Stock')).toBe('Stock');
      await showTab(user, 'Prices');
      expect(tabOf('Stock')).toBe('Stock');
      figures.answer();
      await pageBecomes(() => expect(tabOf('Stock')).toBe('Stock (1)'));
    });

    it('W04.1: figures that cannot be read again leave no number', async () => {
      const figures = interrupted();
      const { user } = await openStock(1, 'Milk', figures);
      figures.fail();
      await consumeOpened(user);
      await pageBecomes(() => expect(tabOf('Journal')).toBe('Journal (4)'));
      await pageBecomes(() => expect(tabOf('Stock')).toBe('Stock'));
    });

    it('W04.1: a change of the stock made elsewhere is followed in every tab', async () => {
      const { booking } = await renderStocked('1', 'Milk');
      await pageBecomes(() => expect(tabOf('Stock')).toBe('Stock (2)'));
      useUp(booking, 102);
      stockChanged();
      await pageBecomes(() => expect(tabOf('Stock')).toBe('Stock (1)'));
    });

    it('W04.1: a filter of the list does not touch the number', async () => {
      const { user, server } = await openStock(1, 'Milk');
      await filterByPantry(user);
      expect(tabOf('Stock')).toBe('Stock (2)');
      stockChanged();
      await pageBecomes(() => expect(server.requestsTo('GET', figuresPath(1))).toHaveLength(2));
      await pageBecomes(() => expect(tabOf('Stock')).toBe('Stock (2)'));
    });

    it('W04.1: an answer from before a change of the stock says nothing about it', async () => {
      const held: (() => void)[] = [];
      let isHeld = false;
      const { booking } = await renderStocked('1', 'Milk', { arrange: (_state, server) => {
        const figures = server.handlerFor('GET', figuresPath(1));
        server.on('GET', figuresPath(1), async (request) => {
          const answer = await figures(request);
          if (isHeld) {
            await new Promise<void>((resolve) => { held.push(resolve); });
          }
          return answer;
        });
      } });
      await pageBecomes(() => expect(tabOf('Stock')).toBe('Stock (2)'));
      isHeld = true;
      stockChanged();
      await pageBecomes(() => expect(held).toHaveLength(1));
      useUp(booking, 102);
      stockChanged();
      await pageBecomes(() => expect(held).toHaveLength(2));
      held[0]?.();
      await new Promise((resolve) => { setTimeout(resolve, 20); }); // the late answer has arrived
      expect(tabOf('Stock')).toBe('Stock');
      held[1]?.();
      await pageBecomes(() => expect(tabOf('Stock')).toBe('Stock (1)'));
    });

    it('W04.1, D79: a booking by someone else, seen when the list is read again, ends the number until the figures are read again', async () => {
      const figures = interrupted();
      const { user, booking, server } = await openStock(1, 'Milk', figures);
      await pageBecomes(() => expect(tabOf('Stock')).toBe('Stock (2)'));
      const asked = server.requestsTo('GET', figuresPath(1)).length;
      useUp(booking, 102);
      figures.hold();
      await user.click(within(table()).getByRole('button', { name: /^Amount/ })); // sorting reads the list anew
      await pageBecomes(() => expect(heads()).toHaveLength(1));
      await pageBecomes(() => expect(tabOf('Stock')).toBe('Stock'));
      figures.answer();
      await pageBecomes(() => expect(tabOf('Stock')).toBe('Stock (1)'));
      expect(server.requestsTo('GET', figuresPath(1))).toHaveLength(asked + 1);
    });

    it('W04.1: figures that keep differing from the list are read again once, not for ever', async () => {
      const { user, server } = await openStock(1, 'Milk', { arrange: (_state, fake) => {
        const figures = fake.handlerFor('GET', figuresPath(1));
        fake.on('GET', figuresPath(1), async (request) => {
          const body = await (await figures(request)).json() as { stockFigures: object };
          return jsonResponse({ ...body, stockFigures: { ...body.stockFigures, entries: 7 } });
        });
      } });
      await pageBecomes(() => expect(server.requestsTo('GET', figuresPath(1))).toHaveLength(2));
      await filterByPantry(user);
      await new Promise((resolve) => { setTimeout(resolve, 20); }); // a filtered answer asks for nothing
      expect(server.requestsTo('GET', figuresPath(1))).toHaveLength(2);
    });

    it('W04.1, W04.6: figures that could not be read are no message of the page, and the next answer of the list tries again', async () => {
      const figures = interrupted();
      const { user, booking, server } = await openStock(1, 'Milk', figures);
      await pageBecomes(() => expect(tabOf('Stock')).toBe('Stock (2)'));
      const asked = server.requestsTo('GET', figuresPath(1)).length;
      const sortAnew = () => user.click(within(table()).getByRole('button', { name: /^Amount/ }));
      useUp(booking, 102);
      figures.fail();
      for (const failed of [1, 2]) {
        await sortAnew();
        await pageBecomes(() => expect(server.requestsTo('GET', figuresPath(1))).toHaveLength(asked + failed));
        await settle();
        expect(tabOf('Stock')).toBe('Stock');
        expect(screen.queryByRole('alert')).toBeNull();
      }
      figures.recover();
      await sortAnew();
      await pageBecomes(() => expect(tabOf('Stock')).toBe('Stock (1)'));
      await settle();
      expect(server.requestsTo('GET', figuresPath(1))).toHaveLength(asked + 3);
    });

    it('W04.6: what the list has read before a change of the stock is not compared with the number after it', async () => {
      let isHeld = false;
      const held = holdAnswers('GET', STOCK_PATH, () => isHeld);
      const { booking, server } = await openStock(1, 'Milk', { arrange: (_state, fake) => { held.before(fake); } });
      await pageBecomes(() => expect(tabOf('Stock')).toBe('Stock (2)'));
      const asked = server.requestsTo('GET', figuresPath(1)).length;
      useUp(booking, 102);
      isHeld = true;
      stockChanged();
      await pageBecomes(() => expect(tabOf('Stock')).toBe('Stock (1)'));
      await settle();
      held.open();
      await pageBecomes(() => expect(heads()).toHaveLength(1));
      await settle();
      expect(server.requestsTo('GET', figuresPath(1))).toHaveLength(asked + 1);
    });

    it('W04.1: a booking by someone else is followed when the product is saved', async () => {
      const { user, booking } = await renderStocked('1', 'Milk');
      await pageBecomes(() => expect(tabOf('Stock')).toBe('Stock (2)'));
      useUp(booking, 102);
      await user.type(await onPage(() => screen.queryByRole('textbox', { name: 'Description' })), '!');
      await user.click(screen.getByRole('button', { name: 'Save' }));
      await pageBecomes(() => expect(tabOf('Stock')).toBe('Stock (1)'));
    });
  });

  it('W04.1: used-up entries do not count as stock', async () => {
    await openStock(1, 'Milk', { arrange: (state) => useUp(state, 102) });
    await pageBecomes(() => expect(tabOf('Stock')).toBe('Stock (1)'));
  });

  it('Q-SEC-7: without the right to read stock or journal neither tab is there, and its address shows the master data',
    async () => {
    const { server } = await renderStocked('1?tab=stock', 'Milk', { permissions: ['MASTERDATA_READ'] });
    expect([tabOf('Stock'), tabOf('Journal')]).toEqual([undefined, undefined]);
    expect(screen.getByRole('tab', { selected: true })).toHaveTextContent('Master data');
    expect(server.requests.filter(({ url }) => /\/stock/.test(url))).toEqual([]);
  });

  it('Q-SEC-7: with JOURNAL_READ only the journal is there', async () => {
    await renderStocked('1', 'Milk', { permissions: ['MASTERDATA_READ', 'JOURNAL_READ'] });
    expect([tabOf('Stock'), tabOf('Journal')]).toEqual([undefined, 'Journal (3)']);
  });

});
