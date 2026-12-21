import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { FEATURES } from '@/app/features/registry';
import { renderApp, type AppOptions } from '@/test/app';
import { jsonResponse, withPermissions } from '@/test/fakeServer';
import { installTextsBackend, type TextsBackend } from '@/test/textsServer';

const WAIT = { timeout: 4000 };

async function renderLanguages(options: AppOptions = {}, setUp?: (backend: TextsBackend) => void) {
  let backend: TextsBackend | undefined;
  const app = await renderApp('/settings/texts/languages', {
    user: withPermissions('SETTINGS_ADMIN'), features: FEATURES, ...options,
    before: (server) => {
      backend = installTextsBackend(server);
      setUp?.(backend);
    },
  });
  await screen.findByRole('table', { name: /^(Languages|Sprachen)$/ }, WAIT);
  await vi.waitFor(() => expect(screen.getAllByRole('rowheader').length).toBeGreaterThanOrEqual(2), WAIT);
  return { ...app, backend: backend as TextsBackend, user: userEvent.setup({ delay: null }) };
}

function row(code: string): HTMLElement {
  return screen.getAllByRole('rowheader').find((head) => head.textContent.trim().startsWith(code))
    ?.closest('tr') as HTMLElement;
}

async function chooseAction(user: ReturnType<typeof userEvent.setup>, code: string, action: string): Promise<void> {
  await user.click(within(row(code)).getByRole('button', { name: /^(Actions for|Aktionen für) / }));
  const item = await screen.findByRole('menuitem', { name: action });
  await user.click(within(item).getByText(action));
}

