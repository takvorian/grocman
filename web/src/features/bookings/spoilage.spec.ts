import { screen, within } from '@testing-library/vue';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  chooseAnother, chooseProduct, confirmation, entryRadios, entryTexts, openedDialog, renderBooking, renderStockForBooking,
} from '@/test/booking/bookingPages';
import { bookingsTo, ENTRIES, loseAnswers, SPOILAGES } from '@/test/booking/bookingServer';
import { onPage, pageBecomes, removed } from '@/test/events';
import { problem } from '@/test/masterData/masterDataServer';
import { holdAnswers, plain, sent, type User } from '@/test/pageActions';
import { simulateKeys } from '@/test/products/scannerKeys';
import { named } from '@/test/stock/stockPages';

const PAGE = '/bookings/spoilage';
const keys = simulateKeys();
const press = (user: User, name: string) => user.click(screen.getByRole('button', { name: named(name) }));
const said = (text: string) => onPage(() => screen.queryByText((_, element) => element !== null
  && element.children.length === 0 && plain(element.textContent).includes(text)));
const reason = () => screen.getByRole('combobox', { name: 'Reason' });

/** It goes on: Vue takes an event for older than a handler added within the same millisecond. */
beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], shouldAdvanceTime: true, now: new Date('2026-12-26T12:00:00Z') });
});
afterEach(() => {
  vi.useRealTimers();
});

