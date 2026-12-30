import { screen, waitFor } from '@testing-library/vue';
import { describe, expect, it } from 'vitest';
import type { InitialStockPreviewResponse, ProductPreviewResponse } from '@/api';
import { stockChanged, useStockRevision } from '@/shared/booking';
import { settle } from '@/test/app';
import { onPage, pageBecomes, pageHas, routeIs } from '@/test/events';
import { jsonResponse, type FakeServer } from '@/test/fakeServer';
import { problem } from '@/test/masterData/masterDataServer';
import { nextUser, signOut } from '@/test/notifications/notificationPages';
import { plain, replace } from '@/test/pageActions';
import { created, name, open, pageShows } from '@/test/products/creationPage';
import { STOCK_TRANSACTIONS_PATH } from '@/test/products/initialStock';
import { button, check, choice, optionsOf, text } from '@/test/products/productPages';
import { PRODUCTS_PATH } from '@/test/products/productsServer';
import {
  add, amount, answered, bodyOf, BOOKED, booker, BOOKER, dateOf, entry, inEntry, PREVIEW_PATH, save,
} from '@/test/products/stockCreation';
import { CONFIRMATION_TIMEOUT_MS } from './stockOfCreation';

/** W05.4, D66, D74: what was on the page before the press is what is booked, and what became of a creation is never guessed. */
const NOTHING = 'This time nothing was saved';
const UNCHECKED = `${NOTHING}: whether the proposals for the initial stock fit your input could not be checked.`;
const TYPES_PATH = '/api/v1/booking-types';
const shown = () => plain(document.body.textContent);
const previews = (server: FakeServer) => server.requestsTo('POST', PREVIEW_PATH);

/** The preview, changed or held on its way. */
function changedPreview(server: FakeServer, change: (stock: InitialStockPreviewResponse) => object): void {
  const answer = server.handlerFor('POST', PREVIEW_PATH);
  server.on('POST', PREVIEW_PATH, async (request) => {
    const response = await answer(request);
    if (!response.ok) {
      return response;
    }
    const body = await response.json() as ProductPreviewResponse;
    return jsonResponse(body.initialStock === undefined ? body : { ...body, initialStock: { ...body.initialStock, ...change(body.initialStock) } });
  });
}
function gate(server: FakeServer, method: string, path: string) {
  let isHeld = false;
  const waiting: (() => void)[] = [];
  const answer = server.handlerFor(method, path);
  server.on(method, path, async (request) => {
    if (isHeld) {
      await new Promise<void>((resolve) => { waiting.push(resolve); });
    }
    return answer(request);
  });
  return { hold: () => { isHeld = true; }, open: () => { isHeld = false; waiting.splice(0).forEach((go) => go()); }, waiting };
}
/** The first creation does not arrive until `arrive`; its answer is lost. */
function late(server: FakeServer) {
  const post = server.handlerFor('POST', PRODUCTS_PATH);
  let first: Request | undefined;
  server.on('POST', PRODUCTS_PATH, (request) => {
    if (first === undefined) {
      first = request.clone();
      throw new TypeError('no connection');
    }
    return post(request);
  });
  return { arrive: async () => expect((await post(first as Request)).status).toBe(201) };
}

describe('what holds up the preview is what holds up the creation (W05.4, D66)', () => {
  it('W05.4, D35: a day field that "never expires" has taken off the page holds up neither', async () => {
    const { user, server } = await open(booker());
    await user.type(name(), 'Barley');
    await user.click(button('Show all fields'));
    await add(user, 1, '500');
    await user.type(text('Days after opening'), '99999');
    await pageShows('are complete: Days after opening.');
    await user.click(check('Never expires'));
    await answered();
    expect(shown()).not.toContain('are proposed as soon as');
    await save(user);
    await pageShows(BOOKED);
    expect(await bodyOf(server)).not.toHaveProperty('dueDaysAfterOpen');
  });

  it('W05.4: a text that is too long is named, and the server is not asked while it is', async () => {
    const { user, server } = await open(booker());
    await user.type(name(), 'Barley');
    await user.click(text('Description'));
    await user.paste('x'.repeat(2001));
    await add(user, 1, '500');
    await pageShows('are proposed as soon as these entries of the product are complete: Description.');
    await settle();
    expect(previews(server)).toEqual([]);
    await replace(user, text('Description'), 'Pearled');
    await answered();
  });

  it('D66: the server is asked with the very product that would be created', async () => {
    const { user, server } = await open(booker());
    await user.type(name(), 'Barley');
    await user.type(text('Description'), 'Pearled');
    await add(user, 1, '500');
    await save(user);
    await pageShows(BOOKED);
    const asked = await (previews(server).at(-1) as Request).clone().json() as object;
    const { initialStock, initialStockBooking } = await bodyOf(server);
    expect({ ...asked, initialStock, initialStockBooking }).toEqual(await bodyOf(server));
  });

  it('D66: where nothing could be asked at all, a press says so once and saves nothing', async () => {
    const { user, server } = await open(booker());
    await user.type(name(), 'Barley');
    await user.click(button('Show all fields'));
    await add(user, 1, '500');
    await answered();
    await user.click(check('Active')); // takes no stock: there is no preview
    await user.click(button('Save & next'));
    await pageShows(UNCHECKED);
    expect(created(server)).toEqual([]);
  });
});

