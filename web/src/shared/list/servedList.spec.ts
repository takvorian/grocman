import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { FEATURES } from '@/app/features/registry';
import { renderApp, type AppOptions } from '@/test/app';
import { demoFeature } from '@/test/demo/demoFeature';
import { DEMO_EXPORT_PATH, DEMO_PATH, demoItem, installDemoServer, type DemoItem } from '@/test/demo/demoServer';
import { catchDownloads } from '@/test/downloads';
import { appeared, onPage, pageBecomes } from '@/test/events';
import { problemResponse, testUser } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import { expectBusyWithFocus, expectReady, holdAnswers, lastQuery } from '@/test/pageActions';
import { SEARCH_DELAY_MS } from './useListView';
import { flushViewSaves } from './viewMemory';

/** W21: what a list leaves to its server (file of the export, rows below a row, search for a record) and presets. */
const VIEW = 'demo.served';

async function renderServed(path = '/demo/served', options: AppOptions = {}, items: DemoItem[] = [
  demoItem(1, { lines: [{ amount: 7 }, { amount: 8 }] }), demoItem(2, { lines: [] }), demoItem(3), demoItem(4), demoItem(5)]) {
  const app = await renderApp(path, {
    user: testUser(), features: [...FEATURES, demoFeature], ...options,
    before: (server) => {
      installDemoServer(server, items);
      options.before?.(server);
    },
  });
  await appeared('tbody th');
  return { ...app, items, user: userEvent.setup({ delay: null }) };
}

const names = (): string[] => screen.getAllByRole('rowheader').map((head) => head.textContent.trim());
const unfold = (name: string) => screen.getByRole('button', { name: `Entries of ${name}` });
const field = () => screen.getByRole('combobox', { name: 'Name' });
const hits = () => screen.getByRole('listbox', { name: 'Found' });
const itemPath = (id: number): string => `${DEMO_PATH}/${id}`;