describe('spoilage (W19.3, FM-BK-9)', () => {
  it('W19.3, W00.2: a whole entry with its reason: amount and unit are not sent, the value is that of the server', async () => {
    const { user, server } = await renderBooking(PAGE);
    expect(screen.getByRole('heading', { level: 1, name: 'Spoilage' })).toBeInTheDocument();
    await chooseProduct(user, 'Milk');
    expect(screen.getByRole('checkbox', { name: 'The whole entry' })).toBeChecked();
    expect(screen.queryByRole('textbox', { name: 'Amount' })).toBeNull();
    await user.click(entryRadios()[0] as HTMLElement);
    await said('Value: €1.19');
    await user.selectOptions(reason(), 'Mould');
    await press(user, 'Book spoilage');
    await confirmation('Booked as spoiled: 1,000 ml Milk');
    const [request, ...others] = bookingsTo(server, SPOILAGES);
    expect(others).toEqual([]);
    expect(await sent(request)).toEqual({ keyId: 95, lines: [{ stockEntryId: 101 }] });
    expect(screen.getByRole('searchbox')).toHaveFocus();
  });

  it('FM-BK-4, W19.3: without entry and reason nothing is sent; both fields say why', async () => {
    const { user, server } = await renderBooking(PAGE);
    await chooseProduct(user, 'Milk');
    await press(user, 'Book spoilage');
    expect(screen.getByRole('radiogroup', { name: 'Stock entry' })).toHaveAttribute('aria-invalid', 'true');
    expect(entryRadios()[0]).toHaveFocus();
    expect(reason()).toHaveAccessibleDescription(/this booking needs one/);
    expect(bookingsTo(server, SPOILAGES)).toHaveLength(0);
  });

  it('W19.3: the only entry is chosen already; a part of it with its unit', async () => {
    const { user, server } = await renderBooking(PAGE);
    await chooseProduct(user, 'Stew');
    await pageBecomes(() => expect(entryRadios()[0]).toBeChecked());
    await user.click(screen.getByRole('checkbox', { name: 'The whole entry' }));
    await user.type(screen.getByRole('textbox', { name: 'Amount' }), '1');
    await said('Value: €2.25');
    expect(entryTexts()[0]).toContain('1 pcs taken, 1 pcs stays');
    await user.selectOptions(reason(), 'Expired');
    await press(user, 'Book spoilage');
    await confirmation('Booked as spoiled: 1 pcs Stew');
    expect(await sent(bookingsTo(server, SPOILAGES)[0])).toEqual({ keyId: 96, lines: [{ stockEntryId: 107, amount: 1, unit: '5' }] });
  });

  it('W19.3: an amount typed before the whole entry was chosen again is not sent', async () => {
    const { user, server } = await renderBooking(PAGE);
    await chooseProduct(user, 'Milk');
    await user.click(entryRadios()[0] as HTMLElement);
    await user.click(screen.getByRole('checkbox', { name: 'The whole entry' }));
    await user.type(screen.getByRole('textbox', { name: 'Amount' }), '5');
    await user.click(screen.getByRole('checkbox', { name: 'The whole entry' }));
    await user.selectOptions(reason(), 'Mould');
    await press(user, 'Book spoilage');
    await confirmation('Booked as spoiled: 1,000 ml Milk');
    expect(await sent(bookingsTo(server, SPOILAGES)[0])).toEqual({ keyId: 95, lines: [{ stockEntryId: 101 }] });
  });

  it('W19.3: choosing an entry asks for its preview once', async () => {
    const { user, server } = await renderBooking(PAGE);
    await chooseProduct(user, 'Milk');
    await user.click(entryRadios()[0] as HTMLElement);
    await said('Value: €1.19');
    await user.click(entryRadios()[1] as HTMLElement);
    await said('Value: €0.60');
    expect(server.requestsTo('POST', SPOILAGES)).toHaveLength(2);
  });

  it('W19.3, Q-UX-1: the entries come first; until they are there the form has the focus, never the page', async () => {
    const held = holdAnswers('GET', ENTRIES);
    const { user } = await renderBooking(PAGE, { arrange: (_state, server) => held.before(server) });
    await user.type(screen.getByRole('searchbox'), 'Milk{Enter}');
    await onPage(() => screen.queryByText('Milk', { selector: 'strong' }));
    await pageBecomes(() => expect(document.getElementById('booking-spoilage-fields')).toHaveFocus());
    expect(screen.queryByRole('button', { name: 'Book spoilage' })).toBeNull(); // there is nothing to book yet
    held.open();
    await onPage(() => screen.queryByRole('radiogroup', { name: 'Stock entry' }));
    await pageBecomes(() => expect(entryRadios()[0]).toHaveFocus());
  });

  it('Q-UX-1: a product chosen by a click leaves the focus in the form while its entries are read', async () => {
    const held = holdAnswers('GET', ENTRIES);
    const { user } = await renderBooking(PAGE, { arrange: (_state, server) => held.before(server) });
    await user.type(screen.getByRole('searchbox'), 'e{Enter}');
    await user.click(await onPage(() => screen.queryByRole('button', { name: 'Cheese' })));
    await onPage(() => screen.queryByText('Cheese', { selector: 'strong' }));
    await pageBecomes(() => expect(document.getElementById('booking-spoilage-fields')).toHaveFocus());
    held.open();
    await onPage(() => screen.queryByRole('radiogroup', { name: 'Stock entry' }));
    await pageBecomes(() => expect(entryRadios()[0]).toHaveFocus());
  });

  it('W19.3, Q-UX-1: entries that come late do not take the focus from where the user has gone', async () => {
    const held = holdAnswers('GET', ENTRIES);
    const { user } = await renderBooking(PAGE, { arrange: (_state, server) => held.before(server) });
    await user.type(screen.getByRole('searchbox'), 'Milk{Enter}');
    const other = await onPage(() => screen.queryByRole('button', { name: 'Choose another product' }));
    await pageBecomes(() => expect(document.getElementById('booking-spoilage-fields')).toHaveFocus());
    await user.tab();
    expect(other).toHaveFocus();
    held.open();
    await onPage(() => screen.queryByRole('radiogroup', { name: 'Stock entry' }));
    expect(other).toHaveFocus();
  });

  it.each([['fail', undefined], ['are still read', 'held']])(
    'W19.1, W19.3, FM-BK-9: while the entries of another product %s, that of the first one is neither offered nor booked', async (_name, way) => {
      const { user, server } = await renderStockForBooking({ arrange: (_state, fake) => {
        const answer = fake.handlerFor('GET', ENTRIES);
        fake.on('GET', ENTRIES, (request) => (new URL(request.url).searchParams.get('productId') !== '2' ? answer(request)
          : way === undefined ? problem(500, 'INTERNAL_ERROR') : new Promise<Response>(() => undefined)));
      } });
      await user.click(screen.getByRole('button', { name: 'Entries of Milk' }));
      await press(user, 'Spoiled: Milk, 1,000 ml, Fridge, purchased 12/14/2026, ALDI, due 12/20/2026');
      const dialog = await openedDialog('Spoiled');
      await user.type(await chooseAnother(user), 'Flour{Enter}');
      await onPage(() => within(dialog).queryByText('Flour', { selector: 'strong' }));
      if (way === undefined) {
        await said('The stock entries could not be loaded.');
      }
      expect(within(dialog).queryByRole('radio')).toBeNull();
      expect(within(dialog).queryByRole('button', { name: 'Book spoilage' })).toBeNull();
      expect(bookingsTo(server, SPOILAGES)).toHaveLength(0);
    });

  it('W19.3, D50: an entry without a price has no value, which is said', async () => {
    const { user } = await renderBooking(PAGE);
    await chooseProduct(user, 'Flour');
    await user.click(entryRadios()[1] as HTMLElement);
    await said('Value unknown: this stock entry has no price.');
  });

  it('D58: more than the entry has is said before booking; the available amount can be taken', async () => {
    const { user } = await renderBooking(PAGE);
    await chooseProduct(user, 'Stew');
    await pageBecomes(() => expect(entryRadios()[0]).toBeChecked());
    await user.click(screen.getByRole('checkbox', { name: 'The whole entry' }));
    await user.type(screen.getByRole('textbox', { name: 'Amount' }), '5');
    await said('Not enough in stock: 2 pcs available, 3 pcs missing.');
    await press(user, 'Use the available amount (2 pcs)');
    expect(screen.getByRole('textbox', { name: 'Amount' })).toHaveValue('2');
    await pageBecomes(() => expect(screen.queryByText(/Not enough/)).toBeNull());
  });

  it('FM-BK-6: a lost answer, then the same again: thrown away once', async () => {
    const { user, server, state } = await renderBooking(PAGE);
    loseAnswers(server, SPOILAGES);
    await chooseProduct(user, 'Stew');
    await pageBecomes(() => expect(entryRadios()[0]).toBeChecked());
    await user.selectOptions(reason(), 'Expired');
    await press(user, 'Book spoilage');
    await said('Nobody knows whether this was booked.');
    await said('Nothing of this product is in stock.');
    await press(user, 'Book spoilage');
    await confirmation('Booked as spoiled: 2 pcs Stew');
    expect(state.transactions).toHaveLength(1);
  });

  it('FM-BK-6: the same when other entries are left, so that the choice stands there without the one used up', async () => {
    const { user, server, state } = await renderBooking(PAGE);
    loseAnswers(server, SPOILAGES);
    await chooseProduct(user, 'Milk');
    await user.click(entryRadios()[1] as HTMLElement);
    await user.selectOptions(reason(), 'Expired');
    await press(user, 'Book spoilage');
    await said('Nobody knows whether this was booked.');
    await pageBecomes(() => expect(entryRadios()).toHaveLength(1));
    await user.selectOptions(reason(), '');
    await press(user, 'Book spoilage');
    await said('The server did not answer to an earlier booking of this form: nobody knows whether it was booked.');
    await user.selectOptions(reason(), 'Expired');
    await said('it is not booked twice');
    await press(user, 'Book spoilage');
    await confirmation('Booked as spoiled: 500 ml Milk');
    expect(state.transactions).toHaveLength(1);
  });

  it('W19.1: from an entry of the stock page, which is chosen; Enter and scans book nothing', async () => {
    const { user, server } = await renderStockForBooking();
    await user.click(screen.getByRole('button', { name: 'Entries of Milk' }));
    await press(user, 'Spoiled: Milk, 1,000 ml, Fridge, purchased 12/14/2026, ALDI, due 12/20/2026');
    const dialog = await openedDialog('Spoiled');
    await pageBecomes(() => expect(entryRadios()[0]).toBeChecked());
    await pageBecomes(() => expect(entryRadios()[0]).toHaveFocus());
    await user.selectOptions(await onPage(() => within(dialog).queryByRole('combobox', { name: 'Reason' })), 'Expired');
    within(dialog).getByRole('textbox', { name: 'Note' }).focus();
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    keys.likePerson();
    await said('was not used');
    expect(within(dialog).getByRole('textbox', { name: 'Note' })).toHaveValue('');
    expect(bookingsTo(server, SPOILAGES)).toHaveLength(0);
    await user.click(within(dialog).getByRole('button', { name: 'Book spoilage' }));
    await removed(dialog);
    await confirmation('Booked as spoiled: 1,000 ml Milk');
    expect(await sent(bookingsTo(server, SPOILAGES)[0])).toEqual({ keyId: 96, lines: [{ stockEntryId: 101 }] });
  });

  it('W19.3, Q-I18N: German, with the amounts and the price of the language', async () => {
    const { user } = await renderBooking(PAGE, { german: true });
    await chooseProduct(user, 'Milk');
    await user.click(entryRadios()[0] as HTMLElement);
    await said('Wert: 1,19 €');
    await user.selectOptions(screen.getByRole('combobox', { name: 'Grund' }), 'Mould');
    await press(user, 'Verderb buchen');
    await confirmation('Als Verderb gebucht: 1.000 ml Milk');
  });
});
