import { screen, within } from '@testing-library/vue';
import { describe, expect, it, vi } from 'vitest';
import { flushViewSaves } from '@/shared/list';
import { appeared, onPage, pageBecomes, pageHas, titleShown } from '@/test/events';
import { answerDeletion, chooseAction, lastQuery, plain, replace, rowsOf, sent } from '@/test/pageActions';
import {
  expectFocusOnPage, READER, renderProduct, renderProducts, type ProductPageOptions,
} from '@/test/products/productPages';
import { householdTransitions, transition, TRANSITIONS_PATH } from '@/test/states/transitionsServer';

const COOK = 'Cook (fresh → cooked)';
const COPY_TITLE = 'Copy the state change to other products';

async function renderTab(id = 1, options: ProductPageOptions = {}) {
  const app = await renderProducts(`/products/${id}?tab=transitions`, { transitions: householdTransitions(), ...options });
  await appeared('.product-transitions table');
  await pageBecomes(() => expect(within(table()).queryByText(/^(Loading entries|Einträge werden geladen)$/)).toBeNull());
  return app;
}
const table = () => screen.getByRole('table', { name: /State changes|Zustandswechsel/ });
const tabName = () => plain(screen.getByRole('tab', { name: /State changes|Zustandswechsel/ }).textContent);
const options = (field: HTMLElement) => within(field).getAllByRole('option').map((option) => plain(option.textContent));

async function openDialog(press: () => Promise<void>, name: string) {
  await press();
  const dialog = within(await onPage(() => screen.queryByRole('dialog', { name })));
  if (name !== COPY_TITLE) {
    await pageBecomes(() => expect(options(dialog.getByRole('combobox', { name: 'Action' }))).toContain('Pickle'));
    await pageBecomes(() => expect(options(dialog.getByRole('combobox', { name: 'To state' }))).toContain('sliced'));
  }
  return dialog;
}

