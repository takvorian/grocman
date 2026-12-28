import { screen, within } from '@testing-library/vue';
import { describe, expect, it } from 'vitest';
import type { StockEntryResponse } from '@/api';
import { stockChanged } from '@/shared/booking';
import {
  chooseWithKeys, confirmation, deactivate, discardInput, openFromMenu, renderEntries, said, tabTo,
} from '@/test/booking/bookingPages';
import { entriesOf, useUp, type BookingState } from '@/test/booking/bookingServer';
import { entryPath } from '@/test/booking/entryServer';
import { onPage, pageBecomes, removed } from '@/test/events';
import type { FakeServer } from '@/test/fakeServer';
import { CONTAINER_TYPES_PATH } from '@/test/locations/locationsServer';
import { problem } from '@/test/masterData/masterDataServer';
import { sent, type User } from '@/test/pageActions';
import { simulateKeys } from '@/test/products/scannerKeys';
import { STOCK_PATH } from '@/test/stock/stockServer';

const keys = simulateKeys();
const CHEESE = 'Cheese, 300 g, Fridge, due 02/03/2027';
const dialog = () => within(screen.getByRole('dialog'));
const type = () => dialog().getByRole('combobox', { name: 'Container type' });
const tare = () => dialog().getByRole('textbox', { name: 'Tare (g)' });
const note = () => dialog().getByRole('textbox', { name: 'Note' });
const save = (user: User) => user.click(dialog().getByRole('button', { name: 'Save' }));
const entry = (state: BookingState) => entriesOf(state).find(({ id }) => id === 106) as StockEntryResponse;
const patches = (server: FakeServer) => server.requestsTo('PATCH', entryPath(106));
const inJar = (state: BookingState): void => {
  Object.assign(entry(state), { containerType: { id: 1, name: 'Clip jar 1 l' }, tareWeight: 340 });
};
const typesRead = () => onPage(() => within(type()).queryByRole('option', { name: /^Screw jar/ }));
const choose = async (user: User, id: string) => {
  await typesRead();
  await user.selectOptions(type(), id);
};

