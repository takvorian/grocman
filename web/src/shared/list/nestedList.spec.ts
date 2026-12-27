import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { FEATURES } from '@/app/features/registry';
import { renderApp, type AppOptions } from '@/test/app';
import { onPage, pageBecomes } from '@/test/events';
import { problemResponse, testUser, type FakeServer } from '@/test/fakeServer';
import { lastQuery } from '@/test/pageActions';
import { demoFeature } from '@/test/demo/demoFeature';
import { DEMO_PATH, demoItem, installDemoServer } from '@/test/demo/demoServer';
import { readSource } from '@/test/sources';
import { flushViewSaves } from './viewMemory';

/** W03: what a list may have besides (rows that unfold, marks, buttons, arrangements), on the test-only list. */
const VIEW = 'demo.nested';

async function renderNested(path = '/demo/nested', options: AppOptions = {}) {
  const items = [demoItem(1, { lines: [{ amount: 7 }, { amount: 8 }] }), demoItem(2, { lines: [] }), demoItem(3),
    demoItem(4, { group: 'b' })];
  const app = await renderApp(path, {
    user: testUser(), features: [...FEATURES, demoFeature], ...options,
    before: (server) => {
      installDemoServer(server, items);
      options.before?.(server);
    },
  });
  await onPage(() => screen.queryByTestId('summary'));
  return { ...app, items, user: userEvent.setup({ delay: null }) };
}

const names = (): string[] => screen.getAllByRole('rowheader').map((head) => head.textContent.trim());
const mark = (name: string) => screen.getByRole('checkbox', { name });
const unfold = (name: string) => screen.getByRole('button', { name: `Entries of ${name}` });

describe('rows that unfold (W03.2)', () => {
  it('W03.2: the rows below a row unfold and fold again, with the keyboard, and the button says its state', async () => {
    const { user } = await renderNested();
    expect(names()).toEqual(['Item 01', 'Item 02', 'Item 03']);
    expect(screen.queryByRole('button', { name: 'Entries of Item 02' })).toBeNull(); // nothing below it
    const button = unfold('Item 01');
    expect(button).toHaveAttribute('aria-expanded', 'false');
    button.focus();
    await user.keyboard('{Enter}');
    expect(names()).toEqual(['Item 01', 'Item 01 no. 1', 'Item 01 no. 2', 'Item 02', 'Item 03']);
    expect(unfold('Item 01')).toHaveAttribute('aria-expanded', 'true');
    expect(unfold('Item 01')).toHaveFocus();
    await user.keyboard(' ');
    expect(names()).toEqual(['Item 01', 'Item 02', 'Item 03']);
  });

  it('W03.2: a row stays unfolded when the list reads again; the count and the pages are about the rows only', async () => {
    const { user, server } = await renderNested();
    await user.click(unfold('Item 01'));
    await user.click(screen.getByRole('button', { name: 'Quantity' }));
    await pageBecomes(() => expect(lastQuery(server, DEMO_PATH).sort).toBe('quantity,asc'));
    await pageBecomes(() => expect(names()).toContain('Item 01 no. 2'));
    expect(screen.getByText('Entries: 3')).toBeInTheDocument();
  });
});

describe('marks (W03.4, W03.8)', () => {
  it('W03.4: rows are marked one by one with the keyboard, those below a row as well, and counted', async () => {
    const { user } = await renderNested();
    expect(screen.getByRole('group', { name: 'Marked entries' })).toHaveTextContent('Marked: 0');
    expect(screen.queryByTestId('marked')).toBeNull();
    await user.click(unfold('Item 01'));
    mark('Mark Item 01 no. 2').focus();
    await user.keyboard(' ');
    await user.click(mark('Mark Item 03'));
    expect(screen.getByText('Marked: 2')).toHaveAttribute('role', 'status');
    expect(screen.getByTestId('marked')).toHaveTextContent('Item 01 no. 2; Item 03');
  });

  it('W03.8: "all" marks the page; removing the marks keeps the focus on the page', async () => {
    const { user } = await renderNested();
    await user.click(mark('Mark all entries of this page'));
    expect(screen.getByTestId('marked')).toHaveTextContent('Item 01; Item 02; Item 03');
    await user.click(screen.getByRole('button', { name: 'Remove marks' }));
    expect(screen.getByText('Marked: 0')).toBeInTheDocument();
    expect(mark('Mark all entries of this page')).not.toBeChecked();
    expect(screen.getByRole('group', { name: 'Marked entries' })).toHaveFocus();
  });

  it('W03.4: without marking there is no check box, and the first column still names the row', async () => {
    await renderNested('/demo/nested?marks=off');
    expect(within(screen.getByRole('table')).queryByRole('checkbox')).toBeNull();
    expect(screen.queryByRole('group', { name: 'Marked entries' })).toBeNull();
    expect(names()).toEqual(['Item 01', 'Item 02', 'Item 03']);
  });
});

