import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { FEATURES } from '@/app/features/registry';
import { downloadText } from '@/shared/list/csv';
import { renderApp, settle } from '@/test/app';
import { onPage, titleShown } from '@/test/events';
import { problemResponse, withPermissions } from '@/test/fakeServer';
import { expectReady } from '@/test/pageActions';
import { installTextsBackend, TEXTS_PATH, type TextsBackend } from '@/test/textsServer';

vi.mock('@/shared/list/csv', async (original) => ({ ...await original<object>(), downloadText: vi.fn() }));

const WAIT = { timeout: 4000 };

async function renderTexts() {
  let backend: TextsBackend | undefined;
  const app = await renderApp('/settings/texts', {
    user: withPermissions('SETTINGS_ADMIN'), features: FEATURES,
    before: (server) => {
      backend = installTextsBackend(server);
    },
  });
  await onPage(() => screen.queryByRole('table', { name: 'Texts' }));
  return { ...app, backend: backend as TextsBackend, user: userEvent.setup({ delay: null }) };
}

async function openImport(user: ReturnType<typeof userEvent.setup>, language: string): Promise<HTMLElement> {
  await user.click(screen.getByRole('button', { name: 'Import' }));
  const dialog = await onPage(() => screen.queryByRole('dialog', { name: 'Import texts' }));
  await user.selectOptions(within(dialog).getByLabelText('Language'), language);
  return dialog;
}

