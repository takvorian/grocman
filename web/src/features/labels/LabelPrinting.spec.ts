import { screen, within } from '@testing-library/vue';
import { describe, expect, it, onTestFinished, vi } from 'vitest';
import { settle } from '@/test/app';
import { onPage, pageBecomes } from '@/test/events';
import {
  button, copiesOf, fakeTab, listRows, placeNames, renderLabels, renderPrint, search, statuses,
} from '@/test/labels/labelPages';
import { type LabelsState, ENTRIES_PATH, FORMATS_PATH, PRINT_LIST_PATH, PRINT_PATH } from '@/test/labels/labelsServer';
import { problem } from '@/test/masterData/masterDataServer';
import { holdAnswers, plain, replace, sent } from '@/test/pageActions';
import { PRODUCTS_PATH } from '@/test/products/productsServer';
import { unjoined } from '@/shared/labels';

const LISTED = { 1: 2, 3: 1 };
const FOUR = 3;
const formatField = () => screen.getByRole('combobox', { name: 'Label format' });
const startField = () => screen.getByRole('textbox', { name: 'Start at label' });
const sheet = () => within(screen.getByRole('region', { name: /^Preview · sheet/ }));
const words = () => sheet().getAllByRole('listitem').map(({ textContent }) => plain(textContent).replaceAll(/\s+/g, ' '));
const previews = async (server: Awaited<ReturnType<typeof renderPrint>>['server']) => Promise.all(server
  .requestsTo('POST', PRINT_PATH).filter(({ url }) => url.includes('preview=true')).map(sent));
const pdfs = (server: Awaited<ReturnType<typeof renderPrint>>['server']) => server
  .requestsTo('POST', PRINT_PATH).filter(({ url }) => !url.includes('preview=true'));
const question = () => onPage(() => screen.queryByRole('alertdialog', { name: 'Empty the print list now?' }));

