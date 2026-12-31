import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { defineFeature, type Feature } from '@/app/features/feature';
import { FEATURES } from '@/app/features/registry';
import { renderApp, settle } from '@/test/app';
import { appeared, pageHas } from '@/test/events';
import { problemResponse, withPermissions } from '@/test/fakeServer';
import { expectReady, holdAnswers } from '@/test/pageActions';
import { ENTRIES_PATH, household, installLabelsServer, type LabelsState } from '@/test/labels/labelsServer';
import { gridCell, question, rowsShown, shownIn } from '@/test/products/bulkPages';
import { button, expectFocusOnPage } from '@/test/products/productPages';
import { installProductsServer, PRODUCTS_PATH } from '@/test/products/productsServer';
import { simulateKeys } from '@/test/products/scannerKeys';

/** The keys here are those of a person: as fast as a test sends them they would be a scan (W04.4). */
const keys = simulateKeys();
beforeEach(() => keys.likePerson());

interface Options {
  listed?: Partial<Record<number, number>>;
  features?: readonly Feature[];
  german?: boolean;
}

const message = async () => await appeared('#bulk-labels-message') as HTMLElement;

/** The table and the labels of the whole application; products are changed as in the tests of the table. */
async function renderBulk({ listed, features = FEATURES, german = false }: Options = {}) {
  const state: LabelsState = household(listed);
  const user = withPermissions('MASTERDATA_READ', 'MASTERDATA_WRITE');
  const app = await renderApp('/products/bulk', { features, ...(german ? { storedLanguage: 'de' } : {}),
    user: german ? { ...user, language: 'de' } : user, before: (server) => {
      installLabelsServer(server, state);
      installProductsServer(server, state.products);
    } });
  await rowsShown();
  const events = userEvent.setup({ delay: null });
  const select = async (...names: string[]): Promise<void> => {
    for (const name of names) {
      await events.click(screen.getByRole('checkbox', { name: german ? `${name} auswählen` : `Select ${name}` }));
    }
  };
  return { ...app, state, user: events, select, message,
    listedNow: () => state.entries.map(({ productId, copies }) => [productId, copies]),
    onLabels: () => pageHas(() => screen.queryByRole('table', { name: german ? 'Druckliste' : 'Print list' }) ?? undefined) };
}