describe('W25.4 export and import', () => {
  it.each([
    ['properties', 'Properties (key=text)', 'texts_de.properties', 'text/plain;charset=UTF-8'],
    ['json', 'JSON (one object)', 'texts_de.json', 'application/json'],
  ])('W25.4: exports German as %s under the server\'s file name, content passed through', async (format, label,
    fileName, mimeType) => {
    const { server, user } = await renderTexts();
    await user.click(screen.getByRole('button', { name: 'Export' }));
    const dialog = await screen.findByRole('dialog', { name: 'Export texts' });
    await user.selectOptions(within(dialog).getByLabelText('Language'), 'de');
    await user.selectOptions(within(dialog).getByLabelText('Format'), label);
    await user.click(within(dialog).getByRole('button', { name: 'Download' }));
    await vi.waitFor(() => expect(downloadText).toHaveBeenCalled());
    const [name, content, type] = vi.mocked(downloadText).mock.calls.at(-1) ?? [];
    expect(name).toBe(fileName);
    expect(type).toBe(mimeType);
    const request = server.requestsTo('GET', `${TEXTS_PATH}/export`).at(-1);
    expect(Object.fromEntries(new URL(request?.url ?? '').searchParams)).toEqual({ language: 'de', format });
    expect(content).toContain(format === 'json' ? '"web.nav.stock": "Bestand"' : 'web.nav.stock=Bestand');
    expect(content).toContain(format === 'json' ? '"server.mail.chill": ""' : 'server.mail.chill=\n');
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
  });

  it('W25.4: a failed export says why in the dialog', async () => {
    const { server, user } = await renderTexts();
    server.on('GET', `${TEXTS_PATH}/export`, () => problemResponse(404, 'LANGUAGE_NOT_FOUND', 'The language is gone.'));
    await user.click(screen.getByRole('button', { name: 'Export' }));
    const dialog = await screen.findByRole('dialog', { name: 'Export texts' });
    await user.click(within(dialog).getByRole('button', { name: 'Download' }));
    expect(await within(dialog).findByText('The language is gone.')).toBeInTheDocument();
  });

  it('W25.4, W25.5: an import shows the server\'s result, and the table and the own texts follow', async () => {
    const { server, user, backend } = await renderTexts();
    const dialog = await openImport(user, 'de');
    // distinct counts, so that each must appear under its own label
    const file = new File(['web.nav.stock=Vorräte\nweb.list.count=Einträge: {0}\nweb.nav.shopping=Einkaufen\n'
      + 'web.texts.title=Sprachen & Texte\nserver.mail.chill=\nandroid.demo.hostile=\n'
      + 'web.gone=x\nweb.gone2=x\nweb.gone3=x\nweb.gone4=x\n'], 'texts_de.properties', { type: 'text/plain' });
    await user.upload(within(dialog).getByLabelText('File'), file);
    expect(within(dialog).getByLabelText('File')).toHaveAccessibleDescription(/at most 2 MiB/);
    await user.click(within(dialog).getByRole('button', { name: 'Import' }));
    expect(await within(dialog).findByText('The file has been imported.')).toBeInTheDocument();
    expect(within(dialog).getByText('Changed or added: 1')).toBeInTheDocument();
    expect(within(dialog).getByText('Unchanged: 3')).toBeInTheDocument();
    expect(within(dialog).getByText('Empty, skipped: 2')).toBeInTheDocument();
    expect(within(dialog).getByText('Unknown keys, ignored: 4')).toBeInTheDocument();
    const [request] = server.requestsTo('POST', `${TEXTS_PATH}/import`);
    expect(new URL(request?.url ?? '').searchParams.get('language')).toBe('de');
    expect(request?.headers.get('Content-Type')).toBe('text/plain;charset=UTF-8');
    expect(new TextDecoder().decode(await request?.arrayBuffer())).toContain('web.nav.stock=Vorräte');
    expect(backend.texts.get('web.nav.stock')?.get('de')?.text).toBe('Vorräte');
    await user.click(within(dialog).getByRole('button', { name: 'Done' }));
    await vi.waitFor(() => expect(screen.getByText('Vorräte')).toBeInTheDocument(), WAIT);
  });

  it('W25.4, W25.5: after an import the page shows its own changed title, without reload', async () => {
    const { user } = await renderTexts();
    const dialog = await openImport(user, 'en');
    await user.upload(within(dialog).getByLabelText('File'), new File(['web.texts.title=Imported words\n'],
      'texts_en.properties', { type: 'text/plain' }));
    await user.click(within(dialog).getByRole('button', { name: 'Import' }));
    expect(await within(dialog).findByText('Changed or added: 1')).toBeInTheDocument();
    expect(await titleShown('Imported words')).toBeInTheDocument();
  });

  it('W25.4, D19: the language comes from the file name or the user, never by default; the dialog says it overwrites',
    async () => {
      const { server, user } = await renderTexts();
      await user.click(screen.getByRole('button', { name: 'Import' }));
      const dialog = await screen.findByRole('dialog', { name: 'Import texts' });
      expect(within(dialog).getByLabelText('Language')).toHaveValue('');
      expect(within(dialog).getByText('The import overwrites the texts of this language that the file contains, '
        + 'including texts someone changed a moment ago.')).toBeInTheDocument();
      await user.upload(within(dialog).getByLabelText('File'), new File(['a=b'], 'translation.properties'));
      await user.click(within(dialog).getByRole('button', { name: 'Import' }));
      expect(await within(dialog).findByText('Please choose the language of the file.')).toBeInTheDocument();
      expect(within(dialog).getByLabelText('Language')).toHaveFocus();
      expect(server.requestsTo('POST', `${TEXTS_PATH}/import`)).toHaveLength(0);
      // an export's name chooses its language, case ignored; an unknown code chooses nothing
      await user.upload(within(dialog).getByLabelText('File'), new File(['a=b'], 'texts_DE.json'));
      expect(within(dialog).getByLabelText('Language')).toHaveValue('de');
      expect(within(dialog).queryByText('Please choose the language of the file.')).toBeNull();
      // a file named otherwise takes back a language that came from a file name
      for (const name of ['texts_xx.json', 'texts_en.txt', 'my_texts_de.properties']) {
        await user.upload(within(dialog).getByLabelText('File'), new File(['a=b'], 'texts_de.json'));
        expect(within(dialog).getByLabelText('Language')).toHaveValue('de');
        await user.upload(within(dialog).getByLabelText('File'), new File(['a=b'], name));
        expect(within(dialog).getByLabelText('Language')).toHaveValue('');
      }
      // a language picked by hand stays
      await user.selectOptions(within(dialog).getByLabelText('Language'), 'en');
      await user.upload(within(dialog).getByLabelText('File'), new File(['a=b'], 'texts_xx.json'));
      expect(within(dialog).getByLabelText('Language')).toHaveValue('en');
    });

  it('W25.4: a lost answer says that the outcome is unknown, and the table shows the current state', async () => {
    const { server, user, backend } = await renderTexts();
    server.on('POST', `${TEXTS_PATH}/import`, async (request) => {
      await backend.importFile(request); // the server applied the file, but the answer is lost
      throw new TypeError('connection reset');
    });
    const dialog = await openImport(user, 'de');
    await user.upload(within(dialog).getByLabelText('File'), new File(['web.nav.stock=Vorräte\n'], 'de.properties'));
    await user.click(within(dialog).getByRole('button', { name: 'Import' }));
    expect(await within(dialog).findByText('The answer of the server did not arrive, so it is unknown whether the file '
      + 'was imported. The table now shows the current state; check it before importing again.')).toBeInTheDocument();
    expect(within(dialog).queryByText(/Nothing was imported/)).toBeNull();
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await vi.waitFor(() => expect(screen.getByText('Vorräte')).toBeInTheDocument(), WAIT);
  });

  it('W25.4: the export dialog can be cancelled; an unexpected failure goes to the global handler', async () => {
    const { user } = await renderTexts();
    await user.click(screen.getByRole('button', { name: 'Export' }));
    let dialog = await screen.findByRole('dialog', { name: 'Export texts' });
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    vi.mocked(downloadText).mockImplementationOnce(() => {
      throw new Error('no download in this browser');
    });
    await user.click(screen.getByRole('button', { name: 'Export' }));
    dialog = await screen.findByRole('dialog', { name: 'Export texts' });
    await user.click(within(dialog).getByRole('button', { name: 'Download' }));
    expect(await screen.findByText('Something went wrong. Please try again.')).toBeInTheDocument();
    expectReady(within(dialog).getByRole('button', { name: 'Download' }));
  });

  it('W25.4: a file with errors is not applied, and the dialog lists every rejected text with its reason', async () => {
    const { server, user, backend } = await renderTexts();
    const dialog = await openImport(user, 'de');
    const file = new File([JSON.stringify({ 'web.nav.stock': 'Vorrat', 'web.list.count': 'Einträge' })], 'texts_de.json',
      { type: 'application/json' });
    await user.upload(within(dialog).getByLabelText('File'), file);
    await user.click(within(dialog).getByRole('button', { name: 'Import' }));
    expect(await within(dialog).findByText(
      'Nothing was imported: one text was rejected. Correct it in the file and import it again.')).toBeInTheDocument();
    expect(within(dialog).getByText('web.list.count: Placeholders must be: 0')).toBeInTheDocument();
    expect(server.requestsTo('POST', `${TEXTS_PATH}/import`)[0]?.headers.get('Content-Type')).toBe('application/json');
    expect(backend.texts.get('web.nav.stock')?.get('de')?.text).toBe('Bestand');

    server.on('POST', `${TEXTS_PATH}/import`, () => problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', {
      errors: [{ field: 'web.list.count', code: 'PLACEHOLDERS', message: 'Placeholders must be: 0' },
        { field: 'web.list.pageOf', code: 'PLACEHOLDERS', message: 'Placeholders must be: 0, 1' }] }));
    await user.click(within(dialog).getByRole('button', { name: 'Import' }));
    expect(await within(dialog).findByText(
      'Nothing was imported: 2 texts were rejected. Correct them in the file and import it again.')).toBeInTheDocument();
  });

  it('M1-W0 (7) W25.4: a language chosen before the file stays; a file named for another one is asked about',
    async () => {
      const { server, user, backend } = await renderTexts();
      await user.click(screen.getByRole('button', { name: 'Import' }));
      const dialog = await screen.findByRole('dialog', { name: 'Import texts' });
      await user.selectOptions(within(dialog).getByLabelText('Language'), 'en');
      await user.upload(within(dialog).getByLabelText('File'), new File(['web.nav.stock=Vorrat (DE)\n'], 'texts_de.properties'));
      expect(within(dialog).getByLabelText('Language')).toHaveValue('en'); // the choice is not overridden
      await user.click(within(dialog).getByRole('button', { name: 'Import' }));
      const question = await screen.findByRole('alertdialog', { name: 'Import into another language?' });
      expect(within(question).getByText('The file name says Deutsch, but you chose English. Import the file into '
        + 'English anyway?')).toBeInTheDocument();
      await user.click(within(question).getByRole('button', { name: 'Cancel' }));
      expect(server.requestsTo('POST', `${TEXTS_PATH}/import`)).toHaveLength(0);
      await user.click(within(dialog).getByRole('button', { name: 'Import' }));
      await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Import anyway' }));
      expect(await within(dialog).findByText('The file has been imported.')).toBeInTheDocument();
      expect(new URL(server.requestsTo('POST', `${TEXTS_PATH}/import`)[0]?.url ?? '').searchParams.get('language'))
        .toBe('en');
      expect(backend.texts.get('web.nav.stock')?.get('en')?.text).toBe('Vorrat (DE)');
    });

  it('M1-W0 (7) W25.4: a file named for another language than the one chosen is imported only after asking',
    async () => {
      const { server, user, backend } = await renderTexts();
      await user.click(screen.getByRole('button', { name: 'Import' }));
      const dialog = await screen.findByRole('dialog', { name: 'Import texts' });
      await user.upload(within(dialog).getByLabelText('File'), new File(['web.nav.stock=Stock (EN)\n'], 'texts_en.properties'));
      expect(within(dialog).getByLabelText('Language')).toHaveValue('en');
      await user.selectOptions(within(dialog).getByLabelText('Language'), 'de');
      await user.click(within(dialog).getByRole('button', { name: 'Import' }));
      let question = await screen.findByRole('alertdialog', { name: 'Import into another language?' });
      expect(within(question).getByText('The file name says English, but you chose Deutsch. Import the file into '
        + 'Deutsch anyway?')).toBeInTheDocument();
      await user.keyboard('{Escape}');
      await vi.waitFor(() => expect(screen.queryByRole('alertdialog')).toBeNull());
      expect(server.requestsTo('POST', `${TEXTS_PATH}/import`)).toHaveLength(0);

      await user.click(within(dialog).getByRole('button', { name: 'Import' }));
      question = await screen.findByRole('alertdialog', { name: 'Import into another language?' });
      await user.click(within(question).getByRole('button', { name: 'Cancel' }));
      expect(server.requestsTo('POST', `${TEXTS_PATH}/import`)).toHaveLength(0);

      await user.click(within(dialog).getByRole('button', { name: 'Import' }));
      question = await screen.findByRole('alertdialog', { name: 'Import into another language?' });
      await user.click(within(question).getByRole('button', { name: 'Import anyway' }));
      expect(await within(dialog).findByText('The file has been imported.')).toBeInTheDocument();
      expect(new URL(server.requestsTo('POST', `${TEXTS_PATH}/import`)[0]?.url ?? '').searchParams.get('language'))
        .toBe('de');
      expect(backend.texts.get('web.nav.stock')?.get('de')?.text).toBe('Stock (EN)');
    });

  it('W25.4: an unreadable file is named at the file field; a too large one is not sent; a file is required',
    async () => {
      const { server, user } = await renderTexts();
      const dialog = await openImport(user, 'de');
      await user.click(within(dialog).getByRole('button', { name: 'Import' }));
      expect(await within(dialog).findByText('Please choose a file.')).toBeInTheDocument();
      await user.upload(within(dialog).getByLabelText('File'), new File(['{ broken'], 'texts_de.json',
        { type: 'application/json' }));
      await user.click(within(dialog).getByRole('button', { name: 'Import' }));
      expect(await within(dialog).findByText('The file cannot be read.')).toBeInTheDocument();
      expect(within(dialog).getByText('Nothing was imported.')).toBeInTheDocument();
      const large = new File(['x'], 'texts_de.properties', { type: 'text/plain' });
      Object.defineProperty(large, 'size', { value: 3 * 1024 * 1024 });
      await user.upload(within(dialog).getByLabelText('File'), large);
      await user.click(within(dialog).getByRole('button', { name: 'Import' }));
      expect(await within(dialog).findByText('The file is larger than 2 MiB.')).toBeInTheDocument();
      expect(server.requestsTo('POST', `${TEXTS_PATH}/import`)).toHaveLength(1);
    });

  it('W25.4: a refusal without field errors (wrong type, too large) shows the server\'s detail', async () => {
    const { server, user } = await renderTexts();
    server.on('POST', `${TEXTS_PATH}/import`, () => problemResponse(413, 'PAYLOAD_TOO_LARGE', 'The file is too large.'));
    const dialog = await openImport(user, 'en');
    await user.upload(within(dialog).getByLabelText('File'), new File(['a=b'], 'a.properties'));
    await user.click(within(dialog).getByRole('button', { name: 'Import' }));
    expect(await within(dialog).findByText('Nothing was imported. The file is too large.')).toBeInTheDocument();
  });

  it('M1-W0b (D) Q-I18N-3, W25.4: the messages of both dialogs follow a language switch', async () => {
    const { server, user, language } = await renderTexts();
    const speak = async (code: 'de' | 'en') => { // a dialog covers the switcher: the language changes in another tab
      server.user = { ...withPermissions('SETTINGS_ADMIN'), language: code };
      await language.adoptUser(server.user);
    };
    server.on('GET', `${TEXTS_PATH}/export`, () => problemResponse(404, 'LANGUAGE_NOT_FOUND', 'The language is gone.'));
    await user.click(screen.getByRole('button', { name: 'Export' }));
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Download' }));
    expect(await screen.findByText('The language is gone.')).toBeInTheDocument();
    await speak('de');
    const again = 'Die Begründung des Servers liegt in dieser Sprache nicht vor. Bitte versuchen Sie es erneut, um sie zu sehen.';
    await vi.waitFor(() => expect(screen.getByText(again)).toBeInTheDocument());
    expect(screen.queryByText('The language is gone.')).toBeNull();
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Abbrechen' }));

    await speak('en');
    await vi.waitFor(() => expect(screen.getByRole('button', { name: 'Import' })).toBeInTheDocument());
    const dialog = await openImport(user, 'de');
    await user.click(within(dialog).getByRole('button', { name: 'Import' }));
    expect(await within(dialog).findByText('Please choose a file.')).toBeInTheDocument();
    await user.upload(within(dialog).getByLabelText(/File/), new File(['web.nav.stock={5}\nweb.nav.shopping={7}'],
      'de.properties', { type: 'text/plain' }));
    await user.click(within(dialog).getByRole('button', { name: 'Import' }));
    expect(await within(dialog).findAllByText(/Placeholders must be/)).toHaveLength(2);
    await speak('de');
    await vi.waitFor(() => expect(within(dialog).queryByText(/Placeholders must be/)).toBeNull());
    expect(within(dialog).getByText(again)).toBeInTheDocument();
    expect(within(dialog).getAllByRole('listitem').map((item) => item.textContent.trim()))
      .toEqual(['web.nav.stock', 'web.nav.shopping']);
  });

  it('M1-W0b (C2) W00.7, Q-UX-1: after a refused export or import the message has the focus, and Escape closes',
    async () => {
      const { server, user } = await renderTexts();
      server.on('GET', `${TEXTS_PATH}/export`, () => problemResponse(422, 'RULE', 'Not possible now.'));
      server.on('POST', `${TEXTS_PATH}/import`, () => problemResponse(422, 'RULE', 'Not possible now.'));
      await user.click(screen.getByRole('button', { name: 'Export' }));
      const exporting = await screen.findByRole('dialog', { name: 'Export texts' });
      await user.click(within(exporting).getByRole('button', { name: 'Download' }));
      await within(exporting).findByText('Not possible now.');
      await vi.waitFor(() => expect(document.getElementById('texts-export-message')).toHaveFocus());
      await user.keyboard('{Escape}');
      await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());

      const importing = await openImport(user, 'de');
      await user.upload(within(importing).getByLabelText('File'), new File(['a=b'], 'de.properties'));
      await user.click(within(importing).getByRole('button', { name: 'Import' }));
      await within(importing).findByText(/Not possible now\./);
      await vi.waitFor(() => expect(document.getElementById('texts-import-message')).toHaveFocus());
      await user.keyboard('{Escape}');
      await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    });

  it('M1-W0b (C1) W00.7, W25.4: the import does not close while it runs, so a late refusal is seen', async () => {
    const { server, user } = await renderTexts();
    let answer: () => void = () => undefined;
    server.on('POST', `${TEXTS_PATH}/import`, () => new Promise<Response>((resolve) => {
      answer = () => resolve(problemResponse(422, 'RULE', 'Not possible now.'));
    }));
    const dialog = await openImport(user, 'de');
    await user.upload(within(dialog).getByLabelText('File'), new File(['a=b'], 'de.properties'));
    await user.click(within(dialog).getByRole('button', { name: 'Import' }));
    await vi.waitFor(() => expect(server.requestsTo('POST', `${TEXTS_PATH}/import`)).toHaveLength(1));
    await user.click(within(dialog).getByRole('button', { name: 'Close dialog' }));
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await user.keyboard('{Escape}');
    await settle();
    expect(dialog).toBeInTheDocument();
    expect(server.requestsTo('POST', `${TEXTS_PATH}/import`)[0]?.signal.aborted).toBe(false);
    answer();
    expect(await within(dialog).findByText(/Not possible now\./)).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
  });

  it('M1-W0b (N6) W25.4: "cancel", the close button and Escape abort a running export and close; nothing is said',
    async () => {
      const { server, user, notices } = await renderTexts();
      vi.mocked(downloadText).mockClear();
      server.on('GET', `${TEXTS_PATH}/export`, (request) => new Promise<Response>((_, reject) => {
        request.signal.addEventListener('abort', () => reject(new DOMException('aborted', 'AbortError')));
      }));
      const ways = [(dialog: HTMLElement) => user.click(within(dialog).getByRole('button', { name: 'Cancel' })),
        (dialog: HTMLElement) => user.click(within(dialog).getByRole('button', { name: 'Close dialog' })),
        async (dialog: HTMLElement) => {
          within(dialog).getByLabelText('Format').focus();
          await user.keyboard('{Escape}');
        }];
      for (const [index, leave] of ways.entries()) {
        await user.click(screen.getByRole('button', { name: 'Export' }));
        const dialog = await screen.findByRole('dialog', { name: 'Export texts' });
        await user.click(within(dialog).getByRole('button', { name: 'Download' }));
        await vi.waitFor(() => expect(server.requestsTo('GET', `${TEXTS_PATH}/export`)).toHaveLength(index + 1));
        await leave(dialog);
        await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
        expect(server.requestsTo('GET', `${TEXTS_PATH}/export`)[index]?.signal.aborted).toBe(true);
        await settle();
        expect(screen.getByRole('button', { name: 'Export' })).toHaveFocus();
      }
      expect(downloadText).not.toHaveBeenCalled();
      expect(notices.notices).toEqual([]);
    });
});
