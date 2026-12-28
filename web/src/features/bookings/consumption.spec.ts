import { screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { problem, serverText } from '@/test/masterData/masterDataServer';
import {
  chooseProduct, confirmation, entryRadios, entryTexts, openedDialog, renderBooking, renderStockForBooking,
} from '@/test/booking/bookingPages';
import { bookingsTo, CONSUMPTIONS, loseAnswers } from '@/test/booking/bookingServer';
import { onPage, pageBecomes, removed, routeIs, titleShown } from '@/test/events';
import type { FakeServer } from '@/test/fakeServer';
import { holdAnswers, plain, replace, sent, type User } from '@/test/pageActions';
import { simulateKeys } from '@/test/products/scannerKeys';
import { named } from '@/test/stock/stockPages';
import { COOKED, removeEntry, stockedEntry, GRAM } from '@/test/stock/stockServer';

const PAGE = '/bookings/consumption';
const keys = simulateKeys();
const amount = () => screen.getByRole('textbox', { name: 'Amount' });
const book = () => screen.getByRole('button', { name: 'Consume' });
const press = (user: User, name: string) => user.click(screen.getByRole('button', { name: named(name) }));
const said = (text: string) => onPage(() => screen.queryByText((_, element) => element !== null
  && element.children.length === 0 && plain(element.textContent).includes(text)));
const headerOf = (request: Request | undefined) => request?.headers.get('Idempotency-Key');
const lastBooking = (server: FakeServer) => sent(bookingsTo(server, CONSUMPTIONS).at(-1));

/** It goes on: Vue takes an event for older than a handler added within the same millisecond. */
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], shouldAdvanceTime: true, now: new Date('2026-12-26T12:00:00Z') });
});
afterEach(() => {
  vi.useRealTimers();
});