describe('rows read when a row unfolds (W21.3)', () => {
  it('W21.3: they are read once per unfolding; the button keeps the focus and says its state', async () => {
    const held = holdAnswers('GET', itemPath(1));
    const { user, server } = await renderServed(undefined, { before: held.before });
    expect(screen.queryByRole('button', { name: 'Entries of Item 02' })).toBeNull(); // nothing below it
    expect(server.requestsTo('GET', itemPath(1))).toHaveLength(0);
    unfold('Item 01').focus();
    await user.keyboard('{Enter}');
    expect(await screen.findByText('Loading entries')).toHaveAttribute('role', 'status');
    expect(names()).toEqual(['Item 01', 'Item 02', 'Item 03', 'Item 04', 'Item 05']);
    held.open();
    await pageBecomes(() => expect(names().slice(0, 4)).toEqual(['Item 01', 'Item 01 no. 1', 'Item 01 no. 2', 'Item 02']));
    expect(unfold('Item 01')).toHaveFocus();
    expect(unfold('Item 01')).toHaveAttribute('aria-expanded', 'true');
    expect(screen.queryByText('Loading entries')).toBeNull();
    await user.keyboard(' ');
    expect(names()).toHaveLength(5);
    expect(server.requestsTo('GET', itemPath(1))).toHaveLength(1);
  });

  it('W21.3: a failure is said below the row; "try again" reads them', async () => {
    let fails = true;
    const { user } = await renderServed(undefined, { before: (server) => {
      const answer = server.handlerFor('GET', itemPath(1));
      server.on('GET', itemPath(1), (request) => (fails ? problemResponse(500, 'INTERNAL_ERROR', 'x') : answer(request)));
    } });
    await user.click(unfold('Item 01'));
    expect(await screen.findByText('The entries could not be loaded.')).toHaveAttribute('role', 'alert');
    fails = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    await pageBecomes(() => expect(names()).toContain('Item 01 no. 2'));
    expect(document.body).not.toHaveFocus();
  });

  it('W21.3: when the list reads again, the unfolded rows are read again too, and those of rows that left are forgotten', async () => {
    const { user, items, server } = await renderServed();
    await user.click(unfold('Item 01'));
    await pageBecomes(() => expect(names()).toContain('Item 01 no. 2'));
    items[0]?.lines.push({ amount: 9 });
    await user.click(screen.getByRole('button', { name: 'Quantity' }));
    await pageBecomes(() => expect(names()).toContain('Item 01 no. 3'));
    await user.selectOptions(screen.getByRole('combobox', { name: 'Category' }), 'Dairy');
    await pageBecomes(() => expect(names()).toEqual(['Item 03']));
    const read = server.requestsTo('GET', itemPath(1)).length;
    await user.click(screen.getByRole('button', { name: 'Reset filters' }));
    await pageBecomes(() => expect(names()).toContain('Item 01 no. 3'));
    expect(server.requestsTo('GET', itemPath(1))).toHaveLength(read + 1);
  });

  it('W21.3: an answer that a later reading has overtaken changes nothing', async () => {
    let open: () => void = () => undefined;
    const gate = new Promise<void>((resolve) => { open = resolve; });
    let readings = 0;
    const { user, items } = await renderServed(undefined, { before: (server) => {
      const answer = server.handlerFor('GET', itemPath(1));
      server.on('GET', itemPath(1), async (request) => {
        const [reading, response] = [readings += 1, await answer(request)]; // as it is now, however late it arrives
        if (reading === 1) {
          await gate;
        }
        return response;
      });
    } });
    await user.click(unfold('Item 01'));
    items[0]?.lines.push({ amount: 9 });
    await user.click(screen.getByRole('button', { name: 'Quantity' }));
    await pageBecomes(() => expect(names()).toContain('Item 01 no. 3'));
    open();
    await new Promise((resolve) => { setTimeout(resolve); }); // the late answer has been read
    expect(names()).toContain('Item 01 no. 3');
  });

  it('W21.3: the list can word the button itself', async () => {
    await renderServed('/demo/served?named=1');
    expect(screen.getByRole('button', { name: 'Item 01: Amounts' })).toBeInTheDocument();
  });
});