describe('a creation that arrives late (W05.5, D74)', () => {
  it('W05.5, D74: after a press that was stopped meanwhile: its own product is found before a taken name is spoken of', async () => {
    let request = { arrive: (): Promise<void> => Promise.resolve() };
    const { user, server, state } = await open(booker({ before: (fake) => { request = late(fake); } }));
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await save(user);
    await pageShows('The server cannot be reached.');
    await user.click(inEntry(1, 'Already opened', 'checkbox'));
    await user.click(button('Save & next'));
    await pageShows(NOTHING);
    await request.arrive();
    stockChanged(); // the preview is refused now, which is not said: the product may be its own
    await settle();
    expect(shown()).not.toContain('is already used');
    await user.click(button('Save & next'));
    await pageShows('“Barley” has already been created by your earlier attempt to save.');
    await pageShows('The initial stock sent with it has been booked.');
    expect(shown()).not.toContain('is already used');
    expect(state.initialBookings).toHaveLength(1);
    const asked = previews(server).length;
    stockChanged();
    await settle();
    expect(previews(server), 'nothing more is asked about a product that is there').toHaveLength(asked);
  });

  it('W05.5, D74: a press the preview refuses because of the name finds its own product, too', async () => {
    let request = { arrive: (): Promise<void> => Promise.resolve() };
    const { user, server } = await open(booker({ before: (fake) => { request = late(fake); } }));
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await save(user);
    await pageShows('The server cannot be reached.');
    await user.click(inEntry(1, 'Already opened', 'checkbox'));
    await user.click(button('Save & next'));
    await pageShows(NOTHING);
    await request.arrive();
    await user.type(amount(1), '0');
    await user.click(button('Save & next')); // the preview has not answered to this input yet
    await pageShows('“Barley” has already been created by your earlier attempt to save.');
    const asked = previews(server).length;
    stockChanged();
    await settle();
    expect(previews(server), 'nothing more is asked about a product that is there').toHaveLength(asked);
    expect(shown()).not.toContain('is already used');
    expect(created(server)).toHaveLength(1);
  });

  it('W05.5, D74: without stock as well: the refusal of the creation itself is looked into', async () => {
    let request = { arrive: (): Promise<void> => Promise.resolve() };
    const { user } = await open({ before: (fake) => {
      request = late(fake);
      const post = fake.handlerFor('POST', PRODUCTS_PATH);
      let count = 0;
      fake.on('POST', PRODUCTS_PATH, async (sent) => {
        count += 1;
        await (count === 2 ? request.arrive() : undefined); // just before the second one, after the page has looked
        return post(sent);
      });
    } });
    await user.type(name(), 'Barley');
    await user.click(button('Save & next'));
    await pageShows('The server cannot be reached.');
    await user.type(text('Description'), 'Pearled');
    await user.click(button('Save & next'));
    await pageShows('“Barley” has already been created by your earlier attempt to save.');
    expect(shown()).not.toContain('is already used');
  });

  it.each<[string, boolean]>([['with stock', true], ['without stock', false]])(
    'W05.5, D74: a refusal in between says nothing about the lost request, which arrives after it: %s', async (_what, hasStock) => {
    let request = { arrive: (): Promise<void> => Promise.resolve() };
    const { user, server } = await open(booker({ before: (fake) => {
      request = late(fake);
      const post = fake.handlerFor('POST', PRODUCTS_PATH);
      let count = 0;
      fake.on('POST', PRODUCTS_PATH, (sent) => ((count += 1) === 2 ? problem(400, 'VALIDATION_FAILED') : post(sent)));
    } }));
    const press = async () => {
      await (hasStock ? answered() : settle());
      await user.click(button('Save & next'));
    };
    await user.type(name(), 'Barley');
    await (hasStock ? add(user, 1, '500') : undefined);
    await press();
    await pageShows('The server cannot be reached.');
    await user.type(text('Description'), 'Pearled');
    await press();
    await pageBecomes(() => expect(created(server)).toHaveLength(2));
    await pageBecomes(() => expect(button('Save & next')).not.toHaveAttribute('aria-busy'));
    await request.arrive();
    await user.click(button('Save & next'));
    await pageShows('“Barley” has already been created by your earlier attempt to save.');
    expect(shown()).not.toContain('is already used');
  });

  it('W05.5, D45: once its own product was found, nothing more is asked about it', async () => {
    let request = { arrive: (): Promise<void> => Promise.resolve() };
    const { user, server } = await open(booker({ before: (fake) => { request = late(fake); } }));
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await save(user);
    await pageShows('The server cannot be reached.');
    await user.type(text('Description'), 'Pearled');
    await answered();
    await request.arrive();
    await user.click(button('Save & next')); // finds it before anything is sent
    await pageShows('“Barley” has already been created by your earlier attempt to save.');
    expect(created(server)).toHaveLength(1);
    const asked = previews(server).length;
    stockChanged();
    await settle();
    expect(previews(server)).toHaveLength(asked);
    expect(shown()).not.toContain('is already used');
  });

  it('D66, W05.5: while a press would only repeat the lost creation, proposals that arrive change nothing', async () => {
    let days = '2027-01-01';
    const { user, server } = await open(booker({ before: (fake) => {
      late(fake);
      changedPreview(fake, ({ lines }) => ({ lines: lines.map((line) => ({ ...line, dueDate: days })) }));
    } }));
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await save(user);
    await pageShows('The server cannot be reached.');
    days = '2027-02-02';
    const asked = previews(server).length;
    await user.type(name(), ' '); // the same request all the same
    stockChanged();
    await pageBecomes(() => expect(previews(server).length).toBeGreaterThan(asked));
    await answered();
    await settle();
    expect(dateOf(1, 'Due date')).toHaveValue('2027-01-01');
  });
});