describe('W25.3 languages', () => {
  it('W25.3: code, name, active, default and the progress in percent', async () => {
    await renderLanguages();
    expect(screen.getAllByRole('columnheader').map((head) => head.textContent.trim()))
      .toEqual(['Code', 'Name', 'Active', 'Default language', 'Translated', 'Actions']);
    const german = row('de');
    expect(within(german).getByText('Deutsch')).toBeInTheDocument();
    // 4 of 6 keys have a German text
    expect(within(german).getByRole('progressbar', { name: 'Translated texts of Deutsch' })).toHaveAttribute('value', '66');
    expect(within(german).getByText('66 %', { selector: '.ui-progress__text' })).toBeInTheDocument();
    expect(within(row('en')).getByText('Fallback')).toBeInTheDocument();
    expect(within(row('en')).getByText('Default')).toBeInTheDocument();
  });

  it('W25.3: a language is added (code checked first); the switcher offers it at once, without reload', async () => {
    const { server, user, language } = await renderLanguages();
    await user.click(screen.getByRole('button', { name: 'Add language' }));
    const dialog = await screen.findByRole('dialog', { name: 'Add language' });
    await user.type(within(dialog).getByLabelText('Code'), 'french');
    await user.type(within(dialog).getByLabelText('Name'), 'Français');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    expect(await within(dialog).findByText('Please enter a language code such as fr, pt-BR or es-419.'))
      .toBeInTheDocument();
    expect(server.requestsTo('POST', '/api/v1/i18n/languages')).toHaveLength(0);
    await user.clear(within(dialog).getByLabelText('Code'));
    await user.type(within(dialog).getByLabelText('Code'), 'fr');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(server.requestsTo('POST', '/api/v1/i18n/languages')).toHaveLength(1));
    expect(await server.requestsTo('POST', '/api/v1/i18n/languages')[0]?.json())
      .toEqual({ code: 'fr', name: 'Français', active: true });
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    await vi.waitFor(() => expect(row('fr')).toBeDefined(), WAIT);
    expect(within(row('fr')).getByRole('progressbar')).toHaveAttribute('value', '0');
    await vi.waitFor(() => expect(language.languages.map((entry) => entry.code)).toEqual(['de', 'en', 'fr']));
    // the switcher of the shell has it, and switching shows English where French is missing
    server.on('PATCH', '/api/v1/me', async (request) => jsonResponse({ ...withPermissions('SETTINGS_ADMIN'),
      ...(await request.json() as object) }));
    await user.click(screen.getByRole('radio', { name: 'Français' }));
    await vi.waitFor(() => expect(language.current).toBe('fr'));
    expect(screen.getByRole('heading', { level: 1, name: 'Languages' })).toBeInTheDocument();
  });

  it('W25.3: an existing code is refused with the server\'s reason', async () => {
    const { user } = await renderLanguages();
    await user.click(screen.getByRole('button', { name: 'Add language' }));
    const dialog = await screen.findByRole('dialog', { name: 'Add language' });
    await user.type(within(dialog).getByLabelText('Code'), 'de');
    await user.type(within(dialog).getByLabelText('Name'), 'German');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    expect(await within(dialog).findByText('The language exists already.')).toBeInTheDocument();
  });

  it('W25.3: another default language is set; the previous one loses the flag', async () => {
    const { user, backend } = await renderLanguages();
    await chooseAction(user, 'de', 'Make default language');
    await vi.waitFor(() => expect(backend.languages.find((entry) => entry.code === 'de')?.defaultLanguage).toBe(true));
    await vi.waitFor(() => expect(within(row('de')).getByText('Default')).toBeInTheDocument(), WAIT);
    expect(within(row('en')).queryByText('Default')).toBeNull();
  });

  it('W25.3: deactivating English is refused with the server\'s reason; an edit of the name is saved', async () => {
    const { user, backend, language } = await renderLanguages();
    await chooseAction(user, 'en', 'Edit');
    const dialog = await screen.findByRole('dialog', { name: 'Edit English' });
    await user.click(within(dialog).getByLabelText('Active'));
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    expect(await within(dialog).findByText('English is the fallback and stays active.')).toBeInTheDocument();
    await user.click(within(dialog).getByLabelText('Active'));
    await user.clear(within(dialog).getByLabelText('Name'));
    await user.type(within(dialog).getByLabelText('Name'), 'English (UK)');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    expect(backend.languages.find((entry) => entry.code === 'en')?.name).toBe('English (UK)');
    await vi.waitFor(() => expect(language.languages.find((entry) => entry.code === 'en')?.name).toBe('English (UK)'));
  });

  it('W25.3: deactivating the language shown switches the interface to the default language', async () => {
    const { user, language } = await renderLanguages({ storedLanguage: 'de' });
    expect(language.current).toBe('de');
    await chooseAction(user, 'de', 'Bearbeiten');
    const dialog = await screen.findByRole('dialog', { name: 'Deutsch bearbeiten' });
    await user.click(within(dialog).getByLabelText('Aktiv'));
    await user.click(within(dialog).getByRole('button', { name: 'Speichern' }));
    await vi.waitFor(() => expect(language.current).toBe('en'), WAIT);
    expect(await screen.findByRole('heading', { level: 1, name: 'Languages' })).toBeInTheDocument();
    expect(within(row('de')).getByText('Inactive')).toBeInTheDocument();
  });

  it('W25.3: a shipped language cannot be deleted – the server\'s reason is shown', async () => {
    const { user, backend } = await renderLanguages();
    await chooseAction(user, 'de', 'Delete');
    const question = await screen.findByRole('alertdialog');
    expect(within(question).getByText('“Deutsch” and all 4 translated texts of this language will be deleted. This cannot be undone.'))
      .toBeInTheDocument();
    await user.click(within(question).getByRole('button', { name: 'Delete' }));
    expect(await screen.findByText('A shipped language cannot be deleted; deactivate it instead.')).toBeInTheDocument();
    expect(backend.languages).toHaveLength(2);
    await user.click(screen.getByRole('button', { name: 'Close message' }));
    expect(screen.queryByText('A shipped language cannot be deleted; deactivate it instead.')).toBeNull();
  });

  it('W25.3: an added language can be deleted, with its version as If-Match', async () => {
    const { user, backend, server } = await renderLanguages({ before: () => undefined }, (languages) => {
      languages.languages.push({ code: 'fr', name: 'Français', active: false, defaultLanguage: false, version: 2 });
      languages.put('web.nav.stock', 'fr', 'Stock', undefined, 0); // one translation
    });
    await chooseAction(user, 'fr', 'Delete');
    expect(within(await screen.findByRole('alertdialog')).getByText(
      '“Français” and its one translated text will be deleted. This cannot be undone.')).toBeInTheDocument();
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    await vi.waitFor(() => expect(backend.languages.map((entry) => entry.code)).toEqual(['en', 'de']));
    const [deleted] = server.requestsTo('DELETE', '/api/v1/i18n/languages/fr');
    expect(deleted?.headers.get('If-Match')).toBe('"2"');
  });

  it('W25.3: making an inactive language the default is refused with the server\'s reason, which can be dismissed',
    async () => {
      const { user } = await renderLanguages({}, (backend) => {
        backend.languages.push({ code: 'fr', name: 'Français', active: false, defaultLanguage: false, version: 0 });
      });
      await chooseAction(user, 'fr', 'Make default language');
      expect(await screen.findByText('The default language must stay active.')).toBeInTheDocument();
      expect(within(row('en')).getByText('Default')).toBeInTheDocument();
      await user.click(screen.getByRole('button', { name: 'Close message' }));
      expect(screen.queryByText('The default language must stay active.')).toBeNull();
    });

  it('W25.3: a language changed meanwhile – "Reload" shows the current state in the dialog', async () => {
    const { user, backend } = await renderLanguages();
    await chooseAction(user, 'de', 'Edit');
    const dialog = await screen.findByRole('dialog', { name: 'Edit Deutsch' });
    await user.clear(within(dialog).getByLabelText('Name'));
    await user.type(within(dialog).getByLabelText('Name'), 'German');
    Object.assign(backend.languages[1] ?? {}, { name: 'Deutsch (DE)', version: 7 });
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    await user.click(await within(dialog).findByRole('button', { name: 'Reload' }));
    await vi.waitFor(() => expect(within(dialog).getByLabelText('Name')).toHaveValue('Deutsch (DE)'));
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
    expect(backend.languages[1]?.version).toBe(8);
  });

  it('W00.7, W25.3: closing the dialog with changes asks; "keep editing" keeps the input', async () => {
    const { user } = await renderLanguages();
    await user.click(screen.getByRole('button', { name: 'Add language' }));
    const dialog = await screen.findByRole('dialog', { name: 'Add language' });
    await user.type(within(dialog).getByLabelText('Code'), 'fr');
    await user.click(within(dialog).getByRole('button', { name: 'Close dialog' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Keep editing' }));
    expect(within(dialog).getByLabelText('Code')).toHaveValue('fr');
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Discard changes' }));
    await vi.waitFor(() => expect(screen.queryByRole('dialog')).toBeNull());
  });
});
