import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { FEATURES } from '@/app/features/registry';
import { renderApp, settle, type AppOptions } from '@/test/app';
import { withPermissions, type FakeServer } from '@/test/fakeServer';
import { installTextsBackend, SERVER_REFUSED, TEXTS_PATH, type TextsBackend } from '@/test/textsServer';

const WAIT = { timeout: 4000 };

async function renderTexts(options: AppOptions & { setUp?: (backend: TextsBackend) => void } = {}) {
  let backend: TextsBackend | undefined;
  const app = await renderApp('/settings/texts', {
    user: withPermissions('SETTINGS_ADMIN'), features: FEATURES, ...options,
    before: (server) => {
      backend = installTextsBackend(server);
      options.setUp?.(backend);
      options.before?.(server);
    },
  });
  await screen.findByRole('table', { name: 'Texts' }, WAIT);
  await vi.waitFor(() => expect(screen.getAllByRole('rowheader').length).toBeGreaterThan(0), WAIT);
  return { ...app, backend: backend as TextsBackend, user: userEvent.setup({ delay: null }) };
}

function lastQuery(server: FakeServer): URLSearchParams {
  const request = server.requestsTo('GET', TEXTS_PATH).at(-1);
  if (request === undefined) {
    throw new Error('no list request');
  }
  return new URL(request.url).searchParams;
}

function row(key: string): HTMLElement {
  return screen.getByRole('rowheader', { name: key }).closest('tr') as HTMLElement;
}

function editButton(key: string, language: string): HTMLElement {
  return screen.getByRole('button', { name: `Edit ${key} in ${language}` });
}

async function patches(server: FakeServer): Promise<unknown[]> {
  return Promise.all(server.requestsTo('PATCH', TEXTS_PATH).map((request) => request.json()));
}