describe('consumption as a page (W19.2, FM-BK-8, W00.2)', () => {
  it('W00.2, W19.1: the page is reached from "Bookings" and begins with the choice of the product', async () => {
    await renderBooking(PAGE);
    expect(screen.getByRole('heading', { level: 1, name: 'Consumption' })).toBeInTheDocument();
    expect(screen.queryByRole('textbox', { name: 'Amount' })).toBeNull();
    expect(screen.queryByRole('button', { name: 'Consume' })).toBeNull();
    expect(screen.getAllByRole('link', { name: 'Spoilage' })[0]).toHaveAttribute('href', '/bookings/spoilage');
  });

  it('W00.2, Q-UX-1: in a narrow window the menu leads to the page, which books as in a wide one', async () => {
    const { user, router } = await renderBooking('/bookings/spoilage');
    await user.click(screen.getByRole('button', { name: 'Open navigation' }));
    const drawer = await onPage(() => screen.queryByRole('dialog', { name: 'Navigation' }));
    await user.click(within(drawer).getByRole('link', { name: 'Consumption' }));
    await routeIs(router, (route) => expect(route.name).toBe('bookingConsume'));
    await titleShown('Consumption');
    await removed(drawer);
    await chooseProduct(user, 'Milk');
    await user.type(amount(), '50');
    await user.click(book());
    await confirmation('Consumed: 50 ml Milk');
  });

  it('FM-S-4, D58: the entries stand in the order in which the server uses them, with what it would take', async () => {
    const { user } = await renderBooking(PAGE);
    await chooseProduct(user, 'Milk');
    expect(entryTexts()[0]).toBe('Suggestion: in the order "use first"');
    expect(entryTexts()[1]).toMatch(/^Fridge · opened .* 500 ml .* due 12\/29\/2026/);
    await user.type(amount(), '700');
    await pageBecomes(() => expect(entryTexts()[1]).toContain('500 ml taken, 0 ml stays'));
    expect(entryTexts()[2]).toContain('200 ml taken, 800 ml stays');
  });

  it('FM-BK-4 to FM-BK-6, W00.8: books once with key, note and time, confirms it and is ready for the next', async () => {
    const { user, server, state } = await renderBooking(PAGE);
    await chooseProduct(user, 'Milk');
    await user.type(amount(), '700');
    expect(screen.getByRole('combobox', { name: 'Key' })).toHaveTextContent('Eaten');
    await user.type(screen.getByRole('textbox', { name: 'Note' }), 'Pancakes');
    const time = screen.getByLabelText('Time');
    await user.type(time, '2026-12-25T18:30');
    await user.click(book());
    await confirmation('Consumed: 500 ml Milk, 200 ml Milk');
    const [request, ...others] = bookingsTo(server, CONSUMPTIONS);
    expect(others).toEqual([]);
    expect(headerOf(request)).toMatch(/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/);
    expect(await sent(request)).toEqual({ keyId: 91, note: 'Pancakes', occurredAt: '2026-12-25T17:30:00.000Z',
      lines: [{ productId: 1, amount: 700, unit: '3' }] });
    expect(state.transactions).toHaveLength(1);
    expect(screen.getByRole('searchbox')).toHaveFocus();
    expect(screen.queryByRole('textbox', { name: 'Amount' })).toBeNull();
    await chooseProduct(user, 'Milk');
    expect(amount()).toHaveValue('');
    expect(screen.getByRole('textbox', { name: 'Note' })).toHaveValue('');
  });

  it('W19.2: quick choices fill in the quick amount, one package and everything, and book nothing', async () => {
    const { user, server } = await renderBooking(PAGE);
    await chooseProduct(user, 'Milk');
    await press(user, '200 ml');
    expect(amount()).toHaveValue('200');
    await press(user, '1 package (1 pack)');
    expect(amount()).toHaveValue('1');
    expect(screen.getByRole('combobox', { name: 'Unit' })).toHaveTextContent('Package');
    await press(user, 'Everything (1,500 ml)');
    expect(plain((amount() as HTMLInputElement).value)).toBe('1500');
    expect(bookingsTo(server, CONSUMPTIONS)).toHaveLength(0);
  });

  it('FM-BK-8, D58: what is missing is said before booking, and the available amount can be taken', async () => {
    const { user, server } = await renderBooking(PAGE);
    await chooseProduct(user, 'Milk');
    await user.type(amount(), '2');
    await user.selectOptions(screen.getByRole('combobox', { name: 'Unit' }), 'Package (pack)');
    await said('Not enough in stock: 1,500 ml (1.5 pack) available, 500 ml missing.');
    await press(user, 'Use the available amount (1,500 ml)');
    await pageBecomes(() => expect(screen.queryByText(/Not enough in stock/)).toBeNull());
    await user.click(book());
    await confirmation('Consumed');
    expect(await lastBooking(server)).toMatchObject({ lines: [{ productId: 1, amount: 1500, unit: '3' }] });
  });

  it('FM-BK-8: a refusal for missing stock stands at the amount and names what is there', async () => {
    const { user, server, state } = await renderBooking(PAGE);
    await chooseProduct(user, 'Milk');
    await user.type(amount(), '1400');
    await said('900 ml taken');
    removeEntry(state.stock, 102); // somebody else was faster
    await user.click(book());
    await pageBecomes(() => expect(amount()).toHaveAttribute('aria-invalid', 'true'));
    await said('1,000 ml available, 400 ml missing');
    expect(amount()).toHaveValue('1400');
    expect(bookingsTo(server, CONSUMPTIONS)).toHaveLength(1);
  });

  it('D58: only stock without a state is suggested; what lies in other states is said and can be chosen', async () => {
    const { user, server } = await renderBooking(PAGE);
    await chooseProduct(user, 'Flour');
    await said('In other states: 250 g');
    expect(entryTexts()[2]).toContain('Fridge · cooked');
    await user.click(entryRadios()[2] as HTMLElement);
    await user.type(amount(), '100');
    await user.click(book());
    await confirmation('Consumed: 100 g Flour');
    expect(await lastBooking(server)).toMatchObject({ lines: [{ stockEntryId: 104, amount: 100, unit: '1' }] });
  });

  it('D58 (e): what the chosen entry does not have is taken from stock like it, as two lines with the amounts of the server', async () => {
    const { user, server, state } = await renderBooking(PAGE, { arrange: ({ stock }) => {
      stock.products[1]?.entries.push(stockedEntry(108, { id: 2, name: 'Flour' }, 'Pantry', { amount: 90, unit: GRAM }, { state: COOKED }));
    } });
    await chooseProduct(user, 'Flour');
    await user.click(entryRadios()[2] as HTMLElement);
    await user.type(amount(), '300');
    await pageBecomes(() => expect(entryTexts().filter((text) => text.includes('taken'))).toHaveLength(2));
    await user.click(book());
    await confirmation('Consumed');
    expect(await lastBooking(server)).toMatchObject({ lines: [{ stockEntryId: 104, amount: 250, unit: '1' },
      { productId: 2, amount: 50, unit: '1', stateId: 1 }] });
    expect(state.transactions[0]?.rows).toHaveLength(2);
  });

  it('D58 (e): without "take the rest" the entry alone is asked for, and its shortage is said', async () => {
    const { user, server } = await renderBooking(PAGE);
    await chooseProduct(user, 'Milk');
    await user.click(entryRadios()[1] as HTMLElement);
    await user.click(screen.getByRole('checkbox', { name: /take the rest/ }));
    await user.type(amount(), '700');
    await said('500 ml available, 200 ml missing');
    await user.click(book());
    await pageBecomes(() => expect(amount()).toHaveAttribute('aria-invalid', 'true'));
    expect(await lastBooking(server)).toMatchObject({ lines: [{ stockEntryId: 102, amount: 700, unit: '3' }] });
  });

  it('W19, D58 (b): a passed use-by date of what would be taken is warned about before booking', async () => {
    const { user } = await renderBooking(PAGE);
    await chooseProduct(user, 'Milk');
    await user.type(amount(), '100');
    await said('100 ml taken');
    expect(screen.queryByText(/Do not eat it/)).toBeNull();
    await replace(user, amount(), '700');
    await said('Do not eat it');
  });

  it('FM-U-5: a unit that does not convert is said at once and stands at the unit when booked', async () => {
    const { user } = await renderBooking(PAGE, { arrange: (state) => {
      Object.assign(state.details[2] ?? {}, { purchaseUnit: { id: 4, name: 'Package', namePlural: 'Packages', abbreviation: 'pack', decimals: 2 } });
    } });
    await chooseProduct(user, 'Flour');
    await press(user, '1 package (1 pack)');
    await said('There is no conversion');
    await user.click(book());
    await pageBecomes(() => expect(screen.getByRole('combobox', { name: 'Unit' })).toHaveAttribute('aria-invalid', 'true'));
  });

  it('D52: a time in the future is refused at its field, and an unfinished one is not sent', async () => {
    const { user, server } = await renderBooking(PAGE);
    await chooseProduct(user, 'Milk');
    await user.type(amount(), '100');
    await user.type(screen.getByLabelText('Time'), '2026-12-27T10:00');
    await user.click(book());
    await pageBecomes(() => expect(screen.getByLabelText('Time')).toHaveAccessibleDescription(/must not be in the future/));
    expect(bookingsTo(server, CONSUMPTIONS)).toHaveLength(1);
  });

  it('W19: the user is asked before entered data is given up, and "cancel" begins anew', async () => {
    const { user } = await renderBooking(PAGE);
    await chooseProduct(user, 'Milk');
    await user.type(amount(), '100');
    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    const question = await onPage(() => screen.queryByRole('alertdialog'));
    await user.click(within(question).getByRole('button', { name: /Discard/ }));
    await pageBecomes(() => expect(screen.getByRole('searchbox')).toHaveFocus());
  });

  it('W19: a list that cannot be read is said in place and can be read again', async () => {
    let fails = true;
    const { user } = await renderBooking(PAGE, { arrange: (_state, server) => {
      const types = server.handlerFor('GET', '/api/v1/booking-types');
      server.on('GET', '/api/v1/booking-types', (request) => (fails ? problem(403, 'FORBIDDEN') : types(request)));
    } });
    await chooseProduct(user, 'Milk');
    await said('The keys could not be loaded.');
    fails = false;
    await press(user, 'Try again');
    await onPage(() => screen.queryByRole('combobox', { name: 'Key' }));
  });

  it('W19.2, Q-I18N: German with its own decimals', async () => {
    const { user } = await renderBooking(PAGE, { german: true });
    await chooseProduct(user, 'Milk');
    await user.type(screen.getByRole('textbox', { name: 'Menge' }), '1600,5');
    await said('Nicht genug im Bestand: 1.500 ml verfügbar, 100,5 ml fehlen.');
    await user.clear(screen.getByRole('textbox', { name: 'Menge' }));
    await user.type(screen.getByRole('textbox', { name: 'Menge' }), '0,5');
    await user.click(screen.getByRole('button', { name: 'Verbrauchen' }));
    await confirmation('Verbraucht: 0,5 ml Milk');
  });
});