describe('format and start position (W27.2)', () => {
  it('W27.2: the active formats with their measures; without a default the first one', async () => {
    const { user } = await renderPrint({ listed: LISTED });
    expect(within(formatField()).getAllByRole('option').map(({ textContent }) => textContent?.trim()))
      .toEqual(['A4 · 24 labels', 'A4 · 65 labels', 'Four big ones']);
    expect(formatField()).toHaveDisplayValue('A4 · 24 labels');
    await user.selectOptions(formatField(), 'A4 · 65 labels');
    const measures = screen.getAllByRole('definition').map(({ textContent }) => plain(textContent));
    expect(measures).toEqual(['210 × 297 mm', '5 × 13 = 65 labels', '38.1 × 21.2 mm', '14 mm',
      'lines: 3 · 7 pt · Text beside the code']);
  });

  it('W27.2, W27.5: the page starts with the default format; an inactive one counts as none', async () => {
    const { view } = await renderPrint({ defaultFormat: FOUR });
    expect(formatField()).toHaveDisplayValue('Four big ones');
    view.unmount();
    await renderPrint({ defaultFormat: 4 });
    expect(formatField()).toHaveDisplayValue('A4 · 24 labels');
  });

  it('W27.2: labels in all and sheets needed', async () => {
    const { user } = await renderPrint({ listed: LISTED, defaultFormat: FOUR });
    await onPage(() => screen.queryByText('Labels in all: 3. Sheets needed: 1.'));
    await replace(user, copiesOf('Milk'), '9{Enter}');
    await onPage(() => screen.queryByText('Labels in all: 10. Sheets needed: 3.'));
  });

  it('W27.2: a click on the first free label makes it the start position', async () => {
    const { user, server } = await renderPrint({ listed: LISTED, defaultFormat: FOUR });
    await onPage(() => screen.queryByText('Labels in all: 3. Sheets needed: 1.'));
    await user.click(button('Label 3, row 2, column 1: Cheese'));
    expect(startField()).toHaveValue('3');
    await onPage(() => screen.queryByText('Labels in all: 3. Sheets needed: 2.'));
    expect((await previews(server)).at(-1)).toMatchObject({ formatId: FOUR, startPosition: 3 });
    expect(placeNames()).toEqual(['Label 1, row 1, column 1: already used', 'Label 2, row 1, column 2: already used',
      'Label 3, row 2, column 1: Milk, printed: Milk 3.5', 'Label 4, row 2, column 2: Milk, printed: Milk 3.5']);
    expect(button('Label 3, row 2, column 1: Milk, printed: Milk 3.5')).toHaveAttribute('aria-pressed', 'true');
  });

  it('W27.2, Q-UX-1: the same with the keyboard: one stop, arrow keys, Home, End and Enter', async () => {
    const { user } = await renderPrint({ defaultFormat: FOUR }); // also with an empty list
    const places = within(screen.getByRole('group', { name: 'Choose the first free label' })).getAllByRole('button');
    expect(places.map(({ tabIndex }) => tabIndex)).toEqual([0, -1, -1, -1]);
    places[0]?.focus();
    for (const [keys, position] of [['{ArrowRight}', 2], ['{ArrowDown}', 4], ['{ArrowDown}', 4], ['{Home}', 1],
      ['{End}', 4], ['{ArrowUp}', 2], ['{ArrowLeft}', 1], ['x', 1], ['{ArrowDown}', 3]] as const) {
      await user.keyboard(keys);
      await vi.waitFor(() => expect(document.activeElement).toHaveAttribute('data-position', String(position)));
    }
    await user.keyboard('{Enter}');
    expect(startField()).toHaveValue('3');
    await pageBecomes(() => expect(statuses()).toContain('Sheet 1: labels: 0 · already used: 2 · free: 2'));
    expect(document.activeElement).toHaveAttribute('data-position', '3');
  });

  it('W27.2: a start position that is not on the sheet is said at its field; a smaller sheet starts at 1', async () => {
    const { user, server } = await renderPrint({ listed: LISTED });
    await replace(user, startField(), '25');
    expect(startField()).toHaveAccessibleDescription(/The sheet has the labels 1 to 24\./);
    await replace(user, startField(), '24');
    await vi.waitFor(async () => expect((await previews(server)).at(-1)).toMatchObject({ startPosition: 24 }));
    await user.selectOptions(formatField(), 'Four big ones');
    await pageBecomes(() => expect(startField()).toHaveValue('1'));
  });

  it.each([['deactivated', { active: false }], ['deleted', undefined]])(
    'W27.2: a format that was %s meanwhile is refused; the page offers the others', async (_how, change) => {
      const { user, state } = await renderPrint({ listed: LISTED });
      if (change === undefined) {
        state.formats.splice(0, 1);
      } else {
        Object.assign(state.formats[0]!, change);
      }
      await replace(user, startField(), '3');
      await vi.waitFor(() => expect(formatField())
        .toHaveAccessibleDescription('This format can no longer be used. Please choose another one.'));
      await user.selectOptions(formatField(), 'Four big ones');
      await pageBecomes(() => expect(formatField()).toHaveAccessibleDescription(''));
    });

  it('W27.2: without an active format the page says where to create one', async () => {
    await renderLabels('/labels', { arrange: (state) => {
      state.formats = [];
    } });
    expect(await screen.findByText(/^There is no active label format\./)).toBeInTheDocument();
    expect(button('Test print (frames only)')).toBeDisabled();
  });
});