describe('the key of the first stock on the page (FM-K, D66)', () => {
  it('FM-K, D66: with keys that cannot be read, that of the preview is shown and booked', async () => {
    const { user, server, state } = await open(booker({ before: (fake) => fake.on('GET', TYPES_PATH, () => problem(503, 'INTERNAL_ERROR')) }));
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await pageHas(() => screen.queryByRole('combobox', { name: 'Key' }) ?? undefined);
    await pageBecomes(() => expect(choice('Key')).toHaveDisplayValue('Initial stock'));
    await save(user);
    await pageShows(BOOKED);
    expect((await bodyOf(server)).initialStockBooking?.keyId).toBe(44);
    expect(state.initialBookings).toMatchObject([{ key: 'Initial stock' }]);
  });

  it('W05.4, FM-P-6, FM-K, D66: with neither the keys nor the preview, the page says that the server chooses the key before that is booked', async () => {
    const down = (fake: FakeServer): void => {
      fake.on('GET', TYPES_PATH, () => problem(503, 'INTERNAL_ERROR'));
      fake.on('POST', PREVIEW_PATH, () => problem(503, 'INTERNAL_ERROR'));
    };
    const { user, server, state } = await open(booker({ before: down }));
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await user.selectOptions(inEntry(1, 'Unit', 'combobox'), 'Gram (g)');
    await user.selectOptions(inEntry(1, 'Location', 'combobox'), 'Pantry');
    await user.click(button('Save & next'));
    await pageShows(UNCHECKED);
    expect(created(server)).toEqual([]);
    expect(choice('Key')).toHaveDisplayValue('The key meant for the initial stock, if there is one (by itself)');
    expect(choice('Key')).toHaveAccessibleDescription('The name of this key could not be read. The server chooses it when it books.');
    expect(choice('Key')).not.toBeRequired();
    await user.click(button('Save & next'));
    await pageShows(BOOKED);
    expect((await bodyOf(server)).initialStockBooking).not.toHaveProperty('keyId');
    expect(state.initialBookings).toMatchObject([{ key: 'Initial stock' }]);
  });

  it('FM-K, D66: another key than the page shows stops the press once, and is named', async () => {
    let isOther = false;
    const { user, server } = await open(booker({ before: (fake) =>
      changedPreview(fake, () => (isOther ? { key: { id: 41, name: 'Count correction' } } : {})) }));
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await answered();
    isOther = true;
    await user.type(amount(1), '0');
    await user.click(button('Save & next'));
    await pageShows('Changed: Key.');
    await pageBecomes(() => expect(choice('Key')).toHaveDisplayValue('Count correction'));
    expect(created(server)).toEqual([]);
    await save(user);
    await pageShows(BOOKED);
    expect((await bodyOf(server)).initialStockBooking?.keyId).toBe(41);
  });

  it('FM-K: a key deactivated meanwhile is refused at its field, the keys are read again, and the input stays', async () => {
    const { user, server, state } = await open(booker());
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await pageHas(() => optionsOf('Key').includes('Count correction') || undefined);
    await user.selectOptions(choice('Key'), 'Count correction');
    await answered();
    const reads = server.requestsTo('GET', TYPES_PATH).length;
    Object.assign(state.keys.keys.find(({ id }) => id === 41) ?? {}, { active: false });
    await save(user);
    await pageBecomes(() => expect(server.requestsTo('GET', TYPES_PATH)).toHaveLength(reads + 1));
    await waitFor(() => expect(choice('Key')).toBeInvalid());
    await settle();
    expect(optionsOf('Key')).not.toContain('Count correction');
    expect((choice('Key') as HTMLSelectElement).selectedIndex, 'no other key takes its place by itself').toBe(-1);
    expect(amount(1)).toHaveValue('500');
    await user.selectOptions(choice('Key'), 'Initial stock');
    await save(user);
    await pageShows(BOOKED);
  });

  it('FM-K: the key proposed, deactivated meanwhile, gives way to the reason, and another one is asked for', async () => {
    const { user, state } = await open(booker());
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await pageHas(() => optionsOf('Key').includes('Initial stock') || undefined);
    await pageBecomes(() => expect(choice('Key')).toHaveDisplayValue('Initial stock'));
    await answered();
    Object.assign(state.keys.keys.find(({ id }) => id === 44) ?? {}, { active: false });
    await save(user);
    await pageBecomes(() => expect(choice('Key')).toHaveValue(''));
    await pageBecomes(() => expect(choice('Key')).toHaveAccessibleDescription(
      expect.stringContaining('The key “Initial stock” meant for the initial stock is deactivated.')));
    expect(choice('Key')).toBeInvalid();
    expect(optionsOf('Key')).not.toContain('Initial stock');
  });
});