describe('labels of the selected products (W06.3, W27)', () => {
  it('W06.3, W27.1: the selection goes to the print list, one label each, also inactive ones, and leads to the labels', async () => {
    const { user, select, listedNow, onLabels, router } = await renderBulk({ listed: { 1: 2 } });
    expect(button('Print labels')).toBeDisabled();
    await select('Milk', 'Crème');
    await user.click(button('Print labels'));
    await onLabels();
    expect(await pageHas(() => screen.queryByRole('rowheader', { name: /Crème/ }) ?? undefined)).toBeVisible();
    expect(router.currentRoute.value.name).toBe('labels');
    expect(listedNow()).toEqual([[1, 3], [6, 1]]);
    await expectFocusOnPage();
  });

  it('Q-UX-1, W06.3: when the selected product leaves the table, the focus of the button stays beside it', async () => {
    const { user, select, server } = await renderBulk();
    await select('Milk');
    const held = holdAnswers('GET', PRODUCTS_PATH);
    held.before(server);
    await user.type(screen.getByRole('searchbox'), 'Flour');
    await pageHas(() => screen.getByRole('grid').getAttribute('aria-busy') === 'true' || undefined);
    button('Print labels').focus();
    held.open();
    await pageHas(() => screen.queryByRole('rowheader', { name: 'Milk' }) === null || undefined);
    await settle();
    expect(button('Print labels')).toBeDisabled();
    expect(screen.getByRole('group', { name: 'Print labels' })).toHaveFocus();
  });

  it('W06.3, D42: open changes are saved first, once the user agrees: a label never shows an unsaved text', async () => {
    const { user, select, listedNow, onLabels, state } = await renderBulk();
    await user.click(gridCell('Milk', 'Short text for the label'));
    await user.keyboard('Fresh{Enter}');
    await select('Milk');
    await user.click(button('Print labels'));
    expect(await question()).toHaveTextContent('Changed cells that are not saved yet: 1.');
    await user.click(within(await question()).getByRole('button', { name: 'Keep editing' }));
    await expectFocusOnPage();
    expect([listedNow(), shownIn('Milk', 'Short text for the label'), state.products.products[0]!.labelText]).toEqual([[], 'Fresh', 'Milk 3.5']);
    await user.click(button('Print labels'));
    await user.click(within(await question()).getByRole('button', { name: 'Save and go on' }));
    await onLabels();
    expect([state.products.products[0]!.labelText, listedNow()]).toEqual(['Fresh', [[1, 1]]]);
  });

  it('W06.3, W06.4: changes that cannot be saved keep the page: nothing is put on the print list', async () => {
    const { user, select, listedNow, router } = await renderBulk();
    await user.click(gridCell('Milk', 'Short text for the label'));
    await user.keyboard(`${'x'.repeat(101)}{Enter}`);
    await select('Milk');
    await user.click(button('Print labels'));
    await user.click(within(await question()).getByRole('button', { name: 'Save and go on' }));
    await settle();
    expect(screen.getByRole('region', { name: /Nothing was saved/ })).toHaveTextContent('At most 100 characters are allowed.');
    expect([listedNow(), router.currentRoute.value.name]).not.toContain('labels');
    expect(listedNow()).toEqual([]);
    await expectFocusOnPage();
  });

  it('W06.3, W06.4: an entry someone else ruled out is discarded only once the user says so', async () => {
    const { user, select, listedNow, onLabels, state } = await renderBulk();
    await user.selectOptions(screen.getByLabelText('Column set'), 'All fields');
    await user.click(gridCell('Flour', 'Minimum stock'));
    await user.keyboard('3{Enter}');
    Object.assign(state.products.products[1]!, { version: 4, stockTracked: false });
    await user.click(button('Save'));
    await settle();
    await select('Milk');
    await user.click(button('Print labels'));
    await user.click(within(await question()).getByRole('button', { name: 'Keep editing' }));
    await settle();
    expect([listedNow(), screen.queryAllByText(/Your entry can no longer apply: 3/).length > 0]).toEqual([[], true]);
    await user.click(button('Print labels'));
    await user.click(within(await question()).getByRole('button', { name: 'Discard changes' }));
    await onLabels();
    expect(listedNow()).toEqual([[1, 1]]);
  });

  it('W06.3, W27.1: products the print list refuses are named; nothing is added and the selection stays', async () => {
    const { user, select, listedNow, state } = await renderBulk({ listed: { 1: 500 } });
    await select('Milk', 'Salt', 'Flour');
    state.products.products.splice(4, 1); // Salt
    await user.click(button('Print labels'));
    expect(await message()).toHaveTextContent('Nothing was added to the print list.');
    expect(within(await message()).getAllByRole('listitem').map(({ textContent }) => textContent.trim())).toEqual([
      expect.stringMatching(/^Milk: /), 'Salt: There is no such record (any more). Please reload and try again.']);
    expect(await message()).toHaveFocus();
    expect(listedNow()).toEqual([[1, 500]]);
    await pageHas(() => screen.queryByRole('rowheader', { name: 'Salt' }) === null || undefined);
    await user.click(button('Close message'));
    expect(document.getElementById('bulk-labels-message')).toBeNull();
    await expectFocusOnPage();
  });

  it.each([
    { answers: 'added', says: 'The labels are on your print list. Products: 1', listed: [[1, 1]] },
    { answers: 'refused', says: 'Nothing was added to the print list. Products that were refused: 1, the first of them: Milk', listed: [] },
    { answers: 'lost', says: 'The labels may already be on the print list', listed: [] },
    { answers: 'forbidden', says: 'Nothing was added to the print list.', listed: [] },
  ])('W06.3, W00.7: leaving waits for the answer, the way the user chose wins, and the result is said there ($answers)', async ({ answers, says, listed }) => {
    const { user, select, server, router, listedNow, state } = await renderBulk();
    if (answers === 'lost') {
      server.on('POST', ENTRIES_PATH, () => new Response('', { status: 502 }));
    } else if (answers === 'forbidden') {
      server.on('POST', ENTRIES_PATH, () => problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed'));
    }
    await select('Milk');
    if (answers === 'refused') {
      state.products.products.shift();
    }
    const held = holdAnswers('POST', ENTRIES_PATH);
    held.before(server);
    await user.click(button('Print labels'));
    await vi.waitFor(() => expect(server.requestsTo('POST', ENTRIES_PATH)).toHaveLength(1));
    const left = router.push('/products');
    await settle();
    expect(router.currentRoute.value.path).toBe('/products/bulk');
    held.open();
    await left;
    await settle();
    expect(router.currentRoute.value.path).toBe('/products');
    const said = await pageHas(() => screen.queryByText(says, { exact: false }) ?? undefined);
    expect(said).toBeVisible();
    expect(said.closest('[role="alert"], [role="status"]')).toHaveAttribute('role', answers === 'added' ? 'status' : 'alert');
    expect(listedNow()).toEqual(listed);
  });

  it.each([
    { fails: 'refused by the server', status: 400 },
    { fails: 'without an answer', status: 502 },
  ])('W06.3, D42: after a save that failed ($fails) nothing is put on the print list', async ({ status }) => {
    const { user, select, server, router } = await renderBulk();
    await user.click(gridCell('Milk', 'Short text for the label'));
    await user.keyboard('Fresh{Enter}');
    await select('Milk');
    server.on('PATCH', PRODUCTS_PATH, () => (status === 400 ? problemResponse(400, 'VALIDATION_FAILED', 'No.') : new Response('', { status })));
    await user.click(button('Print labels'));
    await user.click(within(await question()).getByRole('button', { name: 'Save and go on' }));
    await settle();
    expect([server.requestsTo('POST', ENTRIES_PATH), router.currentRoute.value.path]).toEqual([[], '/products/bulk']);
    expectReady(button('Print labels'));
  });

  it('W06.3, W06.4: the products read again after a refusal never replace what an open editor was opened on', async () => {
    const { user, select, server, state, message } = await renderBulk({ listed: { 1: 500 } });
    await select('Milk');
    await user.selectOptions(screen.getByLabelText('Column set'), 'All fields');
    const held = holdAnswers('GET', PRODUCTS_PATH);
    held.before(server);
    await user.click(button('Print labels'));
    await message();
    await user.click(gridCell('Milk', 'Tare (g)'));
    await user.keyboard('4');
    Object.assign(state.products.products[0]!, { version: 5, tareWeight: 30 });
    held.open();
    await settle();
    await user.keyboard('0{Enter}');
    await user.click(button('Save'));
    expect(await question()).toHaveTextContent('saved in the meantime: 1');
    expect(state.products.products[0]!.tareWeight).toBe(30);
  });

  it('W06.3, W00.7: a lost answer says where to look before trying again', async () => {
    const { user, select, server, router } = await renderBulk();
    server.on('POST', ENTRIES_PATH, () => new Response('', { status: 502 }));
    await select('Milk');
    await user.click(button('Print labels'));
    expect(await message()).toHaveTextContent('The labels may already be on the print list');
    expect(router.currentRoute.value.path).toBe('/products/bulk');
  });

  it.each([
    { labels: [], why: 'the page of the labels does not exist' },
    { labels: [defineFeature({ name: 'labels', routes: [{ path: 'labels', name: 'labels', component: { render: () => null },
      meta: { permissions: ['SETTINGS_ADMIN'] } }] })], why: 'the user may not open it' },
  ])('W06.3, W00.2: there is no button when $why', async ({ labels }) => {
    await renderBulk({ features: [...FEATURES.filter(({ name }) => name !== 'labels'), ...labels] });
    expect(button('Undo')).toBeVisible();
    expect(screen.queryByRole('button', { name: 'Print labels' })).toBeNull();
  });

  it('W06.3, Q-I18N-1: in German', async () => {
    const { user, select, listedNow, onLabels, server } = await renderBulk({ german: true });
    await select('Milk');
    await user.click(button('Etiketten drucken'));
    await onLabels();
    expect(listedNow()).toEqual([[1, 1]]);
    expect(server.requestsTo('PATCH', PRODUCTS_PATH)).toEqual([]);
  });
});