describe('sending once (FM-BK-6, D54)', () => {
  it('FM-BK-6, D54: after a lost answer the same booking goes again with the same key and is booked once', async () => {
    const { user, server, state } = await renderBooking(PAGE);
    loseAnswers(server, CONSUMPTIONS);
    await chooseProduct(user, 'Milk');
    await user.type(amount(), '1500');
    await user.click(book());
    await said('Nobody knows whether this was booked.');
    // the stock was read again: everything is gone, but what was sent is repeated as it was
    await user.click(book());
    await confirmation('Consumed: 500 ml Milk, 1,000 ml Milk');
    const [first, second] = bookingsTo(server, CONSUMPTIONS);
    expect(headerOf(second)).toBe(headerOf(first));
    expect(await sent(second)).toEqual(await sent(first));
    expect(state.transactions).toHaveLength(1);
  });

  it('FM-BK-6: another input after a lost answer, and the next booking, have keys of their own', async () => {
    const { user, server, state } = await renderBooking(PAGE);
    loseAnswers(server, CONSUMPTIONS);
    await chooseProduct(user, 'Milk');
    await user.type(amount(), '100');
    await user.click(book());
    await said('Nobody knows');
    await replace(user, amount(), '200');
    await user.click(book());
    await confirmation('Consumed: 200 ml Milk');
    await chooseProduct(user, 'Milk');
    await user.type(amount(), '200');
    await user.click(book());
    await pageBecomes(() => expect(state.transactions).toHaveLength(3));
    expect(new Set(bookingsTo(server, CONSUMPTIONS).map(headerOf)).size).toBe(3);
  });

  it.each([['Cancel'], ['Choose another product']])(
    'FM-BK-6, D54: "%s" and "discard" give up what had no answer: the same input afterwards is booked, not only confirmed', async (way) => {
      const { user, server, state } = await renderBooking(PAGE);
      loseAnswers(server, CONSUMPTIONS);
      await chooseProduct(user, 'Milk');
      await user.type(amount(), '100');
      await user.click(book());
      await said('Nobody knows');
      await press(user, way);
      await user.click(within(await onPage(() => screen.queryByRole('alertdialog'))).getByRole('button', { name: /Discard/ }));
      await pageBecomes(() => expect(screen.getByRole('searchbox')).toHaveFocus());
      await chooseProduct(user, 'Milk');
      await user.type(amount(), '100');
      await user.click(book());
      await confirmation('Consumed: 100 ml Milk');
      expect(state.transactions).toHaveLength(2);
    });

  it('FM-BK-6: a permission taken away and given back between the repetitions does not book twice', async () => {
    let isForbidden = false;
    const { user, server, state } = await renderBooking(PAGE);
    loseAnswers(server, CONSUMPTIONS);
    const answer = server.handlerFor('POST', CONSUMPTIONS);
    server.on('POST', CONSUMPTIONS, (request) => (isForbidden && !request.url.includes('preview') ? problem(403, 'FORBIDDEN') : answer(request)));
    await chooseProduct(user, 'Milk');
    await user.type(amount(), '100');
    await user.click(book());
    await said('Nobody knows');
    isForbidden = true;
    await user.click(book());
    await said(serverText('server.error.FORBIDDEN'));
    isForbidden = false;
    await user.click(book());
    await confirmation('Consumed: 100 ml Milk');
    expect(state.transactions).toHaveLength(1);
  });

  it('FM-BK-6: a repetition for the entry that was used up is not stopped by the entry being gone', async () => {
    const { user, server, state } = await renderBooking(PAGE);
    loseAnswers(server, CONSUMPTIONS);
    await chooseProduct(user, 'Milk');
    await user.click(entryRadios()[1] as HTMLElement);
    await user.type(amount(), '500');
    await user.click(book());
    await said('Nobody knows');
    await user.click(book());
    await confirmation('Consumed: 500 ml Milk');
    expect(state.transactions).toHaveLength(1);
  });

  it('W19: a conflict offers to read the stock again and keeps the input', async () => {
    let conflicts = 1;
    const { user, server } = await renderBooking(PAGE, { arrange: (_state, fake) => {
      const answer = fake.handlerFor('POST', CONSUMPTIONS);
      fake.on('POST', CONSUMPTIONS, (request) => (!request.url.includes('preview') && conflicts-- > 0
        ? problem(409, 'CONCURRENT_MODIFICATION') : answer(request)));
    } });
    await chooseProduct(user, 'Milk');
    await user.type(amount(), '100');
    await user.click(book());
    await said('The stock has changed in the meantime.');
    await press(user, 'Reload');
    await pageBecomes(() => expect(screen.queryByText(/The stock has changed in the meantime/)).toBeNull());
    expect(amount()).toHaveValue('100');
    await user.click(book());
    await confirmation('Consumed: 100 ml Milk');
    expect(bookingsTo(server, CONSUMPTIONS)).toHaveLength(2);
  });
});