describe('a filter by one record (W21.1)', () => {
  it('W21.1: typing finds records, says how many more there are, and the chosen one narrows the list', async () => {
    const { user, server } = await renderServed();
    await user.type(field(), 'item');
    await onPage(() => screen.queryByRole('option', { name: 'Item 03' }));
    expect(within(hits()).getAllByRole('option').map((button) => button.textContent)).toEqual(['Item 01', 'Item 02', 'Item 03']);
    expect(screen.getByText(/^2 more; enter more of the name/)).toBeInTheDocument();
    expect(field()).toHaveAttribute('aria-expanded', 'true');
    expect(field()).toHaveAttribute('aria-controls', hits().id);
    await user.keyboard('{ArrowDown}{ArrowDown}');
    expect(screen.getByRole('option', { name: 'Item 02' })).toHaveFocus();
    await user.keyboard('{ArrowUp}{ArrowUp}');
    expect(field()).toHaveFocus();
    await user.keyboard('{ArrowDown}{ArrowDown}{Enter}');
    await pageBecomes(() => expect(names()).toEqual(['Item 02']));
    expect(lastQuery(server, DEMO_PATH).id).toBe('2');
    const remove = screen.getByRole('button', { name: 'Remove filter “Item 02”' });
    await pageBecomes(() => expect(remove).toHaveFocus());
    await user.keyboard('{Enter}');
    await pageBecomes(() => expect(names()).toHaveLength(5));
    expect(field()).toHaveFocus();
    expect(field()).toHaveValue('');
  });

  it('W21.1: Enter takes the only hit, Escape closes the hits, and nothing found is said', async () => {
    const { user } = await renderServed();
    await user.type(field(), 'nothing{Enter}');
    expect(await screen.findByText('No entry found for “nothing”.')).toHaveAttribute('role', 'status');
    expect(field()).toHaveAttribute('aria-expanded', 'false'); // there is nothing to choose from
    await user.keyboard('{Escape}');
    expect(screen.queryByText(/^No entry found/)).toBeNull();
    expect(field()).toHaveFocus();
    await user.clear(field());
    await user.type(field(), '04{Enter}');
    await pageBecomes(() => expect(names()).toEqual(['Item 04']));
  });

  it('W21.1: a search that fails is said in place and can be repeated', async () => {
    let fails = true;
    const { user } = await renderServed(undefined, { before: (server) => {
      const answer = server.handlerFor('GET', DEMO_PATH);
      server.on('GET', DEMO_PATH, (request) => (fails && new URL(request.url).searchParams.has('q')
        ? problemResponse(403, 'FORBIDDEN', 'x') : answer(request)));
    } });
    await user.type(field(), '04');
    expect(await screen.findByText('The search failed.')).toHaveAttribute('role', 'alert');
    fails = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(field()).toHaveFocus();
    expect(await screen.findByRole('option', { name: 'Item 04' })).toBeInTheDocument();
    expect(field()).toHaveFocus();
  });

  it('W21.1, Q-UX-1: nothing unfolds once the user has gone on', async () => {
    const { user } = await renderServed();
    await user.type(field(), 'item');
    await user.tab();
    await new Promise((resolve) => { setTimeout(resolve, SEARCH_DELAY_MS); }); // set later than that of the search, so it ends later
    expect(screen.queryByText('Loading entries…')).toBeNull();
    expect(field()).toHaveAttribute('aria-expanded', 'false');
    expect(document.querySelector('.list-record__hits')).toBeNull();
  });

  it('W21.1: "reset filters" takes the text typed along', async () => {
    const { user } = await renderServed();
    await user.selectOptions(screen.getByRole('combobox', { name: 'Category' }), 'Dairy');
    await user.type(field(), 'nothing{Enter}');
    await screen.findByText('No entry found for “nothing”.');
    await user.click(screen.getByRole('button', { name: 'Reset filters' }));
    expect(field()).toHaveValue('');
    expect(screen.queryByText(/^No entry found/)).toBeNull();
  });

  it.each([['is named again', '2', 'Item 02'], ['is shown by its number when its name cannot be read', '3', 'No. 3']])(
    'Q-UX-2: a remembered record %s', async (_name, item, name) => {
      await renderServed(undefined, { before: (server) => {
        server.views.set(VIEW, { version: 0, content: { filters: { item } } });
        server.on('GET', itemPath(3), () => problemResponse(403, 'FORBIDDEN', 'x'));
      } });
      expect(await screen.findByRole('button', { name: `Remove filter “${name}”` })).toBeInTheDocument();
      expect(names()).toEqual([`Item 0${item}`]);
    });

  it('Q-UX-2: a remembered value that is no id is dropped', async () => {
    await renderServed(undefined, { before: (server) => {
      server.views.set(VIEW, { version: 0, content: { filters: { item: '0x3' } } });
    } });
    expect(names()).toHaveLength(5);
  });
});

describe('filters the address presets (W21.1, Q-UX-2)', () => {
  it('W21.1: a preset replaces the remembered filters for this visit and is never remembered itself', async () => {
    const { user, server } = await renderServed('/demo/served?itemId=2', { before: (fake) => {
      fake.views.set(VIEW, { version: 0, content: { filters: { category: 'Dairy' } } });
    } });
    expect(names()).toEqual(['Item 02']);
    expect(screen.getByRole('combobox', { name: 'Category' })).toHaveValue('');
    await user.selectOptions(screen.getByRole('combobox', { name: 'Category' }), 'Bakery');
    await user.click(screen.getByRole('button', { name: 'Columns' }));
    await user.click(screen.getByRole('checkbox', { name: 'Quantity' }));
    await flushViewSaves();
    expect(server.views.get(VIEW)?.content).toEqual({ sort: 'name,asc', columns: { quantity: false },
      filters: { category: 'Dairy' } });
  });
});

