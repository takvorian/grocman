import { fireEvent, screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { FEATURES } from '@/app/features/registry';
import { renderApp, settle, type AppOptions } from '@/test/app';
import { jsonResponse, problemResponse, withPermissions, type FakeServer } from '@/test/fakeServer';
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

/** Holds every save until the returned release is called (a slow server). */
function holdSaves(server: FakeServer, backend: TextsBackend): () => void {
  const waiting: (() => void)[] = [];
  server.on('PATCH', TEXTS_PATH, async (request) => {
    await new Promise<void>((resolve) => {
      waiting.push(resolve);
    });
    return backend.save(request);
  });
  return () => waiting.splice(0).forEach((resolve) => {
    resolve();
  });
}

/** Switches the language in the header, as the user does. */
function languageSwitch(server: FakeServer, user: ReturnType<typeof userEvent.setup>):
  (name: 'Deutsch' | 'English') => Promise<void> {
  server.on('PATCH', '/api/v1/me', async (request) => {
    const { language } = await request.json() as { language: string };
    server.user = { ...withPermissions('SETTINGS_ADMIN'), language, version: (server.user?.version ?? 0) + 1 };
    return jsonResponse(server.user);
  });
  return async (name) => {
    await user.click(screen.getByRole('radio', { name }));
    await screen.findByRole('heading', { level: 1,
      name: name === 'Deutsch' ? 'Sprachen & Texte' : 'Languages & texts' });
  };
}

function textField(key: string, language: string): HTMLElement {
  return screen.getByRole('textbox', { name: `Text of ${key} in ${language}` });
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

  it('W25.1: a long key breaks after its dots', async () => {
    await renderTexts();
    const key = screen.getByRole('rowheader', { name: 'android.demo.hostile' });
    expect(key.querySelectorAll('wbr')).toHaveLength(2);
    expect(key.textContent.trim()).toBe('android.demo.hostile');
  });

  it('W25.1: search, surface, area and "only missing"/"only changed" become the API filters', async () => {
    const { server, user } = await renderTexts();
    await user.selectOptions(screen.getByLabelText('Surface'), 'Server');
    await vi.waitFor(() => expect(lastQuery(server).get('scope')).toBe('server'), WAIT);
    await vi.waitFor(() => expect(screen.getAllByRole('rowheader').map((head) => head.textContent.trim()))
      .toEqual(['server.mail.chill']), WAIT);
    await user.selectOptions(screen.getByLabelText('Surface'), 'All');
    // two switches: each is sent as true or not at all (W25.1, sketch W25)
    await user.selectOptions(screen.getByLabelText('Missing texts'), 'Only missing');
    await vi.waitFor(() => expect(lastQuery(server).get('missing')).toBe('true'), WAIT);
    expect(lastQuery(server).has('modified')).toBe(false);
    await vi.waitFor(() => expect(screen.getAllByRole('rowheader').map((head) => head.textContent.trim()))
      .toEqual(['android.demo.hostile', 'server.mail.chill']), WAIT);
    await user.selectOptions(screen.getByLabelText('Changed texts'), 'Only changed');
    await vi.waitFor(() => expect(lastQuery(server).get('modified')).toBe('true'), WAIT);
    expect(lastQuery(server).get('missing')).toBe('true');
    await user.selectOptions(screen.getByLabelText('Missing texts'), 'All');
    await vi.waitFor(() => expect(lastQuery(server).has('missing')).toBe(false), WAIT);
    await vi.waitFor(() => expect(screen.getAllByRole('rowheader').map((head) => head.textContent.trim()))
      .toEqual(['web.nav.shopping']), WAIT);
    await user.selectOptions(screen.getByLabelText('Changed texts'), 'All');
    expect(screen.getByLabelText('Missing texts').querySelectorAll('option')).toHaveLength(2);
    await user.selectOptions(screen.getByLabelText('Area'), 'nav');
    await vi.waitFor(() => expect(lastQuery(server).get('area')).toBe('nav'), WAIT);
    await user.type(screen.getByLabelText('Search in key and text'), 'Bestand');
    await vi.waitFor(() => expect(lastQuery(server).get('search')).toBe('Bestand'), WAIT);
    await vi.waitFor(() => expect(screen.getAllByRole('rowheader').map((head) => head.textContent.trim()))
      .toEqual(['web.nav.stock']), WAIT);
  });

  it('M1-W0b (A2) W25, W25.1: the areas come from the server, each once, and only those of the chosen surface', async () => {
    const { user, server } = await renderTexts({ setUp: (backend) => {
      backend.put('android.nav.stock', 'en', 'Stock', 'Stock');
    } });
    const areas = () => [...screen.getByLabelText('Area').querySelectorAll('option')]
      .map((option) => option.textContent.trim());
    await vi.waitFor(() => expect(areas()).toEqual(['All', 'demo', 'list', 'mail', 'nav', 'texts']), WAIT);
    expect(server.requestsTo('GET', `${TEXTS_PATH}/areas`)).toHaveLength(1);
    await user.selectOptions(screen.getByLabelText('Area'), 'texts');
    await vi.waitFor(() => expect(lastQuery(server).get('area')).toBe('texts'), WAIT);
    await user.selectOptions(screen.getByLabelText('Surface'), 'App');
    await vi.waitFor(() => expect(areas()).toEqual(['All', 'demo', 'nav']), WAIT);
    // an area the surface does not have is taken back, not sent
    await vi.waitFor(() => expect(lastQuery(server).has('area')).toBe(false), WAIT);
    expect(lastQuery(server).get('scope')).toBe('android');
  });

  it('M1-W0b (D) Q-I18N-3, W25.2: why a reset failed follows a language switch', async () => {
    const { user, server } = await renderTexts();
    server.on('POST', `${TEXTS_PATH}/reset`, () => problemResponse(422, 'RULE', 'An English reason.'));
    await user.click(screen.getByRole('button', { name: 'Reset web.nav.shopping in Deutsch' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Reset' }));
    expect(await screen.findByText('An English reason.')).toBeInTheDocument();
    await languageSwitch(server, user)('Deutsch');
    expect(screen.queryByText('An English reason.')).toBeNull();
    expect(screen.getByText('Die Begründung des Servers liegt in dieser Sprache nicht vor. Bitte versuchen Sie es erneut, um sie zu sehen.')).toBeInTheDocument();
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
    const field = await screen.findByLabelText('Text of web.nav.stock in Deutsch');
    expect(field).toHaveFocus();
    expect(field).toHaveValue('Bestand');
    await user.keyboard('{Escape}'); // unchanged: closes at once
    await vi.waitFor(() => expect(editButton('web.nav.stock', 'Deutsch')).toHaveFocus());
    expect(screen.queryByRole('alertdialog')).toBeNull();
    await user.keyboard('{Enter}');
    await user.type(await screen.findByLabelText('Text of web.nav.stock in Deutsch'), ' halb');
    await user.keyboard('{Escape}'); // changed: asks first
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Discard changes' }));
    await vi.waitFor(() => expect(editButton('web.nav.stock', 'Deutsch')).toHaveFocus());
    expect(within(row('web.nav.stock')).getByText('Bestand')).toBeInTheDocument();
    expect(server.requestsTo('PATCH', TEXTS_PATH)).toHaveLength(0);

    await user.keyboard('{Enter}');
    const again = await screen.findByLabelText('Text of web.nav.stock in Deutsch');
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
    const field = await screen.findByLabelText('Text of server.mail.chill in Deutsch');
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
    expect(screen.queryByLabelText('Text of web.nav.stock in English')).toBeNull();
  });

  it('Q-I18N-5: placeholders, braces and blank texts are refused before sending, at the cell', async () => {
    const { server, user } = await renderTexts();
    await user.click(editButton('web.list.count', 'Deutsch'));
    const field = await screen.findByLabelText('Text of web.list.count in Deutsch');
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
    const stock = await screen.findByLabelText('Text of web.nav.stock in Deutsch');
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
    const field = await screen.findByLabelText('Text of web.nav.stock in Deutsch');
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
      const field = await screen.findByLabelText('Text of web.nav.stock in Deutsch');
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
      await user.type(await screen.findByLabelText('Text of web.nav.stock in English'), ' x');
      backend.put('web.nav.stock', 'en', 'Supplies', 'Stock', 3);
      await user.keyboard('{Control>}{Enter}{/Control}');
      await user.click(await screen.findByRole('button', { name: 'Use the current text' }));
      await vi.waitFor(() => expect(within(row('web.nav.stock')).getByText('Supplies')).toBeInTheDocument());
      expect(screen.queryByLabelText('Text of web.nav.stock in English')).toBeNull();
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
      await user.type(await screen.findByLabelText('Text of web.nav.stock in Deutsch'), '!');
      await user.selectOptions(screen.getByLabelText('Surface'), 'Server');
      await vi.waitFor(() => expect(lastQuery(server).get('scope')).toBe('server'), WAIT);
      const pending = await screen.findByRole('region', { name: 'Unsaved changes of texts not shown on this page:' });
      expect(within(pending).getByText('web.nav.stock in Deutsch')).toBeInTheDocument();
      expect(within(pending).getByText('Bestand!')).toBeInTheDocument();
      // back to all: the edit is open in its cell again
      await user.selectOptions(screen.getByLabelText('Surface'), 'All');
      await vi.waitFor(() => expect(screen.getByLabelText('Text of web.nav.stock in Deutsch')).toHaveValue('Bestand!'), WAIT);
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
    await user.type(await screen.findByLabelText('Text of web.nav.stock in Deutsch'), '!');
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
      const languageRequests = server.requestsTo('GET', '/api/v1/i18n/languages').length;
      const textRequests = server.requestsTo('GET', '/api/v1/i18n/en').length;
      await user.click(editButton('web.texts.title', 'English'));
      const field = await screen.findByLabelText('Text of web.texts.title in English');
      await user.clear(field);
      await user.type(field, 'Words & tongues');
      await user.keyboard('{Control>}{Enter}{/Control}');
      expect(await screen.findByRole('heading', { level: 1, name: 'Words & tongues' }, WAIT)).toBeInTheDocument();
      // a text change reloads the texts (conditionally), not the languages
      const after = server.requestsTo('GET', '/api/v1/i18n/en');
      expect(after).toHaveLength(textRequests + 1);
      expect(after.at(-1)?.headers.get('If-None-Match')).not.toBeNull();
      expect(server.requestsTo('GET', '/api/v1/i18n/languages')).toHaveLength(languageRequests);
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

describe('W25 text table: editing while the server answers', () => {
  it('W25.1: while a save runs the field is read-only and keeps the focus; nothing typed meanwhile is lost', async () => {
    const { server, user, backend } = await renderTexts();
    const release = holdSaves(server, backend);
    await user.click(editButton('web.nav.stock', 'Deutsch'));
    const field = textField('web.nav.stock', 'Deutsch');
    await user.clear(field);
    await user.type(field, 'Texte A');
    await user.keyboard('{Control>}{Enter}{/Control}');
    await vi.waitFor(() => expect(server.requestsTo('PATCH', TEXTS_PATH)).toHaveLength(1));
    expect(field).toHaveAttribute('readonly');
    expect(field).toHaveAttribute('aria-busy', 'true');
    expect(field).toHaveFocus();
    await user.type(field, ' und mehr');
    expect(field).toHaveValue('Texte A');
    // second line of defence: a draft that changed anyway (here set directly) stays open on top of the saved state
    await fireEvent.update(field, 'Texte A und mehr');
    release();
    await vi.waitFor(() => expect(backend.texts.get('web.nav.stock')?.get('de')?.text).toBe('Texte A'));
    await vi.waitFor(() => expect(field).not.toHaveAttribute('readonly'));
    expect(textField('web.nav.stock', 'Deutsch')).toHaveValue('Texte A und mehr');
    field.focus();
    await user.keyboard('{Control>}{Enter}{/Control}');
    await vi.waitFor(() => expect(server.requestsTo('PATCH', TEXTS_PATH)).toHaveLength(2));
    release();
    await vi.waitFor(() => expect(backend.texts.get('web.nav.stock')?.get('de')?.text).toBe('Texte A und mehr'));
    expect((await patches(server)).at(-1)).toEqual({ texts: [{ key: 'web.nav.stock', language: 'de',
      text: 'Texte A und mehr', version: 1 }] });
  });

  it('W00.7: leaving while a save runs waits for its answer and asks nothing once it is saved', async () => {
    const { server, user, backend, router } = await renderTexts();
    const release = holdSaves(server, backend);
    await user.click(editButton('web.nav.stock', 'Deutsch'));
    await user.type(textField('web.nav.stock', 'Deutsch'), '!');
    await user.keyboard('{Control>}{Enter}{/Control}');
    await vi.waitFor(() => expect(server.requestsTo('PATCH', TEXTS_PATH)).toHaveLength(1));
    const leaving = router.push('/');
    await settle();
    expect(screen.queryByRole('alertdialog')).toBeNull();
    expect(router.currentRoute.value.path).toBe('/settings/texts');
    release();
    await leaving;
    expect(router.currentRoute.value.path).toBe('/');
    expect(screen.queryByRole('alertdialog')).toBeNull();
    expect(backend.texts.get('web.nav.stock')?.get('de')?.text).toBe('Bestand!');
  });

  it('M1-W0 (6) Q-I18N-3: the own and the server\'s messages of a cell follow a language switch, there and back', async () => {
    const { server, user } = await renderTexts();
    const switchTo = languageSwitch(server, user);
    const german = (): HTMLElement => screen.getByRole('textbox', { name: /web\.nav\.stock/ });

    await user.click(editButton('web.nav.stock', 'Deutsch'));
    await user.clear(german());
    await user.keyboard('{Control>}{Enter}{/Control}');
    await vi.waitFor(() => expect(german()).toHaveAccessibleDescription(/Please fill in this field\./));
    await switchTo('Deutsch');
    expect(german()).toHaveAccessibleDescription(/Bitte füllen Sie dieses Feld aus\./);
    await switchTo('English');
    expect(german()).toHaveAccessibleDescription(/Please fill in this field\./);

    await user.type(german(), SERVER_REFUSED);
    await user.keyboard('{Control>}{Enter}{/Control}');
    await vi.waitFor(() => expect(german()).toHaveAccessibleDescription(/The text contains characters/));
    await switchTo('Deutsch');
    expect(german()).toHaveAttribute('aria-invalid', 'true');
    expect(german()).toHaveAccessibleDescription(/Bitte prüfen Sie diese Eingabe und speichern Sie erneut\./);
    expect(screen.queryByText(/The text contains characters/)).toBeNull();
    await switchTo('English');
    expect(german()).toHaveAccessibleDescription(/The text contains characters/);
  });

  it('M1-W0 (6) Q-I18N-3: a switch while a cell is saved: its message is in the language the save was sent in',
    async () => {
      const { server, user, backend } = await renderTexts();
      const switchTo = languageSwitch(server, user);
      const release = holdSaves(server, backend);
      const german = (): HTMLElement => screen.getByRole('textbox', { name: /web\.nav\.stock/ });
      await user.click(editButton('web.nav.stock', 'Deutsch'));
      await user.type(german(), SERVER_REFUSED);
      await user.keyboard('{Control>}{Enter}{/Control}');
      await vi.waitFor(() => expect(server.requestsTo('PATCH', TEXTS_PATH)).toHaveLength(1));
      await switchTo('Deutsch');
      release();
      await vi.waitFor(() => expect(german())
        .toHaveAccessibleDescription(/Bitte prüfen Sie diese Eingabe und speichern Sie erneut\./));
      expect(screen.queryByText(/The text contains characters/)).toBeNull();
      await switchTo('English');
      expect(german()).toHaveAccessibleDescription(/The text contains characters/);
    });

  it('W00.7: leaving while a save runs that is then refused asks about the text that really was not saved',
    async () => {
      const { server, user, backend, router } = await renderTexts();
      const release = holdSaves(server, backend);
      await user.click(editButton('web.nav.stock', 'Deutsch'));
      await user.type(textField('web.nav.stock', 'Deutsch'), ` ${SERVER_REFUSED}`);
      await user.keyboard('{Control>}{Enter}{/Control}');
      await vi.waitFor(() => expect(server.requestsTo('PATCH', TEXTS_PATH)).toHaveLength(1));
      const leaving = router.push('/');
      await settle();
      expect(screen.queryByRole('alertdialog')).toBeNull();
      release();
      await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Keep editing' }));
      await leaving;
      expect(router.currentRoute.value.path).toBe('/settings/texts');
      expect(textField('web.nav.stock', 'Deutsch')).toHaveValue(`Bestand ${SERVER_REFUSED}`);
    });

  it('W00.7: signing out while a save runs asks nothing; the text is saved and the user signed out', async () => {
    const { server, user, backend, router } = await renderTexts();
    const release = holdSaves(server, backend);
    await user.click(editButton('web.nav.stock', 'Deutsch'));
    await user.type(textField('web.nav.stock', 'Deutsch'), '!');
    await user.keyboard('{Control>}{Enter}{/Control}');
    await vi.waitFor(() => expect(server.requestsTo('PATCH', TEXTS_PATH)).toHaveLength(1));
    await user.click(screen.getByRole('button', { name: /^User menu of / }));
    await user.click(within(await screen.findByRole('menuitem', { name: 'Sign out' })).getByText('Sign out'));
    await settle();
    expect(screen.queryByRole('alertdialog')).toBeNull();
    release();
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('login'), WAIT);
    expect(screen.queryByRole('alertdialog')).toBeNull();
    expect(backend.texts.get('web.nav.stock')?.get('de')?.text).toBe('Bestand!');
  });

  it('W00.7: signing out while a save runs that is then refused asks honestly; "keep editing" stays', async () => {
    const { server, user, backend, router } = await renderTexts();
    const release = holdSaves(server, backend);
    await user.click(editButton('web.nav.stock', 'Deutsch'));
    await user.type(textField('web.nav.stock', 'Deutsch'), ` ${SERVER_REFUSED}`);
    await user.keyboard('{Control>}{Enter}{/Control}');
    await vi.waitFor(() => expect(server.requestsTo('PATCH', TEXTS_PATH)).toHaveLength(1));
    await user.click(screen.getByRole('button', { name: /^User menu of / }));
    await user.click(within(await screen.findByRole('menuitem', { name: 'Sign out' })).getByText('Sign out'));
    await settle();
    expect(screen.queryByRole('alertdialog')).toBeNull();
    release();
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Keep editing' }));
    await settle();
    expect(router.currentRoute.value.path).toBe('/settings/texts');
    expect(textField('web.nav.stock', 'Deutsch')).toHaveValue(`Bestand ${SERVER_REFUSED}`);
  });

  it('W25.1, API-C-6: a missing text filled by someone else meanwhile is a conflict, not a dead end', async () => {
    const { server, user, backend } = await renderTexts();
    await user.click(editButton('server.mail.chill', 'Deutsch'));
    await user.type(textField('server.mail.chill', 'Deutsch'), 'Mein {{0}');
    backend.put('server.mail.chill', 'de', 'Kühlen: {0}', undefined, 0); // filled by another user
    await user.keyboard('{Control>}{Enter}{/Control}');
    const take = await screen.findByRole('button', { name: 'Use the current text' });
    expect(within(row('server.mail.chill')).getByText(
      'Someone else has changed this text in the meantime. Current text: Kühlen: {0}')).toBeInTheDocument();
    await vi.waitFor(() => expect(take).toHaveFocus());
    expect(within(row('server.mail.chill')).queryByText('A value is required.')).toBeNull();
    await user.click(screen.getByRole('button', { name: 'Keep my text and save again' }));
    await vi.waitFor(() => expect(textField('server.mail.chill', 'Deutsch')).toHaveFocus());
    await user.keyboard('{Control>}{Enter}{/Control}');
    await vi.waitFor(() => expect(backend.texts.get('server.mail.chill')?.get('de')?.text).toBe('Mein {0}'));
    expect((await patches(server)).at(-1)).toEqual({ texts: [{ key: 'server.mail.chill', language: 'de',
      text: 'Mein {0}', version: 0 }] });
  });

  it('W00.7: Escape and Ctrl+Enter that belong to an input method are left alone', async () => {
    const { server, user } = await renderTexts();
    await user.click(editButton('web.nav.stock', 'Deutsch'));
    const field = textField('web.nav.stock', 'Deutsch');
    await user.type(field, 'x');
    await fireEvent.keyDown(field, { key: 'Escape', isComposing: true });
    await fireEvent.keyDown(field, { key: 'Enter', ctrlKey: true, isComposing: true });
    await settle();
    expect(screen.queryByRole('alertdialog')).toBeNull();
    expect(textField('web.nav.stock', 'Deutsch')).toHaveValue('Bestandx');
    expect(server.requestsTo('PATCH', TEXTS_PATH)).toHaveLength(0);
    // a changed text: Escape asks, "keep editing" keeps the draft
    await user.keyboard('{Escape}');
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Keep editing' }));
    expect(textField('web.nav.stock', 'Deutsch')).toHaveValue('Bestandx');
  });

  it('W25.1: open editors are named with key and language and carry the language of their text', async () => {
    const { user } = await renderTexts();
    await user.click(editButton('web.nav.stock', 'English'));
    await user.click(editButton('web.nav.stock', 'Deutsch'));
    await user.click(editButton('web.list.count', 'Deutsch'));
    expect(textField('web.nav.stock', 'English')).toHaveAttribute('lang', 'en');
    expect(textField('web.nav.stock', 'Deutsch')).toHaveAttribute('lang', 'de');
    expect(textField('web.list.count', 'Deutsch')).toHaveValue('Einträge: {0}');
    expect(within(row('web.nav.shopping')).getByText('Einkaufen')).toHaveAttribute('lang', 'de');
  });

  it('Q-I18N-5: a text longer than 4,000 characters is reported, not cut', async () => {
    const { server, user } = await renderTexts();
    await user.click(editButton('web.nav.stock', 'Deutsch'));
    const field = textField('web.nav.stock', 'Deutsch');
    expect(field).not.toHaveAttribute('maxlength');
    await fireEvent.update(field, 'x'.repeat(4001));
    field.focus();
    await user.keyboard('{Control>}{Enter}{/Control}');
    expect(await within(row('web.nav.stock')).findByText('At most 4,000 characters are allowed.')).toBeInTheDocument();
    expect(field).toHaveValue('x'.repeat(4001));
    expect(server.requestsTo('PATCH', TEXTS_PATH)).toHaveLength(0);
  });

  it('W25.2, W25.5: after a reset the page shows the shipped text of its own title again, without reload', async () => {
    const { user } = await renderTexts({ setUp: (backend) => {
      backend.put('web.texts.title', 'en', 'Our words', 'Languages & texts');
    } });
    expect(await screen.findByRole('heading', { level: 1, name: 'Our words' })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Reset web.texts.title in English' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Reset' }));
    expect(await screen.findByRole('heading', { level: 1, name: 'Languages & texts' }, WAIT)).toBeInTheDocument();
  });
});