describe('the preview of the sheets (W27.3)', () => {
  it('W27.3: the same in words: used, printed and free', async () => {
    const { user } = await renderPrint({ listed: { 1: 2, 2: 1 } });
    await replace(user, startField(), '3');
    await pageBecomes(() => expect(statuses()).toContain('Sheet 1: labels: 3 · already used: 2 · free: 19'));
    await user.click(sheet().getByText('The sheet in words'));
    expect(words()).toEqual(['Labels 1 to 2: already used', 'Labels 3 to 4: Milk – printed: Milk 3.5', 'Label 5: Flour',
      'Labels 6 to 24: stay free']);
  });

  it('W27.3: the sheet has the true aspect ratio, each label its place and its code', async () => {
    const { server, view } = await renderPrint({ listed: LISTED });
    await pageBecomes(() => expect(placeNames()[2]).toBe('Label 3, row 1, column 3: Cheese'));
    const paper = screen.getByRole('group', { name: 'Choose the first free label' });
    expect(Number(paper.style.getPropertyValue('--sheet-ratio'))).toBeCloseTo(210 / 297);
    const place = button('Label 3, row 1, column 3: Cheese');
    expect(Number.parseFloat(place.style.left)).toBeCloseTo(100 * 140 / 210);
    expect(Number.parseFloat(place.style.height)).toBeCloseTo(100 * 37 / 297);
    const pictures = [...view.container.querySelectorAll('image')].map((image) => image.getAttribute('href'));
    expect(pictures).toEqual(['/api/v1/products/1/qr-code', '/api/v1/products/1/qr-code', '/api/v1/products/3/qr-code']
      .map((path) => expect.stringContaining(path) as string));
    expect(await previews(server)).toEqual([{ formatId: 1, startPosition: 1,
      items: [{ productId: 1, copies: 2 }, { productId: 3, copies: 1 }] }]);
  });

  it('W27.3, D42: lines are drawn as the server wrapped and placed them, right-to-left ones from their right end', async () => {
    await renderPrint({ listed: { 2: 1, 3: 1 }, defaultFormat: 2, arrange: ({ products }) => {
      Object.assign(products.products[1]!, { labelText: 'Flour from the old mill in the valley' });
      Object.assign(products.products[2]!, { labelText: 'תה ירוק' });
    } });
    await pageBecomes(() => expect(placeNames()[0]).toContain('printed: Flour from'));
    const lines = [...button(placeNames()[0]!).querySelectorAll('text')];
    expect(lines).toHaveLength(3);
    expect(lines.map((line) => line.getAttribute('dir'))).toEqual(['ltr', 'ltr', 'ltr']);
    const line = button('Label 2, row 1, column 2: Cheese, printed: תה ירוק').querySelector('text')!;
    expect(line).toHaveAttribute('dir', 'rtl');
    expect(line).toHaveTextContent('תה ירוק');
    const width = Number(line.getAttribute('textLength'));
    expect(Number(line.getAttribute('x'))).toBeCloseTo(14 * (1 + 8 / 21) + width); // code with its quiet zones + width
  });

  it('W27.3, D42: Arabic letters are drawn apart, as the PDF prints them; the words stay as they are', async () => {
    const text = 'شاي \u0623\u064eخضر 2';
    const { server } = await renderPrint({ listed: { 2: 1 },
      arrange: ({ products }) => Object.assign(products.products[1]!, { labelText: text }) });
    const place = await onPage(() => screen.queryByRole('button', { name: `Label 1, row 1, column 1: Flour, printed: ${text}` }));
    const drawn = place.querySelector('text')?.textContent ?? '';
    expect(drawn.replaceAll('\u200c', '|')).toBe('ش|ا|ي \u0623\u064e|خ|ض|ر 2'); // the mark stays with its letter
    expect(JSON.stringify(await previews(server))).not.toContain('\u200c');
    expect(unjoined('Flour תה ירוק')).toBe('Flour תה ירוק');
  });

  it('W27.3: several sheets are paged; the focus stays when a button ends its way', async () => {
    const { user } = await renderPrint({ listed: { 1: 5 }, defaultFormat: FOUR });
    expect(await onPage(() => screen.queryByRole('heading', { name: 'Preview · sheet 1 of 2' }))).toBeInTheDocument();
    await user.click(button('Next sheet'));
    expect(await onPage(() => screen.queryByRole('heading', { name: 'Preview · sheet 2 of 2' }))).toBeInTheDocument();
    expect(statuses()).toContain('Sheet 2: labels: 1 · already used: 0 · free: 3');
    expect(words()).toEqual(['Label 1: Milk – printed: Milk 3.5', 'Labels 2 to 4: stay free']);
    expect(screen.queryByRole('group', { name: 'Choose the first free label' })).toBeNull(); // only on sheet 1
    await vi.waitFor(() => expect(document.body).not.toHaveFocus());
    await user.click(button('Previous sheet'));
    await onPage(() => screen.queryByRole('group', { name: 'Choose the first free label' }));
    await user.click(button('Next sheet'));
    await replace(user, copiesOf('Milk'), '1{Enter}'); // now there is one sheet only
    expect(await onPage(() => screen.queryByRole('heading', { name: 'Preview · sheet 1 of 1' }))).toBeInTheDocument();
  });

  it('W27.3, FM-QR-4: more than 2,000 labels are refused where the sheet would be', async () => {
    const { user } = await renderPrint({ listed: { 1: 500, 2: 500, 3: 500, 4: 500 } });
    await search(user, 'grocman:p:5');
    expect(await onPage(() => screen.queryByText('At most 2000 labels can be printed at once.'))).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: /^Preview/ })).toBeNull();
  });

  it('W27.3: a product deleted meanwhile leaves the list and the preview', async () => {
    const { user, state } = await renderPrint({ listed: LISTED });
    await pageBecomes(() => expect(placeNames()[0]).toContain('Milk'));
    state.products.products.splice(0, 1);
    await replace(user, startField(), '2');
    await vi.waitFor(() => expect(listRows().map(([name]) => name)).toEqual(['Cheese']));
    await pageBecomes(() => expect(placeNames().slice(0, 3)).toEqual(['Label 1, row 1, column 1: already used',
      'Label 2, row 1, column 2: Cheese', 'Label 3, row 1, column 3: stays free']));
  });

  it('W27.3: a preview that cannot be loaded says so and can be tried again', async () => {
    const { user, server } = await renderPrint({ listed: LISTED });
    await pageBecomes(() => expect(placeNames()[0]).toContain('Milk'));
    const answer = server.handlerFor('POST', PRINT_PATH);
    server.on('POST', PRINT_PATH, () => problem(500, 'INTERNAL_ERROR'));
    await replace(user, startField(), '2');
    await onPage(() => screen.queryByText('The preview could not be loaded.'));
    server.on('POST', PRINT_PATH, answer);
    await user.click(button('Try again'));
    await pageBecomes(() => expect(placeNames()[0]).toBe('Label 1, row 1, column 1: already used'));
  });
});

