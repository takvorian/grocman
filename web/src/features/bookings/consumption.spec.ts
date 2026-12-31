import { screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { stockChanged } from '@/shared/booking';
import { PREVIEW_DELAY_MS } from '@/shared/booking/form';
import { problem, serverText } from '@/test/masterData/masterDataServer';
import {
  chooseAnother, chooseProduct, confirmation, entryRadios, entryTexts, openedDialog, renderBooking, renderStockForBooking,
} from '@/test/booking/bookingPages';
import { bookingsTo, CONSUMPTIONS, ENTRIES, loseAnswers, PACK, type BookingState } from '@/test/booking/bookingServer';
import { settle } from '@/test/app';
import { onPage, pageBecomes, removed, routeIs, titleShown } from '@/test/events';
import { installationSettings, type FakeServer } from '@/test/fakeServer';
import { holdAnswers, plain, replace, sent, type User } from '@/test/pageActions';
import { installFakeCamera } from '@/test/scan/fakeCamera';
import { simulateKeys } from '@/test/products/scannerKeys';
import { named } from '@/test/stock/stockPages';
import { COOKED, GRAM, PIECE, removeEntry, stockedEntry } from '@/test/stock/stockServer';

const PAGE = '/bookings/consumption';
const keys = simulateKeys();
const amount = () => screen.getByRole('textbox', { name: 'Amount' });
const book = () => screen.getByRole('button', { name: 'Consume' });
const press = (user: User, name: string) => user.click(screen.getByRole('button', { name: named(name) }));
const said = (text: string) => onPage(() => screen.queryByText((_, element) => element !== null
  && element.children.length === 0 && plain(element.textContent).includes(text)));
/** Beside the name of the product. */
const inStock = (text: string) => pageBecomes(() => expect(plain(document.body.textContent).replace(/\s+/g, ' ')).toContain(text));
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

  it('Q-NF-5: the time is that of the installation, not of the browser, and the field says so where they differ', async () => {
    const { user, server } = await renderBooking(PAGE, { arrange: (_state, fake) => {
      fake.settings = installationSettings({ 'general.timeZone': 'America/New_York' });
    } });
    await chooseProduct(user, 'Milk');
    await user.type(amount(), '100');
    expect(screen.getByLabelText('Time')).toHaveAccessibleDescription('Empty: now. The time is that of the time zone America/New_York.');
    await user.type(screen.getByLabelText('Time'), '2026-12-25T18:30');
    await user.click(book());
    await confirmation('Consumed');
    expect(await lastBooking(server)).toMatchObject({ occurredAt: '2026-12-25T23:30:00.000Z' });
  });

  it('W19.2: the unit the product is consumed in is proposed; it does not change below an amount that was typed before it was known', async () => {
    const held = holdAnswers('GET', '/api/v1/products/1');
    const arrange = ({ details }: BookingState): void => {
      Object.assign(details[1] ?? {}, { consumeUnit: PACK });
    };
    const { user } = await renderBooking(PAGE, { arrange: (state, fake) => {
      arrange(state);
      held.before(fake);
    } });
    const unit = () => screen.getByRole('combobox', { name: 'Unit' });
    await chooseProduct(user, 'Milk');
    expect(unit()).toHaveDisplayValue('ml');
    await user.type(amount(), '100');
    held.open();
    await onPage(() => screen.queryByRole('button', { name: /^1 package/ }));
    expect(unit()).toHaveDisplayValue('ml');
    await user.clear(amount());
    await chooseAnother(user);
    await chooseProduct(user, 'Milk');
    await pageBecomes(() => expect(unit()).toHaveDisplayValue('Package (pack)'));
    await press(user, 'Choose another product'); // a proposal is no input: nothing is asked
    await pageBecomes(() => expect(screen.getByRole('searchbox')).toHaveFocus());
  });

  it('W19.2: one package is offered as well when the product is stocked in packages', async () => {
    const { user } = await renderBooking(PAGE, { arrange: ({ details }) => {
      Object.assign(details[7] ?? {}, { purchaseUnit: PIECE });
    } });
    await chooseProduct(user, 'Stew');
    expect(screen.getByLabelText('Time')).toHaveAccessibleDescription('Empty: now'); // the zone is said only where it differs
    await user.click(await onPage(() => screen.queryByRole('button', { name: named('1 package (1 pcs)') })));
    expect(amount()).toHaveValue('1');
  });

  it('W19, D58: one change of the input asks once; what was said of the input before is not shown for the new one', async () => {
    const { user, server } = await renderBooking(PAGE);
    await chooseProduct(user, 'Milk');
    const asked = async (act: () => Promise<unknown>): Promise<number> => {
      const before = server.requestsTo('POST', CONSUMPTIONS).length;
      await act();
      await new Promise((resolve) => { setTimeout(resolve, 3 * PREVIEW_DELAY_MS); });
      return server.requestsTo('POST', CONSUMPTIONS).length - before;
    };
    await inStock('Milk 1,500 ml in stock');
    expect(await asked(() => user.type(amount(), '7'))).toBe(1);
    expect(entryTexts()[1]).toContain('7 ml taken');
    expect(await asked(() => user.click(entryRadios()[1] as HTMLElement))).toBe(1); // "take the rest" is on, and nothing is missing
    await user.type(amount(), '00');
    expect(entryTexts()[1]).toContain('What would be taken is being determined.');
    expect(entryTexts()[1]).not.toContain('7 ml taken');
    await pageBecomes(() => expect(entryTexts()[1]).toContain('500 ml taken'));
  });

  it('W19: while the first input is being asked about, that is said', async () => {
    const held = holdAnswers('POST', CONSUMPTIONS, ({ url }) => url.includes('preview') && asked);
    let asked = false;
    const { user } = await renderBooking(PAGE, { arrange: (_state, server) => held.before(server) });
    await chooseProduct(user, 'Milk');
    await inStock('Milk 1,500 ml in stock');
    expect(screen.queryByText('What would be booked is being determined.')).toBeNull();
    asked = true;
    await user.type(amount(), '7');
    await said('What would be booked is being determined.');
    held.open();
    await said('7 ml taken');
    expect(screen.queryByText('What would be booked is being determined.')).toBeNull();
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
    expect(amount()).toHaveFocus();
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

  it('D58 (e): what a refusal says of the rest is not put into the amount of the whole booking', async () => {
    const { user, state } = await renderBooking(PAGE, { arrange: ({ stock }, server) => {
      stock.products[1]?.entries.push(stockedEntry(108, { id: 2, name: 'Flour' }, 'Pantry', { amount: 90, unit: GRAM }, { state: COOKED }));
      const answer = server.handlerFor('POST', CONSUMPTIONS);
      server.on('POST', CONSUMPTIONS, async (request) => (request.url.includes('preview')
        && (await request.clone().json() as { lines: unknown[] }).lines.length > 1 ? problem(500, 'INTERNAL_ERROR') : answer(request)));
    } });
    await chooseProduct(user, 'Flour');
    await user.click(entryRadios()[2] as HTMLElement);
    await user.type(amount(), '330');
    await said('What would be booked could not be determined.');
    (state.stock.products[1]?.entries.at(-1)?.entry ?? { stockAmount: {} }).stockAmount = { amount: 40, unit: GRAM };
    await user.click(book());
    await said('Not enough in stock: 40 g available, 40 g missing.');
    expect(screen.queryByRole('button', { name: /Use the available/ })).toBeNull();
    expect(amount()).toHaveValue('330');
  });

  it('D58: "without a state" is said only where there is stock with one; with that alone nothing is called empty', async () => {
    const { user } = await renderBooking(PAGE, { arrange: ({ stock }, server) => {
      const answer = server.handlerFor('GET', ENTRIES);
      server.on('GET', ENTRIES, (request) => (request.url.includes('productId=2&') || request.url.endsWith('productId=2')
        ? problem(500, 'INTERNAL_ERROR') : answer(request)));
      removeEntry(stock, 103);
    } });
    await chooseProduct(user, 'Milk');
    await inStock('Milk 1,500 ml in stock');
    expect(screen.queryByText(/without a state/)).toBeNull();
    await user.type(await chooseAnother(user), 'Flour{Enter}');
    await inStock('Flour 0 g without a state in stock');
    await said('Of this product there is only stock in other states.');
    await said('In other states: 250 g');
    expect(screen.queryByText('Nothing of this product is in stock.')).toBeNull();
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

  it('FM-S-3: on its use-by date an entry has not expired', async () => {
    const { user } = await renderBooking(PAGE, { arrange: ({ stock }) => {
      Object.assign(stock.products[0]?.entries[1]?.entry ?? {}, { dueDate: '2026-12-26' });
    } });
    await chooseProduct(user, 'Milk');
    await user.type(amount(), '100');
    await said('100 ml taken');
    expect(entryTexts()[1]).toContain('due 12/26/2026');
    expect(entryTexts()[1]).not.toContain('use-by date passed');
    expect(entryTexts()[2]).toContain('use-by date passed');
    expect(screen.queryByText(/Do not eat it/)).toBeNull();
  });

  it('FM-U-5: a package that does not convert is offered neither as a unit nor as a quick choice', async () => {
    const { user } = await renderBooking(PAGE, { arrange: (state) => {
      Object.assign(state.details[2] ?? {}, { purchaseUnit: PACK });
    } });
    await chooseProduct(user, 'Flour');
    await onPage(() => screen.queryByRole('button', { name: /^Everything/ }));
    expect(screen.queryByRole('button', { name: /^1 package/ })).toBeNull();
    expect(within(screen.getByRole('combobox', { name: 'Unit' })).getAllByRole('option')
      .map(({ textContent }) => textContent.trim())).toEqual(['g']);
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
    await user.clear(amount());
    await said('What you have entered now would be booked in addition.');
    await user.click(book());
    await said('Please correct the marked fields');
    await said('The server did not answer to an earlier booking of this form: nobody knows whether it was booked.');
    await user.type(amount(), '200');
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
    await pageBecomes(() => expect(entryTexts().some((text) => text.includes('opened'))).toBe(false)); // the page knows it is gone
    await user.click(book());
    await confirmation('Consumed: 500 ml Milk');
    expect(state.transactions).toHaveLength(1);
  });

  it('W19: an entry somebody else used up is refused before anything is sent', async () => {
    const { user, server, state } = await renderBooking(PAGE);
    await chooseProduct(user, 'Milk');
    await user.click(entryRadios()[1] as HTMLElement);
    await user.type(amount(), '500');
    removeEntry(state.stock, 102);
    stockChanged();
    await pageBecomes(() => expect(entryTexts().some((text) => text.includes('opened'))).toBe(false));
    await user.click(book());
    await said('This stock entry is no longer in stock.');
    expect(bookingsTo(server, CONSUMPTIONS)).toHaveLength(0);
  });

  it('FM-BK-6, W19: what is typed, pasted or pressed while the booking is sent is not part of it and changes nothing', async () => {
    const held = holdAnswers('POST', CONSUMPTIONS, (request) => !request.url.includes('preview'));
    const { user, server } = await renderBooking(PAGE, { arrange: (_state, fake) => {
      loseAnswers(fake, CONSUMPTIONS);
      held.before(fake);
    } });
    await chooseProduct(user, 'Milk');
    await user.type(amount(), '100');
    await user.click(book());
    await pageBecomes(() => expect(bookingsTo(server, CONSUMPTIONS)).toHaveLength(1));
    await user.click(amount());
    for (const act of [() => user.paste('7'), () => user.keyboard('8'), () => user.keyboard('{Backspace}'), () => user.keyboard('{Enter}')]) {
      await act();
      expect(amount()).toHaveValue('100');
    }
    // a select changes with the arrow keys and says nothing beforehand; keys that lead on still do
    const isLeft = (key: string): boolean => screen.getByRole('combobox', { name: 'Unit' })
      .dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true }));
    expect(isLeft('ArrowDown')).toBe(false);
    expect(isLeft('Tab')).toBe(true);
    held.open();
    await said('Nobody knows');
    await user.click(book());
    await confirmation('Consumed: 100 ml Milk');
    const [first, second, ...others] = bookingsTo(server, CONSUMPTIONS);
    expect(others).toEqual([]);
    expect(headerOf(second)).toBe(headerOf(first));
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
    await pageBecomes(() => expect(amount()).toHaveFocus());
    keys.likeScanner();
    await user.keyboard('grocman:p:2{Enter}');
    await onPage(() => screen.queryByText('Flour', { selector: 'strong' }));
    expect(bookingsTo(server, CONSUMPTIONS)).toHaveLength(0);
  });

  it('W04.4, FM-QR-2, Q-UX-1: the camera reads a barcode into the booking, which goes on at the amount', async () => {
    const camera = installFakeCamera();
    const { user, server } = await renderBooking(PAGE);
    camera.sees([]);
    await press(user, 'Scan with camera');
    const dialog = await onPage(() => screen.queryByRole('dialog', { name: 'Scan with the camera' }));
    camera.sees(['4001234567893']);
    await removed(dialog);
    await onPage(() => screen.queryByText('Milk', { selector: 'strong' }));
    expect(camera.isOff()).toBe(true);
    await pageBecomes(() => expect(amount()).toHaveFocus());
    await user.click(await onPage(() => screen.queryByRole('button', { name: /^1 package/ })));
    await user.click(book());
    await confirmation('Consumed');
    expect(await lastBooking(server)).toMatchObject({ lines: [{ productId: 1, productBarcodeId: 11 }] });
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

  it('W04.4, Q-UX-1: a scan that is used takes the message about the one before away: the focus on its button never falls to the body', async () => {
    const { user } = await renderBooking(PAGE);
    await chooseProduct(user, 'Milk');
    await user.type(amount(), '100');
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    const message = await onPage(() => screen.queryByText(/^The scanned code 4001234567893 was not used/));
    keys.likePerson();
    await user.clear(amount());
    within(message.closest('.ui-message') as HTMLElement).getByRole('button', { name: 'Close message' }).focus();
    keys.likeScanner();
    await user.keyboard('grocman:p:2{Enter}');
    await onPage(() => screen.queryByText('Flour', { selector: 'strong' }));
    await settle();
    expect(message).not.toBeInTheDocument();
    expect(document.body).not.toHaveFocus();
  });

  it('W04.4: a code scanned again that is not used is said again: the message is drawn anew, so that it is read out', async () => {
    const { user } = await renderBooking(PAGE);
    await chooseProduct(user, 'Milk');
    await user.type(amount(), '100');
    const message = () => screen.queryByText(/^The scanned code 4001234567893 was not used/);
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    const before = await onPage(message);
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    await pageBecomes(() => expect(message()).not.toBe(before));
    expect(message()).toBeInTheDocument();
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
    await pageBecomes(() => expect(amount()).toHaveFocus());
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
    await pageBecomes(() => expect(amount()).toHaveFocus());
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

  it('Q-UX-1: after "use the available amount" Escape still reaches the dialog', async () => {
    const { user } = await renderStockForBooking();
    await user.click(screen.getByRole('button', { name: 'Consume: Milk' }));
    const dialog = await openedDialog('Consume');
    await user.type(within(dialog).getByRole('textbox', { name: 'Amount' }), '2000');
    await user.click(await onPage(() => within(dialog).queryByRole('button', { name: named('Use the available amount (1,500 ml)') })));
    await pageBecomes(() => expect(entryTexts()[2]).toContain('1,000 ml taken'));
    expect(amount()).toHaveFocus();
    await user.keyboard('{Escape}');
    expect(await onPage(() => screen.queryByRole('alertdialog'))).toBeInTheDocument();
  });

  it('W19, FM-QR-2: a scan does not replace the product the dialog was opened for, before the user asks for another one', async () => {
    const { user } = await renderStockForBooking();
    await user.click(screen.getByRole('button', { name: 'Consume: Milk' }));
    const dialog = await openedDialog('Consume');
    keys.likeScanner();
    await user.keyboard('grocman:p:2{Enter}');
    keys.likePerson();
    await said('The scanned code grocman:p:2 was not used because this booking was opened for one product.');
    expect(within(dialog).getByText('Milk', { selector: 'strong' })).toBeInTheDocument();
    expect(await chooseAnother(user)).toHaveFocus();
    keys.likeScanner();
    await user.keyboard('grocman:p:2{Enter}');
    await onPage(() => within(dialog).queryByText('Flour', { selector: 'strong' }));
  });

  it('W19.1: what was known of the entry handed over says nothing about another product', async () => {
    const { user } = await renderStockForBooking({ arrange: (_state, server) => {
      const answer = server.handlerFor('GET', ENTRIES);
      server.on('GET', ENTRIES, (request) => (new URL(request.url).searchParams.get('productId') === '2'
        ? problem(500, 'INTERNAL_ERROR') : answer(request)));
    } });
    await user.click(screen.getByRole('button', { name: 'Entries of Milk' }));
    await user.click(screen.getByRole('button', { name: named('Consume: Milk, 1,000 ml, Fridge, purchased 12/14/2026, ALDI, due 12/20/2026') }));
    await openedDialog('Consume');
    await user.type(await chooseAnother(user), 'Flour{Enter}');
    await said('The stock entries could not be loaded.');
    await pageBecomes(() => expect(entryTexts()).toHaveLength(2)); // the suggestion and the entry the server would take
    expect(entryTexts().join()).not.toContain('ml');
    expect(screen.queryByRole('button', { name: named('Everything (1,000 ml)') })).toBeNull();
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