describe('scans (W00.4, FM-QR-2, W04.4)', () => {
  it('W00.4, FM-QR-2: a hand scanner chooses the product of a barcode or a label, wherever the focus is', async () => {
    const { user, server } = await renderBooking(PAGE);
    screen.getByRole('heading', { level: 1 }).focus();
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    await onPage(() => screen.queryByText('Milk', { selector: 'strong' }));
    keys.likeScanner();
    await user.keyboard('grocman:p:2{Enter}');
    await onPage(() => screen.queryByText('Flour', { selector: 'strong' }));
    expect(bookingsTo(server, CONSUMPTIONS)).toHaveLength(0);
  });

  it('W00.4: a scanned package offers its content and counts for the conversion', async () => {
    const { user, server } = await renderBooking(PAGE);
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    keys.likePerson();
    await press(user, plain((await onPage(() => screen.queryByRole('button', { name: /^1 package/ }))).textContent));
    await user.click(book());
    await confirmation('Consumed');
    expect(await lastBooking(server)).toMatchObject({ lines: [{ productId: 1, productBarcodeId: 11, amount: 1000, unit: '3' }] });
  });

  it('W04.4: neither Enter nor a scan in a field books; the field keeps its input and the scan is said to be unused', async () => {
    const { user, server } = await renderBooking(PAGE);
    await chooseProduct(user, 'Milk');
    await user.type(amount(), '100{Enter}');
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    await said('The scanned code 4001234567893 was not used');
    expect(amount()).toHaveValue('100');
    expect(bookingsTo(server, CONSUMPTIONS)).toHaveLength(0);
  });

  it('W00.4, W05: an unknown barcode is said; creating the product is offered only with the permission', async () => {
    const { user } = await renderBooking(PAGE);
    keys.likeScanner();
    await user.keyboard('4009999999991{Enter}');
    await said('No product has the barcode 4009999999991.');
    expect(screen.queryByRole('button', { name: 'Create product' })).toBeNull();
  });

  it('W00.4, W05: with the permission the product is created from here', async () => {
    const { user } = await renderBooking(PAGE, { permissions: ['STOCK_READ', 'STOCK_BOOK', 'MASTERDATA_READ', 'MASTERDATA_WRITE'] });
    keys.likePerson();
    await user.type(screen.getByRole('searchbox'), 'Quinoa{Enter}');
    await said('No product with stock is called "Quinoa".');
    await press(user, 'Create product');
    const creation = await onPage(() => screen.queryByRole('dialog'));
    expect(within(creation).getByRole('textbox', { name: /^Name/ })).toHaveValue('Quinoa');
  });

  it('W00.4: several products with the name are offered; one without stock-keeping is refused', async () => {
    const { user } = await renderBooking(PAGE);
    await user.type(screen.getByRole('searchbox'), 'e{Enter}');
    const found = await onPage(() => screen.queryByRole('group', { name: 'Products found' }));
    await user.click(within(found).getByRole('button', { name: 'Cheese' }));
    await onPage(() => screen.queryByText('Cheese', { selector: 'strong' }));
    await press(user, 'Choose another product');
    await pageBecomes(() => expect(screen.getByRole('searchbox')).toHaveFocus());
    keys.likePerson();
    await user.type(screen.getByRole('searchbox'), 'grocman:p:5{Enter}');
    await said('No stock is kept for Salt.');
  });
});