describe('a remembered view the server refuses (W21.1, Q-UX-2)', () => {
  it('Q-UX-2: the sort falls back to the default, the filters of the address stay', async () => {
    const { server } = await renderServed('/demo/served?itemId=2', { before: (fake) => {
      fake.views.set(VIEW, { version: 0, content: { sort: 'quantity,desc' } });
      const answer = fake.handlerFor('GET', DEMO_PATH);
      fake.on('GET', DEMO_PATH, (request) => (request.url.includes('quantity') ? problemResponse(400, 'INVALID', 'x') : answer(request)));
    } });
    expect(names()).toEqual(['Item 02']);
    expect(lastQuery(server, DEMO_PATH)).toMatchObject({ sort: 'name,asc', id: '2' });
  });
});

describe('the file of the server (W21.1)', () => {
  let downloads: ReturnType<typeof catchDownloads>;
  beforeEach(() => {
    downloads = catchDownloads();
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date('2026-12-20T10:00:00Z'));
  });
  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
  });
  const button = () => screen.getByRole('button', { name: 'Export CSV' });

  it('W21.1: is offered as it came, for the filters and the order of the list; the focus stays', async () => {
    const held = holdAnswers('GET', DEMO_EXPORT_PATH);
    const { user, server } = await renderServed(undefined, { before: held.before });
    await user.selectOptions(screen.getByRole('combobox', { name: 'Category' }), 'Fruit');
    await user.click(screen.getByRole('button', { name: 'Name' }));
    await pageBecomes(() => expect(names()).toEqual(['Item 04', 'Item 01']));
    await user.click(button());
    expect(screen.getByText('The file is being created.')).toBeInTheDocument();
    expectBusyWithFocus(button());
    held.open();
    await pageBecomes(() => expect(downloads).toHaveLength(1));
    expect(downloads[0]).toEqual({ name: 'Demo items-2026-12-20.csv', text: 'Item 04\r\nItem 01\r\n' });
    expect(lastQuery(server, DEMO_EXPORT_PATH)).toMatchObject({ category: 'Fruit', sort: 'name,desc' });
    await pageBecomes(() => expectReady(button()));
    expect(button()).toHaveFocus();
  });

  it('W21.1, Q-I18N-3: a refusal is said with the text of the server, in another language as "try again"', async () => {
    const { user, server } = await renderServed(undefined, { before: (fake) =>
      fake.on('GET', DEMO_EXPORT_PATH, () => problemResponse(422, 'TOO_LARGE', 'At most 3 rows.')) });
    await user.click(button());
    expect(await screen.findByText('At most 3 rows.')).toBeInTheDocument();
    await switchLanguage(server, user, 'Deutsch');
    await pageBecomes(() => expect(screen.queryByText('At most 3 rows.')).toBeNull());
    expect(screen.getByText(/versuchen Sie es erneut|erneut/i)).toBeInTheDocument();
    expect(downloads).toHaveLength(0);
  });

  it('W21.1: a failure is said, and cancelling leaves nothing behind', async () => {
    const held = holdAnswers('GET', DEMO_EXPORT_PATH);
    const { user, server } = await renderServed(undefined, { before: held.before });
    await user.click(button());
    await user.click(screen.getByRole('button', { name: 'Cancel export' }));
    held.open();
    await pageBecomes(() => expectReady(button()));
    expect(downloads).toHaveLength(0);
    server.on('GET', DEMO_EXPORT_PATH, () => problemResponse(500, 'INTERNAL_ERROR', 'x'));
    await user.click(button());
    expect(await screen.findByText('The export failed. Please try again.')).toBeInTheDocument();
  });
});
