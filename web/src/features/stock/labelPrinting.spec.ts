import { screen } from '@testing-library/vue';
import { describe, expect, it } from 'vitest';
import { withBookings } from '@/test/booking/testBookings';
import { onPage, pageBecomes, routeIs } from '@/test/events';
import { ENTRIES_PATH } from '@/test/labels/labelsServer';
import { expectBusyWithFocus, holdAnswers, sent, type User } from '@/test/pageActions';
import { BOOKER, named, renderStock } from '@/test/stock/stockPages';
import { STOCK_PATH } from '@/test/stock/stockServer';

const mark = (user: User, name: string) => user.click(screen.getByRole('checkbox', { name: named(`Mark ${name}`) }));
const print = () => screen.getByRole('button', { name: 'Print labels' });

describe('labels of marked products (W03.8, W27)', () => {
  it('W03.8: one label of each marked product goes on the print list, then the page that prints them opens', async () => {
    const { user, server, router } = await renderStock();
    await user.click(screen.getByRole('button', { name: 'Entries of Milk' }));
    await mark(user, 'Milk');
    await mark(user, 'Milk, 500 ml, Fridge, Opened, purchased 12/15/2026, due 12/29/2026');
    await mark(user, 'Flour');
    await user.click(print());
    await routeIs(router, (route) => expect(route.path).toBe('/labels'));
    expect(await sent(server.requestsTo('POST', ENTRIES_PATH)[0]))
      .toEqual({ items: [{ productId: 2, copies: 1 }, { productId: 1, copies: 1 }] });
  });

  it('W03.8: who may not open the labels can mark nothing', async () => {
    await renderStock({ permissions: ['STOCK_READ'] });
    expect(screen.queryByRole('checkbox', { name: /^Mark/ })).toBeNull();
    expect(screen.queryByRole('button', { name: 'Print labels' })).toBeNull();
  });

  it('W03.8: a refusal names the product and reads the list again; the focus is on it', async () => {
    const { user, server } = await renderStock();
    const reads = server.requestsTo('GET', STOCK_PATH).length;
    await mark(user, 'Stew'); // no such product at the server of the labels
    await user.click(print());
    const message = await onPage(() => screen.queryByText(/^Nothing was put on the print list\./));
    expect(message).toHaveTextContent('Stew');
    await pageBecomes(() => expect(server.requestsTo('GET', STOCK_PATH)).toHaveLength(reads + 1));
    await pageBecomes(() => expect(document.activeElement).toContainElement(message));
    await user.click(screen.getByRole('button', { name: 'Close message' }));
    expect(screen.queryByText(/^Nothing was put/)).toBeNull();
  });

  it('W03.8: after a lost answer nobody claims that nothing was added', async () => {
    const { user } = await renderStock({ before: (server) => void server.on('POST', ENTRIES_PATH,
      () => Promise.reject(new TypeError('network'))) });
    await mark(user, 'Milk');
    await user.click(print());
    expect(await onPage(() => screen.queryByText(/^The server did not answer\. Check the print list/))).toBeInTheDocument();
  });

  it('W03.8, Q-UX-1: while it runs the button keeps the focus; who leaves meanwhile is told the answer', async () => {
    const held = holdAnswers('POST', ENTRIES_PATH);
    const { user, router } = await renderStock({ before: held.before });
    await mark(user, 'Milk');
    await user.click(print());
    expectBusyWithFocus(print());
    const leaving = router.push('/products');
    held.open();
    await leaving;
    await routeIs(router, (route) => expect(route.path).toBe('/products'));
    expect(await onPage(() => screen.queryByText('Labels put on the print list: 1'))).toBeInTheDocument();
  });

  it('W03.8: who leaves before a refusal is told to check the print list', async () => {
    const held = holdAnswers('POST', ENTRIES_PATH);
    const { user, router } = await renderStock({ before: held.before });
    await mark(user, 'Stew');
    await user.click(print());
    const leaving = router.push('/products');
    held.open();
    await leaving;
    expect(await onPage(() => screen.queryByText(/^The labels could not be put on the print list/))).toBeInTheDocument();
  });

  it('W03.8, W03.4: while labels are being sent, neither the menus of the rows nor "merge" can be used', async () => {
    withBookings(['merge', 'note', 'split']);
    const held = holdAnswers('POST', ENTRIES_PATH);
    const { user } = await renderStock({ permissions: BOOKER, before: held.before });
    await user.click(screen.getByRole('button', { name: 'Entries of Cheese' }));
    await mark(user, 'Cheese, 200 g, Pantry, due 02/01/2027, chill from 12/26/2026');
    await mark(user, 'Cheese, 300 g, Fridge, due 02/03/2027');
    const menu = screen.getByRole('button', { name: named('Actions for Cheese, 300 g, Fridge, due 02/03/2027') });
    const split = screen.getByRole('button', { name: named('Split: Cheese, 300 g, Fridge, due 02/03/2027') });
    const merge = screen.getByRole('button', { name: 'Merge: Cheese' });
    await user.click(print());
    expect(menu).toBeDisabled();
    expect(split).toHaveAttribute('aria-disabled', 'true');
    expect(merge).toHaveAttribute('aria-disabled', 'true');
    await user.click(merge);
    expect(screen.queryByRole('dialog')).toBeNull();
    held.open();
  });
});