describe('consumption as a dialog (W03.3, W19.1)', () => {
  it('W19.1: from a product of the stock page; the page shows the new stock and the focus returns', async () => {
    const { user, server } = await renderStockForBooking();
    const opener = screen.getByRole('button', { name: 'Consume: Milk' });
    await user.click(opener);
    const dialog = await openedDialog('Consume');
    expect(within(dialog).getByText('Milk', { selector: 'strong' })).toBeInTheDocument();
    await user.type(within(dialog).getByRole('textbox', { name: 'Amount' }), '100');
    await user.click(within(dialog).getByRole('button', { name: 'Consume' }));
    await removed(dialog);
    await confirmation('Consumed: 100 ml Milk');
    await said('1,400 ml');
    expect(await lastBooking(server)).toMatchObject({ lines: [{ productId: 1, amount: 100, unit: '3' }] });
    await pageBecomes(() => expect(screen.getByRole('button', { name: 'Consume: Milk' })).toHaveFocus());
  });

  it('W19.1: from an entry it is chosen already', async () => {
    const { user, server } = await renderStockForBooking();
    await user.click(screen.getByRole('button', { name: 'Entries of Milk' }));
    await user.click(screen.getByRole('button', { name: named('Consume: Milk, 1,000 ml, Fridge, purchased 12/14/2026, ALDI, due 12/20/2026') }));
    const dialog = await openedDialog('Consume');
    await user.click(await onPage(() => within(dialog).queryByRole('button', { name: named('Everything (1,000 ml)') })));
    await user.click(within(dialog).getByRole('button', { name: 'Consume' }));
    await removed(dialog);
    expect(await lastBooking(server)).toMatchObject({ lines: [{ stockEntryId: 101, amount: 1000, unit: '3' }] });
  });

  it('W19.1, Q-UX-1: Escape closes the dialog without a question while nothing is entered; not while it books', async () => {
    vi.useRealTimers(); // Escape follows the opening so fast that the faked clock has not moved between them
    const held = holdAnswers('POST', CONSUMPTIONS, (request) => !request.url.includes('preview'));
    const { user, server } = await renderStockForBooking({ arrange: (_state, fake) => held.before(fake) });
    const opener = screen.getByRole('button', { name: 'Consume: Milk' });
    await user.click(opener);
    const first = await openedDialog('Consume');
    await user.keyboard('{Escape}');
    await removed(first);
    expect(opener).toHaveFocus();
    await user.click(opener);
    const dialog = await openedDialog('Consume');
    await user.type(within(dialog).getByRole('textbox', { name: 'Amount' }), '100');
    await user.click(within(dialog).getByRole('button', { name: 'Consume' }));
    await user.keyboard('{Escape}');
    expect(dialog).toBeInTheDocument();
    held.open();
    await removed(dialog);
    expect(bookingsTo(server, CONSUMPTIONS)).toHaveLength(1);
  });

  it('W19: after a lost answer the page behind reads the stock again while the dialog stays', async () => {
    const { user, server } = await renderStockForBooking();
    loseAnswers(server, CONSUMPTIONS);
    await user.click(screen.getByRole('button', { name: 'Consume: Milk' }));
    const dialog = await openedDialog('Consume');
    await user.type(within(dialog).getByRole('textbox', { name: 'Amount' }), '100');
    const before = server.requestsTo('GET', '/api/v1/stock').length;
    await user.click(within(dialog).getByRole('button', { name: 'Consume' }));
    await said('Nobody knows');
    await pageBecomes(() => expect(server.requestsTo('GET', '/api/v1/stock').length).toBeGreaterThan(before));
    expect(dialog).toBeInTheDocument();
  });
});