describe('container and tare (W03.7, FM-CT-2)', () => {
  it('FM-CT-2: the chosen type proposes its tare; saved without a booking: read again once, confirmed without "undo"', async () => {
    const { user, server, booking } = await renderEntries();
    const box = await openFromMenu(user, CHEESE, 'Container and tare');
    await pageBecomes(() => expect(type()).toHaveFocus());
    expect(box).toHaveTextContent('Cheese');
    await choose(user, '2');
    expect(tare()).toHaveValue('240.5');
    const reads = server.requestsTo('GET', STOCK_PATH).length;
    await save(user);
    await removed(box);
    const notice = await confirmation('Container and tare saved: Cheese');
    expect(within(notice).queryByRole('button', { name: /Undo/ })).toBeNull();
    expect(await sent(patches(server).at(-1))).toEqual({ containerTypeId: 2, tareWeight: 240.5, version: 3 });
    expect(entry(booking)).toMatchObject({ containerType: { id: 2 }, tareWeight: 240.5, version: 4 });
    expect(booking.transactions).toHaveLength(0);
    await pageBecomes(() => expect(server.requestsTo('GET', STOCK_PATH)).toHaveLength(reads + 1));
    expect(document.body).not.toHaveFocus();
  });

  it('FM-CT-2: an own tare is kept when the type changes, and an emptied one is saved as none', async () => {
    const { user, server } = await renderEntries({ arrange: inJar });
    await openFromMenu(user, CHEESE, 'Container and tare');
    expect(tare()).toHaveValue('340');
    await choose(user, '3');
    expect(tare()).toHaveValue('1188');
    await user.selectOptions(type(), '1');
    expect(tare()).toHaveValue('340'); // what the entry has, not what the type says
    await user.clear(tare());
    await user.type(tare(), '333');
    await user.selectOptions(type(), '3');
    expect(tare()).toHaveValue('333');
    await user.clear(tare());
    await save(user);
    await confirmation('Container and tare saved: Cheese');
    expect(await sent(patches(server).at(-1))).toEqual({ containerTypeId: 3, tareWeight: null, version: 3 });
  });

  it('FM-CT-1: the entry can be taken out of its container; the type it has may be inactive', async () => {
    const { user, server, booking } = await renderEntries({ arrange: (state) => {
      Object.assign(entry(state), { containerType: { id: 4, name: 'Box' }, tareWeight: 61 });
    } });
    await openFromMenu(user, CHEESE, 'Container and tare');
    await typesRead();
    expect(type()).toHaveDisplayValue('Box (inactive)');
    await user.selectOptions(type(), '');
    await user.clear(tare());
    await save(user);
    await confirmation('Container and tare saved: Cheese');
    expect(await sent(patches(server).at(-1))).toEqual({ containerTypeId: null, tareWeight: null, version: 3 });
    expect(entry(booking)).not.toHaveProperty('containerType');
  });

  it('FM-CT-1: a type deactivated meanwhile is refused at its field; the types are read again and show it', async () => {
    const { user, server, booking } = await renderEntries();
    await openFromMenu(user, CHEESE, 'Container and tare');
    await choose(user, '2');
    deactivate(server, CONTAINER_TYPES_PATH, 2);
    await save(user);
    await pageBecomes(() => expect(type()).toBeInvalid());
    expect(type()).toHaveFocus();
    await pageBecomes(() => expect(type()).toHaveDisplayValue('Screw jar (inactive)'));
    expect(entry(booking)).not.toHaveProperty('containerType');
  });

  it('FM-CT-2, D59: "Reload" shows the container and the tare somebody else has set, not that of the type, whatever is read later', async () => {
    const { user, server, booking } = await renderEntries();
    await openFromMenu(user, CHEESE, 'Container and tare');
    await typesRead();
    await user.type(tare(), '5');
    Object.assign(entry(booking), { containerType: { id: 2, name: 'Screw jar' }, tareWeight: 480, version: 4 });
    const answer = server.handlerFor('GET', entryPath(106));
    let isReloading = false;
    server.on('GET', entryPath(106), (request) => {
      const isDown = !isReloading; // only the dialog itself gets an answer
      isReloading = false;
      return isDown ? problem(503, 'UNAVAILABLE') : answer(request);
    });
    await save(user);
    const reload = await onPage(() => dialog().queryByRole('button', { name: 'Reload' }));
    expect(entry(booking).tareWeight).toBe(480);
    await said('The current state of the stock entry could not be loaded.');
    isReloading = true;
    await user.click(reload);
    await pageBecomes(() => expect(type()).toHaveDisplayValue('Screw jar'));
    await pageBecomes(() => expect(dialog().queryByRole('button', { name: 'Reload' })).toBeNull());
    expect(tare()).toHaveValue('480');
    await user.clear(tare());
    await user.type(tare(), '481');
    await save(user);
    await confirmation('Container and tare saved: Cheese');
    expect(await sent(patches(server).at(-1))).toEqual({ containerTypeId: 2, tareWeight: 481, version: 4 });
  });

  it('FM-CT-1, D59: a type that is inactive by now and that somebody else has given the entry is no obstacle after "Reload"', async () => {
    const { user, server, booking } = await renderEntries();
    await openFromMenu(user, CHEESE, 'Container and tare');
    await typesRead();
    await user.type(tare(), '5');
    Object.assign(entry(booking), { containerType: { id: 4, name: 'Box' }, tareWeight: 61, version: 4 });
    await save(user);
    const reload = await onPage(() => dialog().queryByRole('button', { name: 'Reload' }));
    await user.click(reload);
    await pageBecomes(() => expect(type()).toHaveDisplayValue('Box (inactive)'));
    await user.clear(tare());
    await user.type(tare(), '62');
    await save(user);
    await confirmation('Container and tare saved: Cheese');
    expect(await sent(patches(server).at(-1))).toEqual({ containerTypeId: 4, tareWeight: 62, version: 4 });
  });

  it('W00.7: after a lost answer the input stays, and the same can be saved again', async () => {
    let isDown = true;
    const { user, booking } = await renderEntries({ arrange: (_state, fake) => {
      const answer = fake.handlerFor('PATCH', entryPath(106));
      fake.on('PATCH', entryPath(106), (request) => (isDown ? problem(502, 'BAD_GATEWAY') : answer(request)));
    } });
    const box = await openFromMenu(user, CHEESE, 'Container and tare');
    await choose(user, '2');
    await save(user);
    await pageBecomes(() => expect(dialog().getByRole('button', { name: 'Save' })).not.toHaveAttribute('aria-busy', 'true'));
    expect([type(), tare()].map((field) => (field as HTMLInputElement).value)).toEqual(['2', '240.5']);
    isDown = false;
    await save(user);
    await removed(box);
    expect(entry(booking)).toMatchObject({ containerType: { id: 2 }, tareWeight: 240.5 });
  });

  it('W04.4: a scan changes and saves nothing and is said', async () => {
    const { user, server } = await renderEntries();
    await openFromMenu(user, CHEESE, 'Container and tare');
    tare().focus();
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    await said('The scanned code 4001234567893 was not used.');
    expect(tare()).toHaveValue('');
    expect(patches(server)).toHaveLength(0);
  });

  it('Q-UX-1, W03.7: filled in and saved with the keyboard alone', async () => {
    const { user, server } = await renderEntries();
    const box = await openFromMenu(user, CHEESE, 'Container and tare');
    await typesRead();
    keys.likePerson();
    expect(type()).toHaveFocus();
    await chooseWithKeys(user, type, 'Screw jar');
    await tabTo(user, tare);
    await user.keyboard('250');
    await tabTo(user, () => dialog().getByRole('button', { name: 'Save' }));
    await user.keyboard('{Enter}');
    await removed(box);
    expect(await sent(patches(server).at(-1))).toMatchObject({ containerTypeId: 2 });
  });

  it('W03.7, FM-CT-2: of an entry used up meanwhile it is said that this can still be changed, as the server lets it', async () => {
    const { user, booking } = await renderEntries();
    const box = await openFromMenu(user, CHEESE, 'Container and tare');
    await choose(user, '2');
    useUp(booking, 106);
    stockChanged();
    await said('Its container and tare can still be changed, although nothing is left in it.');
    expect(box).not.toHaveTextContent(/can be changed any more/);
    await save(user);
    await confirmation('Container and tare saved: Cheese');
  });

  it('Q-UX-1: a tare that is no weight is refused before it is sent', async () => {
    const { user, server } = await renderEntries();
    await openFromMenu(user, CHEESE, 'Container and tare');
    await user.type(tare(), '-5');
    await save(user);
    expect(tare()).toBeInvalid();
    expect(tare()).toHaveFocus();
    expect(patches(server)).toHaveLength(0);
  });
});