describe('the confirmation says nothing late (W00.8)', () => {
  const REVERSER = [...BOOKER, 'STOCK_REVERSE'] as const;
  const ONE = new RegExp(`^${STOCK_TRANSACTIONS_PATH}/(\\d+)$`);

  it('W00.8: a booking that cannot be read is confirmed with the name of the product, and can be undone', async () => {
    const { user, state } = await open(booker({ permissions: [...REVERSER], before: (fake) =>
      fake.on('GET', ONE, () => problem(503, 'INTERNAL_ERROR')) }));
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await save(user);
    await pageShows(`${BOOKED}Barley`);
    await user.click(await pageHas(() => screen.queryByRole('button', { name: /^Undo/ }) ?? undefined));
    await pageBecomes(() => expect(state.initialBookings.map(({ type }) => type)).toEqual(['INVENTORY', 'REVERSAL']));
  });

  it('W00.8: a slow reading delays neither the pages that show stock nor, for long, the confirmation', async () => {
    const { user } = await open(booker({ permissions: [...REVERSER], before: (fake) => fake.on('GET', ONE, () => new Promise(() => undefined)) }));
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    const before = useStockRevision().value;
    await save(user);
    await pageBecomes(() => expect(useStockRevision().value).toBe(before + 1));
    expect(shown()).not.toContain(BOOKED);
    await pageShows(`${BOOKED}Barley`);
    expect(await pageHas(() => screen.queryByRole('button', { name: /^Undo/ }) ?? undefined)).toBeInTheDocument();
    expect(useStockRevision().value).toBe(before + 1);
  }, CONFIRMATION_TIMEOUT_MS + 30_000);

  it('W00.8, Q-SEC-7: it is not shown to the next user', async () => {
    let answer = (): void => undefined;
    const app = await open(booker({ before: (fake) => {
      const one = fake.handlerFor('GET', `${STOCK_TRANSACTIONS_PATH}/1`);
      fake.on('GET', ONE, async (request) => {
        await new Promise<void>((resolve) => { answer = resolve; });
        return one(request);
      });
    } }));
    await app.user.type(name(), 'Barley');
    await add(app.user, 1, '500');
    await save(app.user);
    await pageBecomes(() => expect(app.server.requests.some(({ url }) => ONE.test(new URL(url).pathname))).toBe(true));
    await signOut(app.user);
    await routeIs(app.router, (route) => expect(route.name).toBe('login'));
    await onPage(() => screen.queryByLabelText('User name'));
    await nextUser(app, '/products');
    answer();
    await settle();
    expect(shown()).not.toContain(BOOKED);
  });
});