describe('the tab "state changes" of a product (W04.5)', () => {
  it('W04.5, W04.1: those of this product only, with their number in the tab', async () => {
    const { server } = await renderTab();
    expect(within(table()).queryByRole('columnheader', { name: 'Product' })).toBeNull();
    expect(rowsOf(table())).toEqual([
      ['Cook', 'fresh', 'cooked', '3 days after the action', 'Freezer', '0.95'],
      ['Thaw', 'sliced', 'thawed', '1 day after the action, or earlier if it was due before', '–', '1'],
    ]);
    expect(server.requestsTo('GET', TRANSITIONS_PATH).every((request) =>
      new URL(request.url).searchParams.get('productId') === '1')).toBe(true);
    expect(lastQuery(server, TRANSITIONS_PATH)).toMatchObject({ productId: '1' });
    await vi.waitFor(() => expect(tabName()).toBe('State changes (2)'));
    expect(screen.getByRole('link', { name: 'To the actions and states' })).toHaveAttribute('href', '/states');
  });

  it('W04.5, Q-UX-2: a filter is not remembered, so the tab of another product opens with all; the sorting is', async () => {
    const { user, server, router } = await renderTab();
    await user.click(within(table()).getByRole('button', { name: /^To state/ }));
    await user.selectOptions(screen.getByRole('combobox', { name: 'Action' }), 'Thaw');
    await vi.waitFor(() => expect(rowsOf(table())).toHaveLength(1));
    await flushViewSaves();
    await router.push('/products/3?tab=transitions');
    await titleShown('Cheese');
    await appeared('.product-transitions table');
    await vi.waitFor(() => expect(lastQuery(server, TRANSITIONS_PATH)).toMatchObject({ productId: '3', sort: 'toState,asc' }));
    expect(lastQuery(server, TRANSITIONS_PATH)).not.toHaveProperty('actionId');
    expect(screen.getByRole('combobox', { name: 'Action' })).toHaveValue('');
    await vi.waitFor(() => expect(rowsOf(table())).toHaveLength(1));
  });

  it('W04.5, Q-UX-2: a filter stored before filters stopped being remembered does not come back; the order does', async () => {
    const { user, server } = await renderTab(1, { before: (fake) => fake.views.set('products.transitions', { version: 1,
      content: { sort: 'toState,asc', filters: { action: '2', state: '3' } } }) });
    expect(rowsOf(table())).toHaveLength(2);
    expect(lastQuery(server, TRANSITIONS_PATH)).toMatchObject({ sort: 'toState,asc' });
    expect(Object.keys(lastQuery(server, TRANSITIONS_PATH))).not.toEqual(expect.arrayContaining(['actionId']));
    expect(screen.getByRole('combobox', { name: 'Action' })).toHaveValue('');
    expect(screen.getByRole('combobox', { name: 'State before or after' })).toHaveValue('');
    await user.selectOptions(screen.getByRole('combobox', { name: 'Action' }), 'Pickle');
    // the tab has filters but no search
    expect(await pageHas(() => within(table()).queryByText('No entries match the filters.') ?? undefined)).toBeVisible();
    await flushViewSaves();
    expect(server.views.get('products.transitions')?.content).toEqual({ sort: 'toState,asc' });
  });

  it('W04.5, W00.2: the tab opened with a click; its focus stays on the tab', async () => {
    const { user } = await renderProduct(3, 'Cheese', { transitions: householdTransitions() });
    await user.click(screen.getByRole('tab', { name: /^State changes/ }));
    await appeared('.product-transitions');
    await vi.waitFor(() => expect(rowsOf(table())).toHaveLength(1));
    await expectFocusOnPage();
  });

  it('W04.5: a new one belongs to this product, by keyboard; the number and the focus follow', async () => {
    const { user, server } = await renderTab();
    screen.getByRole('button', { name: 'Add state change' }).focus();
    const dialog = await openDialog(() => user.keyboard('{Enter}'), 'New state change of “Milk”');
    expect(dialog.queryByRole('combobox', { name: 'Product' })).toBeNull();
    await user.selectOptions(dialog.getByRole('combobox', { name: 'Action' }), 'Thaw');
    await vi.waitFor(() => expect(dialog.getByRole('combobox', { name: 'To state' })).toHaveDisplayValue('thawed'));
    await user.type(dialog.getByRole('textbox', { name: 'Amount factor' }), '{Enter}');
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    expect(await sent(server.requestsTo('POST', TRANSITIONS_PATH)[0]))
      .toEqual({ productId: 1, actionId: 2, toStateId: 2, dueMode: 'KEEP', yieldFactor: 1 });
    await vi.waitFor(() => expect(tabName()).toBe('State changes (3)'));
    await vi.waitFor(() => expect(rowsOf(table())).toHaveLength(3));
    await vi.waitFor(() => expect(screen.getByRole('button', { name: 'Add state change' })).toHaveFocus());
  });

  it('W04.5, W00.7: a second one for the same action and state is refused at the action', async () => {
    const { user } = await renderTab();
    const dialog = await openDialog(() => user.click(screen.getByRole('button', { name: 'Add state change' })),
      'New state change of “Milk”');
    await user.selectOptions(dialog.getByRole('combobox', { name: 'Action' }), 'Cook');
    await user.click(dialog.getByRole('button', { name: 'Save' }));
    const action = dialog.getByRole('combobox', { name: 'Action' });
    await vi.waitFor(() => expect(action).toHaveAccessibleDescription(/already has a state change/));
    expect(action).toHaveFocus();
  });

  it('W04.5: one is changed in the dialog; what someone else changed is not overwritten', async () => {
    const { user, server, transitions } = await renderTab();
    const dialog = await openDialog(() => chooseAction(user, table(), COOK, 'Edit'), 'State change of “Milk”');
    Object.assign(transitions[0]!, { dueDays: 9, version: 4 });
    await replace(user, dialog.getByRole('textbox', { name: 'Days from the action' }), '5');
    await user.click(dialog.getByRole('button', { name: 'Save' }));
    await user.click(await dialog.findByRole('button', { name: 'Reload' }));
    await vi.waitFor(() => expect(dialog.getByRole('textbox', { name: 'Days from the action' })).toHaveValue('9'));
    await replace(user, dialog.getByRole('textbox', { name: 'Days from the action' }), '5');
    await user.click(dialog.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(rowsOf(table())[0]?.[3]).toBe('5 days after the action'));
    expect(await sent(server.requestsTo('PUT', `${TRANSITIONS_PATH}/31`).at(-1))).toEqual({ actionId: 1, toStateId: 1,
      dueMode: 'REPLACE', dueDays: 5, targetLocationId: 2, yieldFactor: 0.95, version: 4 });
    await expectFocusOnPage();
  });

  it('W04.5, W00.7: one deleted by someone else while its dialog is open is said on the tab', async () => {
    const { user, transitions } = await renderTab();
    const dialog = await openDialog(() => chooseAction(user, table(), COOK, 'Edit'), 'State change of “Milk”');
    transitions.splice(0, 1);
    await replace(user, dialog.getByRole('textbox', { name: 'Amount factor' }), '2');
    await user.click(dialog.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText('This state change no longer exists.')).toBeInTheDocument();
    await vi.waitFor(() => expect(rowsOf(table())).toHaveLength(1));
    await expectFocusOnPage();
  });

  it('W04.5, W00.7: deleting asks with the action and the states; the number follows', async () => {
    const { user, transitions } = await renderTab();
    await chooseAction(user, table(), COOK, 'Delete');
    await answerDeletion(user, COOK);
    await vi.waitFor(() => expect(tabName()).toBe('State changes (1)'));
    expect(transitions.map(({ id }) => id)).toEqual([32, 33]);
    await expectFocusOnPage();
  });

  it('W04.5, W09.3: "also for …" names the products that have it and gives it to the others', async () => {
    const { user, server } = await renderTab();
    const dialog = await openDialog(() => chooseAction(user, table(), COOK, 'Also for …'), COPY_TITLE);
    expect(await dialog.findByText(/^Not offered, .*: 1 \(Cheese\)$/)).toBeInTheDocument();
    await user.click(await dialog.findByRole('checkbox', { name: 'Flour' }));
    await user.click(dialog.getByRole('button', { name: 'Copy' }));
    expect(await screen.findByText('The state change has been copied. Products: 1 (Flour)')).toBeInTheDocument();
    expect(await sent(server.requestsTo('POST', `${TRANSITIONS_PATH}/31/copies`)[0])).toEqual({ productIds: [2] });
    await expectFocusOnPage();
  });

  it('W04.5, W00.7: another tab asks about the input of the open dialog first', async () => {
    const { user, router } = await renderTab();
    const dialog = await openDialog(() => user.click(screen.getByRole('button', { name: 'Add state change' })),
      'New state change of “Milk”');
    await user.selectOptions(dialog.getByRole('combobox', { name: 'Action' }), 'Thaw');
    void router.push('/products/1');
    const question = within(await screen.findByRole('alertdialog'));
    await user.click(question.getByRole('button', { name: /Keep editing/ }));
    await vi.waitFor(() => expect(screen.queryByRole('alertdialog')).toBeNull());
    expect(router.currentRoute.value.query).toEqual({ tab: 'transitions' });
    expect(dialog.getByRole('combobox', { name: 'Action' })).toHaveDisplayValue('Thaw');
  });

  it('W04.5, D35, FM-ST-1: one that never expires and a dish can have state changes, too', async () => {
    const { user } = await renderTab(5, { transitions: [], arrange: ({ products }) => {
      products.find(({ id }) => id === 5)!.kind = 'DISH';
    } });
    expect(screen.getByRole('button', { name: 'Add state change' })).toBeEnabled();
    const dialog = await openDialog(() => user.click(screen.getByRole('button', { name: 'Add state change' })),
      'New state change of “Salt”');
    await user.selectOptions(dialog.getByRole('combobox', { name: 'Action' }), 'Cook');
    await user.selectOptions(dialog.getByRole('combobox', { name: 'To state' }), 'cooked');
    await user.selectOptions(dialog.getByRole('combobox', { name: 'Due date afterwards' }), 'Today plus days');
    await user.type(dialog.getByRole('textbox', { name: 'Days from the action' }), '2');
    await user.click(dialog.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(rowsOf(table())).toHaveLength(1));
  });

  it('W04.5, FM-ST-1: an inactive product gets no new one; those it has can be changed', async () => {
    const { user } = await renderTab(6, { transitions: [transition(40, 6, 1, 1)] });
    expect(screen.queryByRole('button', { name: 'Add state change' })).toBeNull();
    expect(screen.getByText(/^This product is inactive\. It gets no new state changes/)).toBeInTheDocument();
    const dialog = await openDialog(() => chooseAction(user, table(), COOK, 'Edit'), 'State change of “Crème”');
    await replace(user, dialog.getByRole('textbox', { name: 'Amount factor' }), '0.5');
    await user.click(dialog.getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(rowsOf(table())[0]?.[5]).toBe('0.5'));
  });

  it('W04.5, Q-SEC-7: without the permission to change, the list has no menu and there is no button', async () => {
    await renderTab(1, { permissions: READER });
    expect(rowsOf(table())).toHaveLength(2);
    expect(screen.queryByRole('button', { name: 'Add state change' })).toBeNull();
    expect(screen.queryByRole('button', { name: /^Actions for/ })).toBeNull();
  });

  it('W04.5, Q-I18N-3: in German', async () => {
    await renderTab(1, { german: true });
    expect(rowsOf(table())[0]).toEqual(['Cook', 'frisch', 'cooked', '3 Tage nach der Aktion', 'Freezer', '0,95']);
    await vi.waitFor(() => expect(tabName()).toBe('Zustandswechsel (2)'));
  });
});