describe('buttons, arrangements and filters (W03)', () => {
  it('W03.3, W00.9: a button of a row names its action and the row, and shows the action beside it', async () => {
    const { user } = await renderNested();
    const button = screen.getByRole('button', { name: 'Edit item: Item 02' });
    button.focus();
    await pageBecomes(() => expect(document.querySelector('.ui-tooltip')).toHaveTextContent('Edit item'));
    await user.click(button);
    expect(screen.getByTestId('pressed')).toHaveTextContent('Item 02');
  });

  it('W03.2: the arrangement is asked of the server, remembered and comes back with the next visit', async () => {
    const { user, server } = await renderNested();
    expect(lastQuery(server, DEMO_PATH).group).toBe('a');
    await user.click(screen.getByRole('radio', { name: 'Other store' }));
    await pageBecomes(() => expect(names()).toEqual(['Item 04']));
    await flushViewSaves();
    expect(server.views.get(VIEW)?.content).toMatchObject({ arrangement: 'b' });
    await user.click(screen.getByRole('radio', { name: 'Order of the store' }));
    await pageBecomes(() => expect(names()).toHaveLength(3));
    await flushViewSaves();
    expect(server.views.get(VIEW)?.content).not.toHaveProperty('arrangement'); // the default is not stored
  });

  it('W03.2, Q-UX-2: a remembered arrangement applies from the first rows; one that no longer exists is dropped', async () => {
    const stored = (arrangement: string) => ({ before: (server: FakeServer) =>
      void server.views.set(VIEW, { version: 0, content: { arrangement } }) });
    const { server, view } = await renderNested('/demo/nested', stored('b'));
    await pageBecomes(() => expect(names()).toEqual(['Item 04']));
    expect(screen.getByRole('radio', { name: 'Other store' })).toBeChecked();
    expect(lastQuery(server, DEMO_PATH).group).toBe('b');
    view.unmount();
    await renderNested('/demo/nested', stored('gone'));
    expect(names()).toHaveLength(3);
  });

  it('W03.2, W00.6: a 400 on a remembered arrangement alone falls back to the default one', async () => {
    const { server } = await renderNested('/demo/nested', { before: (fake) => {
      const original = fake.handlerFor('GET', DEMO_PATH);
      fake.on('GET', DEMO_PATH, (request) => (request.url.includes('group=b')
        ? problemResponse(400, 'VALIDATION_FAILED', 'No such arrangement') : original(request)));
      fake.views.set(VIEW, { version: 0, content: { arrangement: 'b' } });
    } });
    await pageBecomes(() => expect(names()).toHaveLength(3));
    expect(lastQuery(server, DEMO_PATH).group).toBe('a');
    expect(screen.getByRole('radio', { name: 'Order of the store' })).toBeChecked();
  });

  it('W03.1: an open filter shows every choice at once and sends all that are chosen', async () => {
    const { user, server } = await renderNested();
    const group = screen.getByRole('group', { name: 'Categories' });
    await user.click(within(group).getByRole('checkbox', { name: 'Dairy' }));
    await user.click(within(group).getByRole('checkbox', { name: 'Bakery' }));
    await pageBecomes(() => expect(new URL(server.requestsTo('GET', DEMO_PATH).at(-1)?.url ?? '').searchParams
      .getAll('categories')).toEqual(['Dairy', 'Bakery']));
  });

  it('W03.1: a filter that is not offered has no control, and its remembered value narrows nothing', async () => {
    const { server } = await renderNested('/demo/nested?category=off', { before: (fake) =>
      void fake.views.set(VIEW, { version: 0, content: { filters: { category: 'Dairy' } } }) });
    expect(screen.queryByRole('combobox', { name: 'Category' })).toBeNull();
    expect(lastQuery(server, DEMO_PATH)).not.toHaveProperty('category');
    expect(screen.queryByRole('button', { name: 'Reset filters' })).toBeNull();
    expect(names()).toHaveLength(3);
  });
});

describe('a narrow window (Q-UX-1)', () => {
  const source = readSource('shared/list/DataTable.vue');

  it('Q-UX-1, 768 px: the check boxes and the name stay in place side by side while the other columns scroll', () => {
    expect(source).toMatch(/tr > :first-child \{\s*position: sticky;\s*left: 0;/);
    const width = /tr > \.data-table__lead:first-child \{\s*width: (\S+);\s*min-width: \1;\s*max-width: \1;/.exec(source)?.[1];
    expect(width).toBeDefined();
    expect(source).toMatch(new RegExp(`\\.data-table__lead \\+ \\* \\{\\s*position: sticky;\\s*left: ${width ?? ''};`));
  });

  it('Q-UX-1, 1280 px: the buttons of a row are narrow in a compact table, so that six of them fit beside the columns', () => {
    expect(source).toMatch(/\.data-table__table--compact \.data-table__button \{\s*width: 2rem;\s*padding-inline: 0;/);
  });

  it('Q-UX-1, 360 px: only the name stays', () => {
    expect(source).toMatch(/@media \(max-width: 479px\) \{\s*tr > \.data-table__lead:first-child \{\s*position: static;/);
  });
});