describe('proposals and their entries (W05.4, D66)', () => {
  it('W05.4: an answer belongs to its entry, also when one before it was removed meanwhile', async () => {
    let previewed: ReturnType<typeof gate> | undefined;
    const { user } = await open(booker({ before: (fake) => {
      changedPreview(fake, ({ lines }) => ({ lines: lines.map((line) => ({ ...line, dueDate: line.amount === 500 ? '2027-05-05' : '2027-07-07' })) }));
      previewed = gate(fake, 'POST', PREVIEW_PATH);
    } }));
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await add(user, 2, '700');
    await answered();
    previewed?.hold();
    await user.click(button('Remove stock entry 1'));
    await settle();
    expect(dateOf(1, 'Due date')).toHaveValue('2027-07-07');
    expect(entry(1).queryByText(/500 g/)).toBeNull();
    previewed?.open();
    await answered();
    expect(entry(1).getByText(/700 g/)).toBeInTheDocument();
    expect(dateOf(1, 'Due date')).toHaveValue('2027-07-07');
  });

  it('W05.4, FM-L-3: what an answer says of an entry stays with it while the next one is awaited', async () => {
    let previewed: ReturnType<typeof gate> | undefined;
    const { user } = await open(booker({ before: (fake) => { previewed = gate(fake, 'POST', PREVIEW_PATH); } }));
    await user.type(name(), 'Barley');
    await user.click(button('Show all fields'));
    if ((check('Can be frozen') as HTMLInputElement).checked) {
      await user.click(check('Can be frozen'));
    }
    await add(user, 1, '500');
    await add(user, 2, '700');
    await user.selectOptions(inEntry(2, 'Location', 'combobox'), 'Freezer');
    await pageBecomes(() => expect(inEntry(2, 'Freeze it anyway', 'checkbox')).toBeInTheDocument());
    previewed?.hold();
    await user.click(button('Remove stock entry 1'));
    await settle();
    expect(inEntry(1, 'Freeze it anyway', 'checkbox')).toBeInTheDocument();
    previewed?.open();
  });

  it('D66: that an entry counts as frozen today must have been on the page', async () => {
    const { user, server } = await open(booker());
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await answered();
    await user.selectOptions(inEntry(1, 'Location', 'combobox'), 'Freezer');
    await user.click(button('Save & next'));
    await pageShows(NOTHING);
    expect(entry(1).getByText(/^Frozen on /)).toBeInTheDocument();
    expect(created(server)).toEqual([]);
  });

  it('D66, FM-L-3: a press that asks for the confirmation of the freezer names it, before the server refuses', async () => {
    const { user, server } = await open(booker());
    await user.type(name(), 'Barley');
    await user.click(button('Show all fields'));
    if ((check('Can be frozen') as HTMLInputElement).checked) {
      await user.click(check('Can be frozen'));
    }
    await add(user, 1, '1');
    await answered();
    await user.selectOptions(inEntry(1, 'Location', 'combobox'), 'Freezer');
    await user.click(button('Save & next')); // before the page knew it
    await pageShows('Changed: Freeze it anyway');
    expect(created(server)).toEqual([]);
  });

  it('FM-BK-7: once the due date was emptied, no "chill from" is proposed any more', async () => {
    const { user } = await open(booker({ before: (fake) => changedPreview(fake, ({ lines }) => ({
      lines: lines.map((line) => ({ ...line, dueDate: '2027-05-05', chillFrom: '2027-05-01' })) })) }));
    await user.type(name(), 'Barley');
    await add(user, 1, '500');
    await answered();
    expect(dateOf(1, 'Chill from')).toHaveValue('2027-05-01');
    await user.clear(dateOf(1, 'Due date'));
    await pageBecomes(() => expect(dateOf(1, 'Chill from')).toHaveValue(''));
    await replace(user, amount(1), '600');
    await answered();
    expect(dateOf(1, 'Chill from')).toHaveValue('');
  });
});