describe('PDF and test print (W27.4)', () => {
  it('W27.4: the PDF opens in the tab the click opened, with the saved texts, format and start position', async () => {
    const { open, tab } = fakeTab();
    const { user, server } = await renderPrint({ listed: LISTED });
    expect(screen.getByText(/^Print the PDF at 100 % \(actual size\)/)).toBeInTheDocument();
    await replace(user, startField(), '2');
    await user.click(button('Create PDF'));
    expect(open).toHaveBeenCalledExactlyOnceWith('', '_blank');
    await question();
    expect(tab.document.title).toBe('The PDF is being created …');
    expect(tab.location.replace).toHaveBeenCalledExactlyOnceWith('blob:labels');
    expect(await Promise.all(pdfs(server).map(sent))).toEqual([{ formatId: 1, startPosition: 2,
      items: [{ productId: 1, copies: 2 }, { productId: 3, copies: 1 }] }]);
    expect(screen.getByText('The PDF is open in a new tab.')).toBeInTheDocument();
  });

  it('W27.4: the tab is opened by the click itself, before anything is waited for', async () => {
    const { open } = fakeTab();
    const hold = holdAnswers('PUT', `${ENTRIES_PATH}/11`);
    const { user } = await renderPrint({ listed: { 1: 2 }, before: hold.before });
    button('Test print (frames only)').click();
    expect(open).toHaveBeenCalledTimes(1);
    await screen.findByText('The PDF is open in a new tab.');
    await replace(user, copiesOf('Milk'), '7{Enter}'); // is still being saved
    button('Create PDF').click();
    expect(open).toHaveBeenCalledTimes(2);
    hold.open();
    await question();
  });

  it('W27.4: the PDF may take longer than other requests', async () => {
    fakeTab();
    const { user } = await renderPrint({ listed: LISTED });
    const timers = vi.spyOn(globalThis, 'setTimeout');
    onTestFinished(() => timers.mockRestore());
    await user.click(button('Create PDF'));
    await question();
    expect(timers.mock.calls.map(([, delay]) => delay)).toContain(120_000);
  });

  it('W27.4: a browser that opens no tab: the page offers a link', async () => {
    fakeTab(true);
    const { user } = await renderPrint({ listed: LISTED });
    await user.click(button('Create PDF'));
    await user.click(within(await question()).getByRole('button', { name: 'Keep list' }));
    expect(screen.getByText('The PDF is ready, but the browser did not open a new tab.')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Open the PDF' })).toHaveAttribute('href', 'blob:labels');
  });

  it('W27.4: a number just typed is saved first and printed', async () => {
    fakeTab();
    const { user, server } = await renderPrint({ listed: { 1: 2 } });
    await replace(user, copiesOf('Milk'), '7');
    await user.click(button('Create PDF'));
    await question();
    expect(await sent(pdfs(server)[0])).toMatchObject({ items: [{ productId: 1, copies: 7 }] });
  });

  const NOT_SAVED = /^No PDF was created, because a change made just before was not saved\./;
  /** What must be true after a click whose change was not saved. */
  async function expectNoPdf({ open, tab }: ReturnType<typeof fakeTab>, server: Parameters<typeof pdfs>[0],
    focused?: string) {
    const alert = (await onPage(() => screen.queryByText(NOT_SAVED))).closest('[role=alert]') as HTMLElement;
    await pageBecomes(() => expect(focused === undefined ? alert.parentElement : button(focused)).toHaveFocus());
    expect(tab.close).toHaveBeenCalledTimes(open.mock.calls.length);
    await settle();
    expect(pdfs(server)).toHaveLength(0);
    expect(screen.queryByRole('alertdialog')).toBeNull();
  }

  it('W27.4, W27.6: a number refused after the click: no PDF, no question; the next click prints what the list shows',
    async () => {
      const tab = fakeTab();
      const { user, server, state } = await renderPrint({ listed: { 1: 2 } });
      Object.assign(state.entries[0]!, { copies: 7, version: 1 });
      await replace(user, copiesOf('Milk'), '5');
      await user.click(button('Create PDF'));
      await expectNoPdf(tab, server);
      expect(copiesOf('Milk')).toHaveValue('7');
      expect(screen.getByText(/^The entry “Milk” was not changed/)).toBeInTheDocument();
      await user.click(button('Create PDF'));
      await question();
      expect(await sent(pdfs(server)[0])).toMatchObject({ items: [{ productId: 1, copies: 7 }] });
    });

  it.each([['fails', () => problem(500, 'INTERNAL_ERROR')],
    ['is cut off', () => Promise.reject(new TypeError('Failed to fetch'))]])(
    'W27.4, W27.6: a number whose save %s after the click: no PDF, no question', async (_how, answer) => {
      const tab = fakeTab();
      const { user, server } = await renderPrint({ listed: { 1: 2 } });
      server.on('PUT', `${ENTRIES_PATH}/11`, answer);
      await replace(user, copiesOf('Milk'), '5');
      await user.click(button('Create PDF'));
      await expectNoPdf(tab, server);
      expect(copiesOf('Milk')).toHaveValue('2');
    });

  it('W27.4: a number refused while the mouse button is still down: no PDF', async () => {
    const tab = fakeTab();
    const { user, server, state } = await renderPrint({ listed: { 1: 2 } });
    Object.assign(state.entries[0]!, { copies: 7, version: 1 });
    await replace(user, copiesOf('Milk'), '5');
    await user.pointer({ keys: '[MouseLeft>]', target: button('Create PDF') });
    await screen.findByText(/^The entry “Milk” was not changed/);
    await settle();
    await user.pointer({ keys: '[/MouseLeft]', target: button('Create PDF') });
    await expectNoPdf(tab, server);
    expect(tab.open).not.toHaveBeenCalled();
  });

  it('W27.4: a click with the mouse after a failure the user has seen prints at once', async () => {
    fakeTab();
    const { user, server, state } = await renderPrint({ listed: { 1: 2 } });
    Object.assign(state.entries[0]!, { copies: 7, version: 1 });
    await replace(user, copiesOf('Milk'), '5{Enter}');
    await screen.findByText(/^The entry “Milk” was not changed/);
    await settle();
    await user.click(button('Create PDF'));
    await question();
    expect(screen.queryByText(NOT_SAVED)).toBeNull();
    expect(await sent(pdfs(server)[0])).toMatchObject({ items: [{ productId: 1, copies: 7 }] });
  });

  it('W27.4: a number refused between Tab and Enter: said first, printed the second time', async () => {
    const tab = fakeTab();
    const { user, server, state } = await renderPrint({ listed: { 1: 2 } });
    Object.assign(state.entries[0]!, { copies: 7, version: 1 });
    await replace(user, copiesOf('Milk'), '5');
    button('Create PDF').focus();
    await screen.findByText(/^The entry “Milk” was not changed/);
    await settle();
    await user.keyboard('{Enter}');
    await expectNoPdf(tab, server);
    button('Create PDF').focus();
    await user.keyboard('{Enter}');
    await question();
  });

  /** Changes the text of the milk to "New" and holds the answer. */
  async function savingText() {
    const tab = fakeTab();
    const hold = holdAnswers('PATCH', PRODUCTS_PATH);
    const app = await renderPrint({ listed: LISTED, before: hold.before });
    await app.user.click(button('Change the label text of Milk'));
    await replace(app.user, await onPage(() => screen.queryByRole('textbox', { name: 'Label text of Milk' })), 'New');
    await app.user.click(button('Save'));
    return { ...app, tab, hold };
  }

  it('W27.4: "Create PDF" waits for a label text that is being saved', async () => {
    const { user, server, tab, hold, state } = await savingText();
    await user.click(button('Create PDF'));
    expect(tab.open).toHaveBeenCalledTimes(1);
    await settle();
    expect(pdfs(server)).toHaveLength(0);
    hold.open();
    await question();
    expect(pdfs(server)).toHaveLength(1);
    expect(state.products.products[0]?.labelText).toBe('New');
  });

  it.each([
    // the way out of the conflict has the focus
    ['changed', 'Use the current one', (state: LabelsState) => Object.assign(state.products.products[0]!, { version: 5 })],
    ['deleted', undefined, (state: LabelsState) => state.products.products.splice(0, 1)],
  ])('W27.4: a label text refused after the click, because the product was %s: no PDF, no question', async (_how, focused, change) => {
    const { user, server, tab, hold, state } = await savingText();
    change(state);
    await user.click(button('Create PDF'));
    hold.open();
    await expectNoPdf(tab, server, focused);
  });

  it('W27.4, D42: an unsaved label text is not printed: no tab, and the page names the product', async () => {
    const { open } = fakeTab();
    const { user, server } = await renderPrint({ listed: LISTED });
    await user.click(button('Change the label text of Milk'));
    await replace(user, await screen.findByRole('textbox', { name: 'Label text of Milk' }), 'New');
    await user.click(button('Create PDF'));
    const alert = (await screen.findByText(/^Please save or cancel/)).closest('[role=alert]') as HTMLElement;
    expect(alert).toHaveTextContent('Please save or cancel the changed label texts first: Milk.');
    expect(alert.parentElement).toHaveFocus();
    expect(open).not.toHaveBeenCalled();
    expect(pdfs(server)).toHaveLength(0);
    await user.click(button('Save'));
    await vi.waitFor(() => expect(screen.queryByText(/^Please save or cancel/)).toBeNull());
  });

  it('W27.4: a wrong number, an empty list or no start position: said, nothing is asked for', async () => {
    fakeTab();
    const { user, server } = await renderPrint({ listed: { 1: 2 } });
    await replace(user, copiesOf('Milk'), '0{Enter}');
    await user.click(button('Create PDF'));
    expect(await screen.findByText('Please correct the number of labels first: Milk')).toBeInTheDocument();
    await replace(user, copiesOf('Milk'), '1{Enter}');
    await vi.waitFor(() => expect(screen.queryByText(/^Please correct/)).toBeNull());
    await user.clear(startField());
    await user.click(button('Create PDF'));
    expect(await screen.findByText(/^Please choose a label format and a start position/)).toBeInTheDocument();
    expect(pdfs(server)).toHaveLength(0);
  });

  it('W27.4: an empty list is not printed', async () => {
    fakeTab();
    const { user } = await renderPrint();
    await user.click(button('Create PDF'));
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('The print list is empty. Add products first.');
    await user.click(within(alert).getByRole('button', { name: /close/i }));
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('W27.4: a print the server refuses closes the tab, names the product and stays readable', async () => {
    const { tab } = fakeTab();
    const { user, state } = await renderPrint({ listed: LISTED });
    state.products.products.splice(0, 1);
    await user.click(button('Create PDF'));
    expect(await screen.findByRole('alert')).toHaveTextContent('Milk: There is no such record (any more).');
    expect(tab.close).toHaveBeenCalled();
    await vi.waitFor(() => expect(listRows().map(([name]) => name)).toEqual(['Cheese']));
    expect(screen.getByRole('alert')).toBeInTheDocument();
  });

  it('W27.4: a server that fails closes the tab; the global message says it', async () => {
    const { tab } = fakeTab();
    const { user, server, notices } = await renderPrint({ listed: LISTED });
    server.on('POST', PRINT_PATH, () => problem(500, 'INTERNAL_ERROR'));
    await user.click(button('Create PDF'));
    await vi.waitFor(() => expect(tab.close).toHaveBeenCalled());
    await vi.waitFor(() => expect(notices.notices).toHaveLength(1));
    expect(screen.queryByRole('alertdialog')).toBeNull();
  });

  it('W27.4, FM-QR-5: the test print opens the frames of the chosen format; the list is not touched', async () => {
    const { tab } = fakeTab();
    const { user, server } = await renderPrint({ listed: LISTED, defaultFormat: FOUR });
    await user.click(button('Test print (frames only)'));
    await vi.waitFor(() => expect(tab.location.replace).toHaveBeenCalledWith('blob:labels'));
    expect(server.requestsTo('GET', `${FORMATS_PATH}/${FOUR}/test-page`)).toHaveLength(1);
    await settle();
    expect(screen.queryByRole('alertdialog')).toBeNull();
  });
});

describe('emptying the list (W27.6)', () => {
  it('W27.6: after the PDF the page asks; "keep" keeps the list', async () => {
    fakeTab();
    const { user, server } = await renderPrint({ listed: LISTED });
    await user.click(button('Create PDF'));
    await user.click(within(await question()).getByRole('button', { name: 'Keep list' }));
    await settle();
    expect(server.requestsTo('DELETE', PRINT_LIST_PATH)).toHaveLength(0);
    expect(listRows()).toHaveLength(2);
  });

  it('W27.6: "empty" empties it', async () => {
    fakeTab();
    const { user, state } = await renderPrint({ listed: LISTED });
    await user.click(button('Create PDF'));
    await user.click(within(await question()).getByRole('button', { name: 'Empty list' }));
    await screen.findByText('There are no entries yet.');
    expect(state.entries).toEqual([]);
    expect(document.body).not.toHaveFocus();
  });

  it('W27.6: products added in another tab since the PDF are not lost', async () => {
    fakeTab();
    const { user, server, state } = await renderPrint({ listed: LISTED });
    await user.click(button('Create PDF'));
    const dialog = await question();
    state.entries.push({ id: 50, version: 0, productId: 5, copies: 4 });
    await user.click(within(dialog).getByRole('button', { name: 'Empty list' }));
    expect(await screen.findByText(/^The print list was not emptied: it was changed elsewhere/)).toBeInTheDocument();
    await vi.waitFor(() => expect(listRows().map(([name]) => name)).toEqual(['Milk', 'Cheese', 'Salt']));
    expect(server.requestsTo('DELETE', PRINT_LIST_PATH)).toHaveLength(0);
  });

  async function emptyWithConflicts(conflicts: number, meanwhile: (state: LabelsState) => void = () => undefined) {
    const app = await renderPrint({ listed: LISTED });
    const answer = app.server.handlerFor('DELETE', PRINT_LIST_PATH);
    let left = conflicts;
    app.server.on('DELETE', PRINT_LIST_PATH, (request) => {
      left -= 1;
      if (left < 0) {
        return answer(request);
      }
      meanwhile(app.state);
      return problem(409, 'CONCURRENT_MODIFICATION');
    });
    await app.user.click(button('Empty list'));
    const dialog = await onPage(() => screen.queryByRole('alertdialog', { name: 'Empty the print list?' }));
    expect(dialog).toHaveTextContent('Products on it: 2.');
    await app.user.click(within(dialog).getByRole('button', { name: 'Empty list' }));
    return app;
  }

  it('W27.6, D42: a conflict while emptying is tried once more', async () => {
    const { server } = await emptyWithConflicts(1);
    await screen.findByText('There are no entries yet.');
    expect(server.requestsTo('DELETE', PRINT_LIST_PATH)).toHaveLength(2);
    expect(screen.queryByText(/was not emptied/)).toBeNull();
  });

  it('W27.6, D42: what was added during the conflict is not emptied unseen', async () => {
    const { server, state } = await emptyWithConflicts(1,
      ({ entries }) => entries.push({ id: 50, version: 0, productId: 5, copies: 9 }));
    expect(await screen.findByText(/^The print list was not emptied: it was changed elsewhere/)).toBeInTheDocument();
    expect(server.requestsTo('DELETE', PRINT_LIST_PATH)).toHaveLength(1);
    await vi.waitFor(() => expect(listRows().map(([name]) => name)).toEqual(['Milk', 'Cheese', 'Salt']));
    expect(state.entries).toHaveLength(3);
  });

  it('W27.6, D42: a second conflict is said', async () => {
    const { server } = await emptyWithConflicts(2);
    expect(await screen.findByText(/^The print list was not emptied, because products are being added/)).toBeInTheDocument();
    expect(server.requestsTo('DELETE', PRINT_LIST_PATH)).toHaveLength(2);
    expect(listRows()).toHaveLength(2);
  });
});