describe('the note (W03.7)', () => {
  it('W03.7: changed and emptied; an entry somebody else has changed is not overwritten: "Reload" shows it', async () => {
    const { user, server, booking } = await renderEntries();
    const box = await openFromMenu(user, CHEESE, 'Note');
    await pageBecomes(() => expect(note()).toHaveFocus());
    await user.type(note(), 'mine');
    Object.assign(entry(booking), { note: 'theirs', version: 4 });
    await save(user);
    await user.click(await onPage(() => dialog().queryByRole('button', { name: 'Reload' })));
    await pageBecomes(() => expect(note()).toHaveValue('theirs'));
    expect(entry(booking).note).toBe('theirs');
    await user.clear(note());
    await save(user);
    await removed(box);
    await confirmation('Note saved: Cheese');
    expect(await sent(patches(server).at(-1))).toEqual({ note: null, version: 4 });
    expect(entry(booking)).not.toHaveProperty('note');
  });

  it('D59: without input the dialog follows the entry; with input it keeps its own', async () => {
    const { user, server, booking } = await renderEntries();
    await openFromMenu(user, CHEESE, 'Note');
    Object.assign(entry(booking), { note: 'theirs', version: 4 });
    stockChanged();
    await pageBecomes(() => expect(note()).toHaveValue('theirs'));
    await user.type(note(), '!');
    Object.assign(entry(booking), { note: 'again', version: 5 });
    stockChanged();
    await pageBecomes(() => expect(screen.getByRole('group', { name: 'Stock entry' })).toHaveTextContent('again'));
    expect(note()).toHaveValue('theirs!');
    await save(user); // against the version it was entered against: nobody's change is overwritten
    await onPage(() => dialog().queryByRole('button', { name: 'Reload' }));
    expect(await sent(patches(server).at(-1))).toEqual({ note: 'theirs!', version: 4 });
    expect(entry(booking).note).toBe('again');
  });

  it('W03.7: a conflict says that the page is outdated: it is read again also when the user cancels', async () => {
    const { user, server, booking } = await renderEntries();
    const box = await openFromMenu(user, CHEESE, 'Note');
    await user.type(note(), 'mine');
    Object.assign(entry(booking), { note: 'theirs', version: 4 });
    const reads = server.requestsTo('GET', STOCK_PATH).length;
    await save(user);
    await onPage(() => dialog().queryByRole('button', { name: 'Reload' }));
    await pageBecomes(() => expect(server.requestsTo('GET', STOCK_PATH)).toHaveLength(reads + 1));
    expect(note()).toHaveValue('mine');
    await user.click(dialog().getByRole('button', { name: 'Cancel' }));
    await discardInput(user);
    await removed(box);
  });

  it('W03.7: of an entry used up meanwhile it is said that the note can still be changed, and it can', async () => {
    const { user, server, booking } = await renderEntries();
    const box = await openFromMenu(user, CHEESE, 'Note');
    await user.type(note(), 'mouldy');
    useUp(booking, 106);
    stockChanged();
    await said('Its note can still be changed.');
    expect(box).not.toHaveTextContent(/can be changed any more/);
    await save(user);
    await confirmation('Note saved: Cheese');
    expect(await sent(patches(server).at(-1))).toMatchObject({ note: 'mouldy' });
  });

  it('Q-UX-1, W03.7: filled in and saved with the keyboard alone', async () => {
    const { user, server } = await renderEntries();
    const box = await openFromMenu(user, CHEESE, 'Note');
    keys.likePerson();
    expect(note()).toHaveFocus();
    await user.keyboard('left shelf');
    await tabTo(user, () => dialog().getByRole('button', { name: 'Save' }));
    await user.keyboard('{Enter}');
    await removed(box);
    expect(await sent(patches(server).at(-1))).toMatchObject({ note: 'left shelf' });
  });

  it('W03.7: an entry that is gone closes the dialog, and that is said', async () => {
    const { user, server } = await renderEntries({ arrange: (_state, fake) => {
      fake.on('PATCH', entryPath(106), () => problem(404, 'NOT_FOUND'));
    } });
    const box = await openFromMenu(user, CHEESE, 'Note');
    await user.type(note(), 'x');
    const reads = server.requestsTo('GET', STOCK_PATH).length;
    await save(user);
    await removed(box);
    await said('This stock entry no longer exists.');
    await pageBecomes(() => expect(server.requestsTo('GET', STOCK_PATH)).toHaveLength(reads + 1)); // the list still showed it
    expect(document.body).not.toHaveFocus();
  });

  it('W00.7: after a lost answer the input stays, and the same can be saved again', async () => {
    let isDown = true;
    const { user, booking } = await renderEntries({ arrange: (_state, fake) => {
      const answer = fake.handlerFor('PATCH', entryPath(106));
      fake.on('PATCH', entryPath(106), (request) => (isDown ? problem(502, 'BAD_GATEWAY') : answer(request)));
    } });
    const box = await openFromMenu(user, CHEESE, 'Note');
    await user.type(note(), 'left shelf');
    await save(user);
    await pageBecomes(() => expect(dialog().getByRole('button', { name: 'Save' })).not.toHaveAttribute('aria-busy', 'true'));
    expect(note()).toHaveValue('left shelf');
    isDown = false;
    await save(user);
    await removed(box);
    expect(entry(booking).note).toBe('left shelf');
  });

  it('W04.4, W00.7: a scan changes and saves nothing and is said; Escape asks before input is given up', async () => {
    const { user, server } = await renderEntries();
    const box = await openFromMenu(user, CHEESE, 'Note');
    await pageBecomes(() => expect(note()).toHaveFocus());
    keys.likeScanner();
    await user.keyboard('4001234567893{Enter}');
    await said('The scanned code 4001234567893 was not used.');
    expect(note()).toHaveValue('');
    keys.likePerson();
    await user.keyboard('x{Escape}');
    await discardInput(user);
    await removed(box);
    expect(patches(server)).toHaveLength(0);
  });
});