describe('W25 text table', () => {
  it('W25.1: a column per language (English first, always), the page asks with paging, sort and the shown languages',
    async () => {
      const { server } = await renderTexts();
      const heads = screen.getAllByRole('columnheader').map((head) => head.textContent.trim());
      expect(heads).toEqual(['Text key', 'English (en)', 'Deutsch (de)']);
      expect(Object.fromEntries(lastQuery(server))).toMatchObject({ page: '0', size: '25', sort: 'key,asc' });
      expect(lastQuery(server).getAll('language')).toEqual(['en', 'de']);
      // the key heads its row; the language heads its column
      expect(screen.getByRole('rowheader', { name: 'web.nav.stock' })).toBeInTheDocument();
    });

  it('W25.1: search, surface, area and "only missing"/"only changed" become the API filters', async () => {
    const { server, user } = await renderTexts();
    await user.selectOptions(screen.getByLabelText('Surface'), 'Server');
    await vi.waitFor(() => expect(lastQuery(server).get('scope')).toBe('server'), WAIT);
    await vi.waitFor(() => expect(screen.getAllByRole('rowheader').map((head) => head.textContent.trim()))
      .toEqual(['server.mail.chill']), WAIT);
    await user.selectOptions(screen.getByLabelText('Surface'), 'All');
    await user.selectOptions(screen.getByLabelText('Status'), 'Only missing texts');
    await vi.waitFor(() => expect(lastQuery(server).get('missing')).toBe('true'), WAIT);
    expect(lastQuery(server).has('modified')).toBe(false);
    await vi.waitFor(() => expect(screen.getAllByRole('rowheader').map((head) => head.textContent.trim()))
      .toEqual(['android.demo.hostile', 'server.mail.chill']), WAIT);
    await user.selectOptions(screen.getByLabelText('Status'), 'Only changed texts');
    await vi.waitFor(() => expect(lastQuery(server).get('modified')).toBe('true'), WAIT);
    await vi.waitFor(() => expect(screen.getAllByRole('rowheader').map((head) => head.textContent.trim()))
      .toEqual(['web.nav.shopping']), WAIT);
    await user.selectOptions(screen.getByLabelText('Status'), 'All');
    await user.type(screen.getByLabelText('Area (second part of the key, e.g. login)'), 'nav');
    await vi.waitFor(() => expect(lastQuery(server).get('area')).toBe('nav'), WAIT);
    await user.type(screen.getByLabelText('Search in key and text'), 'Bestand');
    await vi.waitFor(() => expect(lastQuery(server).get('search')).toBe('Bestand'), WAIT);
    await vi.waitFor(() => expect(screen.getAllByRole('rowheader').map((head) => head.textContent.trim()))
      .toEqual(['web.nav.stock']), WAIT);
  });

  it('W25.1, Q-UX-2: the shown languages are the column choice; hiding one asks only for the others, English stays',
    async () => {
      const { server, user } = await renderTexts();
      await user.click(screen.getByRole('button', { name: 'Columns' }));
      expect(screen.queryByRole('checkbox', { name: 'English (en)' })).toBeNull();
      await user.click(screen.getByRole('checkbox', { name: 'Deutsch (de)' }));
      await vi.waitFor(() => expect(lastQuery(server).getAll('language')).toEqual(['en']), WAIT);
      expect(lastQuery(server).get('page')).toBe('0');
      expect(screen.queryByRole('columnheader', { name: 'Deutsch (de)' })).toBeNull();
    });

  it('W25.1: server-side paging over many keys', async () => {
    const { server, user } = await renderTexts({ setUp: (backend) => {
      for (let index = 0; index < 30; index += 1) {
        backend.put(`web.many.key${String(index).padStart(2, '0')}`, 'en', `Text ${index}`, `Text ${index}`);
      }
    } });
    expect(screen.getAllByRole('rowheader')).toHaveLength(25);
    await user.click(screen.getByRole('button', { name: 'Next page' }));
    await vi.waitFor(() => expect(lastQuery(server).get('page')).toBe('1'), WAIT);
    await vi.waitFor(() => expect(screen.getAllByRole('rowheader')).toHaveLength(11), WAIT);
  });

  it('W25.2: every cell shows its status; a missing text shows the English fallback marked as not translated',
    async () => {
      await renderTexts();
      const stock = row('web.nav.stock');
      expect(within(stock).getAllByText('Default')).toHaveLength(2);
      expect(within(row('web.nav.shopping')).getByText('Modified')).toBeInTheDocument();
      expect(within(row('web.nav.shopping')).getByText('Einkaufen')).toBeInTheDocument();
      const chill = row('server.mail.chill');
      expect(within(chill).getByText('Missing')).toBeInTheDocument();
      expect(within(chill).getByText('Not translated; English applies: GrocMan: {0} item(s) need chilling'))
        .toBeInTheDocument();
      // reset only where a text was changed
      expect(screen.getAllByRole('button', { name: /^Reset / }).map((button) => button.getAttribute('aria-label')))
        .toEqual(['Reset web.nav.shopping in Deutsch']);
    });

  it('D20: hostile texts are shown literally, never as HTML or message syntax', async () => {
    await renderTexts();
    const hostile = row('android.demo.hostile');
    expect(within(hostile).getByText('<b>x</b> @:web.nav.stock {0} | {1} $t')).toBeInTheDocument();
    expect(hostile.querySelector('b')).toBeNull();
  });

  it('W25.1: keyboard only – open with Enter, Escape cancels, Ctrl+Enter saves; the focus comes back', async () => {
    const { server, user, backend } = await renderTexts();
    editButton('web.nav.stock', 'Deutsch').focus();
    await user.keyboard('{Enter}');
    const field = await screen.findByLabelText('Text in Deutsch');
    expect(field).toHaveFocus();
    expect(field).toHaveValue('Bestand');
    await user.type(field, ' halb');
    await user.keyboard('{Escape}');
    await vi.waitFor(() => expect(editButton('web.nav.stock', 'Deutsch')).toHaveFocus());
    expect(within(row('web.nav.stock')).getByText('Bestand')).toBeInTheDocument();
    expect(server.requestsTo('PATCH', TEXTS_PATH)).toHaveLength(0);

    await user.keyboard('{Enter}');
    const again = await screen.findByLabelText('Text in Deutsch');
    expect(again).toHaveValue('Bestand');
    await user.clear(again);
    await user.type(again, 'Vorrat');
    await user.tab(); // leaving the field saves nothing
    expect(server.requestsTo('PATCH', TEXTS_PATH)).toHaveLength(0);
    again.focus();
    await user.keyboard('{Control>}{Enter}{/Control}');
    await vi.waitFor(() => expect(server.requestsTo('PATCH', TEXTS_PATH)).toHaveLength(1));
    expect(await patches(server)).toEqual([{ texts: [{ key: 'web.nav.stock', language: 'de', text: 'Vorrat',
      version: 0 }] }]);
    await vi.waitFor(() => expect(within(row('web.nav.stock')).getByText('Vorrat')).toBeInTheDocument());
    expect(within(row('web.nav.stock')).getByText('Modified')).toBeInTheDocument();
    await vi.waitFor(() => expect(editButton('web.nav.stock', 'Deutsch')).toHaveFocus());
    expect(backend.texts.get('web.nav.stock')?.get('de')?.text).toBe('Vorrat');
  });

  it('W25.1: a missing text is created without version; the buttons save and cancel too', async () => {
    const { server, user } = await renderTexts();
    await user.click(editButton('server.mail.chill', 'Deutsch'));
    const field = await screen.findByLabelText('Text in Deutsch');
    expect(field).toHaveValue('');
    expect(field).toHaveAccessibleDescription('Placeholders that must appear: {0}');
    await user.type(field, 'GrocMan: {{0} kühlen');
    await user.click(within(row('server.mail.chill')).getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(server.requestsTo('PATCH', TEXTS_PATH)).toHaveLength(1));
    expect(await patches(server)).toEqual([{ texts: [{ key: 'server.mail.chill', language: 'de',
      text: 'GrocMan: {0} kühlen' }] }]);
    await vi.waitFor(() => expect(within(row('server.mail.chill')).getByText('GrocMan: {0} kühlen'))
      .toBeInTheDocument());
    await user.click(editButton('web.nav.stock', 'English'));
    await user.click(within(row('web.nav.stock')).getByRole('button', { name: 'Cancel' }));
    expect(screen.queryByLabelText('Text in English')).toBeNull();
  });

  it('Q-I18N-5: placeholders, braces and blank texts are refused before sending, at the cell', async () => {
    const { server, user } = await renderTexts();
    await user.click(editButton('web.list.count', 'Deutsch'));
    const field = await screen.findByLabelText('Text in Deutsch');
    await user.clear(field);
    await user.type(field, 'Einträge');
    await user.keyboard('{Control>}{Enter}{/Control}');
    expect(await within(row('web.list.count')).findByText('Use exactly these placeholders: {0}')).toBeInTheDocument();
    expect(field).toHaveAccessibleDescription(/Use exactly these placeholders: \{0\}/);
    await user.type(field, ' {{1}');
    expect(within(row('web.list.count')).getByText('Use exactly these placeholders: {0}')).toBeInTheDocument();
    await user.clear(field);
    await user.type(field, '{{0} {{x}');
    await user.keyboard('{Control>}{Enter}{/Control}');
    expect(await within(row('web.list.count')).findByText('Curly braces are only allowed as placeholders such as {0}.'))
      .toBeInTheDocument();
    await user.clear(field);
    await user.type(field, '   ');
    await user.keyboard('{Control>}{Enter}{/Control}');
    expect(await within(row('web.list.count')).findByText('Please fill in this field.')).toBeInTheDocument();
    // a text without placeholders takes none
    await user.click(editButton('web.nav.stock', 'Deutsch'));
    const stock = await screen.findByLabelText('Text in Deutsch', { selector: '#text-cell-web-nav-stock-de-field' });
    await user.type(stock, ' {{0}');
    await user.keyboard('{Control>}{Enter}{/Control}');
    expect(await within(row('web.nav.stock')).findByText('This text has no placeholders; remove the curly braces.'))
      .toBeInTheDocument();
    expect(server.requestsTo('PATCH', TEXTS_PATH)).toHaveLength(0);
    // the message goes as soon as the input is right
    await user.clear(field);
    await user.type(field, 'Einträge: {{0}');
    expect(within(row('web.list.count')).queryByRole('alert')).toBeNull();
  });

  it('W25.1: a field error of the server is shown at the cell, the input stays', async () => {
    const { user } = await renderTexts();
    await user.click(editButton('web.nav.stock', 'Deutsch'));
    const field = await screen.findByLabelText('Text in Deutsch');
    await user.type(field, ` ${SERVER_REFUSED}`);
    await user.keyboard('{Control>}{Enter}{/Control}');
    expect(await within(row('web.nav.stock')).findByText('The text contains characters that cannot be stored.'))
      .toBeInTheDocument();
    expect(field).toHaveValue(`Bestand ${SERVER_REFUSED}`);
    expect(field).toHaveFocus();
  });

  it('W25.1, API-C-6: a text changed by someone else meanwhile – 409 shows the current text, nothing is overwritten',
    async () => {
      const { server, user, backend } = await renderTexts();
      await user.click(editButton('web.nav.stock', 'Deutsch'));
      const field = await screen.findByLabelText('Text in Deutsch');
      await user.clear(field);
      await user.type(field, 'Mein Bestand');
      backend.put('web.nav.stock', 'de', 'Lager', 'Bestand', 1); // another user saved meanwhile
      await user.keyboard('{Control>}{Enter}{/Control}');
      expect(await within(row('web.nav.stock')).findByText(
        'Someone else has changed this text in the meantime. Current text: Lager')).toBeInTheDocument();
      expect(backend.texts.get('web.nav.stock')?.get('de')?.text).toBe('Lager');
      expect(field).toHaveValue('Mein Bestand');
      // keep mine: the next save is a deliberate overwrite with the current version
      await user.click(screen.getByRole('button', { name: 'Keep my text and save again' }));
      await user.keyboard('{Control>}{Enter}{/Control}');
      await vi.waitFor(() => expect(backend.texts.get('web.nav.stock')?.get('de')?.text).toBe('Mein Bestand'));
      const sent = await patches(server);
      expect(sent.at(-1)).toEqual({ texts: [{ key: 'web.nav.stock', language: 'de', text: 'Mein Bestand', version: 1 }] });

      // take the current one: the own draft is dropped
      await vi.waitFor(() => expect(editButton('web.nav.stock', 'English')).toBeInTheDocument());
      await user.click(editButton('web.nav.stock', 'English'));
      await user.type(await screen.findByLabelText('Text in English'), ' x');
      backend.put('web.nav.stock', 'en', 'Supplies', 'Stock', 3);
      await user.keyboard('{Control>}{Enter}{/Control}');
      await user.click(await screen.findByRole('button', { name: 'Use the current text' }));
      await vi.waitFor(() => expect(within(row('web.nav.stock')).getByText('Supplies')).toBeInTheDocument());
      expect(screen.queryByLabelText('Text in English')).toBeNull();
    });

  it('W25.2: reset asks with the shipped default, then the text is the default again', async () => {
    const { server, user } = await renderTexts();
    await user.click(screen.getByRole('button', { name: 'Reset web.nav.shopping in Deutsch' }));
    const question = await screen.findByRole('alertdialog');
    expect(within(question).getByText('The text of web.nav.shopping in Deutsch goes back to the shipped default: Einkauf'))
      .toBeInTheDocument();
    await user.click(within(question).getByRole('button', { name: 'Reset' }));
    await vi.waitFor(() => expect(server.requestsTo('POST', `${TEXTS_PATH}/reset`)).toHaveLength(1));
    expect(await server.requestsTo('POST', `${TEXTS_PATH}/reset`)[0]?.json())
      .toEqual({ texts: [{ key: 'web.nav.shopping', language: 'de', version: 0 }] });
    await vi.waitFor(() => expect(within(row('web.nav.shopping')).getByText('Einkauf')).toBeInTheDocument());
    expect(within(row('web.nav.shopping')).queryByText('Modified')).toBeNull();
  });

  it('W25.2: a reset refused because of a change meanwhile says so at the cell', async () => {
    const { user, backend } = await renderTexts();
    backend.put('web.nav.shopping', 'de', 'Laden', 'Einkauf', 4);
    await user.click(screen.getByRole('button', { name: 'Reset web.nav.shopping in Deutsch' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Reset' }));
    expect(await screen.findByText('Someone else has changed this text in the meantime. The table now shows the current '
      + 'state.')).toBeInTheDocument();
    await vi.waitFor(() => expect(within(row('web.nav.shopping')).getByText('Laden')).toBeInTheDocument());
  });

  it('W00.7: open edits stay while paging or filtering, are listed with save and discard; leaving the page asks',
    async () => {
      const { server, user, router } = await renderTexts();
      await user.click(editButton('web.nav.stock', 'Deutsch'));
      await user.type(await screen.findByLabelText('Text in Deutsch'), '!');
      await user.selectOptions(screen.getByLabelText('Surface'), 'Server');
      await vi.waitFor(() => expect(lastQuery(server).get('scope')).toBe('server'), WAIT);
      const pending = await screen.findByRole('region', { name: 'Unsaved changes of texts not shown on this page:' });
      expect(within(pending).getByText('web.nav.stock in Deutsch')).toBeInTheDocument();
      expect(within(pending).getByText('Bestand!')).toBeInTheDocument();
      // back to all: the edit is open in its cell again
      await user.selectOptions(screen.getByLabelText('Surface'), 'All');
      await vi.waitFor(() => expect(screen.getByLabelText('Text in Deutsch')).toHaveValue('Bestand!'), WAIT);
      expect(screen.queryByRole('region', { name: 'Unsaved changes of texts not shown on this page:' })).toBeNull();
      // leaving asks; "keep editing" stays
      void router.push('/');
      const question = await screen.findByRole('alertdialog');
      await user.click(within(question).getByRole('button', { name: 'Keep editing' }));
      await settle();
      expect(router.currentRoute.value.path).toBe('/settings/texts');
      // saved from the list of pending edits
      await user.selectOptions(screen.getByLabelText('Surface'), 'Server');
      const list = await screen.findByRole('region', { name: 'Unsaved changes of texts not shown on this page:' });
      await user.click(within(list).getByRole('button', { name: 'Save web.nav.stock in Deutsch' }));
      await vi.waitFor(() => expect(server.requestsTo('PATCH', TEXTS_PATH)).toHaveLength(1));
      await vi.waitFor(() => expect(screen.queryByRole('region',
        { name: 'Unsaved changes of texts not shown on this page:' })).toBeNull());
      await router.push('/');
      await settle();
      expect(router.currentRoute.value.path).toBe('/');
    });

  it('W00.7: a pending edit can be discarded from the list', async () => {
    const { user } = await renderTexts();
    await user.click(editButton('web.nav.stock', 'Deutsch'));
    await user.type(await screen.findByLabelText('Text in Deutsch'), '!');
    await user.selectOptions(screen.getByLabelText('Surface'), 'Server');
    const list = await screen.findByRole('region', { name: 'Unsaved changes of texts not shown on this page:' });
    await user.click(within(list).getByRole('button', { name: 'Discard web.nav.stock in Deutsch' }));
    expect(screen.queryByRole('region', { name: 'Unsaved changes of texts not shown on this page:' })).toBeNull();
  });

  it('W25.5: a saved text of this page shows at once, without reload; the note names the effect for others',
    async () => {
      const { user, server } = await renderTexts();
      expect(screen.getByText(/Other users see them the next time their texts load/)).toBeInTheDocument();
      expect(screen.getByRole('heading', { level: 1, name: 'Languages & texts' })).toBeInTheDocument();
      await user.click(editButton('web.texts.title', 'English'));
      const field = await screen.findByLabelText('Text in English');
      await user.clear(field);
      await user.type(field, 'Words & tongues');
      await user.keyboard('{Control>}{Enter}{/Control}');
      expect(await screen.findByRole('heading', { level: 1, name: 'Words & tongues' }, WAIT)).toBeInTheDocument();
      const textRequests = server.requestsTo('GET', '/api/v1/i18n/en');
      expect(textRequests.length).toBeGreaterThanOrEqual(2);
      expect(textRequests.at(-1)?.headers.get('If-None-Match')).not.toBeNull();
    });

  it('Q-SEC-7: without SETTINGS_ADMIN the pages say "no access" under their own address', async () => {
    const app = await renderApp('/settings/texts', { user: withPermissions('STOCK_READ'), features: FEATURES });
    expect(await screen.findByRole('heading', { name: 'No access' })).toBeInTheDocument();
    expect(app.server.requestsTo('GET', TEXTS_PATH)).toHaveLength(0);
    await app.router.push('/settings/texts/languages');
    expect(await screen.findByRole('heading', { name: 'No access' })).toBeInTheDocument();
  });

  it('W25: the sub-navigation leads between texts and languages and marks the current page', async () => {
    const { user, router } = await renderTexts();
    const navigation = screen.getByRole('navigation', { name: 'Languages and texts' });
    expect(within(navigation).getByRole('link', { name: 'Texts' })).toHaveAttribute('aria-current', 'page');
    await user.click(within(navigation).getByRole('link', { name: 'Languages' }));
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('settingsTextsLanguages'));
  });
});
