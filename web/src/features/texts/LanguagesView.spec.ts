import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { FEATURES } from '@/app/features/registry';
import { renderApp, type AppOptions } from '@/test/app';
import { jsonResponse, problemResponse, withPermissions } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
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

function menuButton(code: string): HTMLElement {
  return within(row(code)).getByRole('button', { name: /^(Actions for|Aktionen für) / });
}

/**
 * Opens the menu of a language and returns it, found through its button: a menu closed just before stays in the page
 * until its closing transition has ended, and its entries have the same names.
 */
async function openMenu(user: ReturnType<typeof userEvent.setup>, code: string): Promise<HTMLElement> {
  await user.click(menuButton(code));
  await vi.waitFor(() => expect(menuButton(code)).toHaveAttribute('aria-expanded', 'true'));
  return document.getElementById(menuButton(code).getAttribute('aria-controls') ?? '') as HTMLElement;
}

/** A language that is not shipped, with one translation. */
function addFrench(backend: TextsBackend): void {
  backend.languages.push({ code: 'fr', name: 'Français', active: false, defaultLanguage: false, shipped: false,
    version: 2 });
  backend.put('web.nav.stock', 'fr', 'Stock', undefined, 0);
}

async function chooseAction(user: ReturnType<typeof userEvent.setup>, code: string, action: string): Promise<void> {
  const item = within(await openMenu(user, code)).getByRole('menuitem', { name: action });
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
    expect(within(dialog).getByLabelText('Code')).toHaveAccessibleDescription(/The language exists already\./);
  });

  it('W25.3: another default language is set; the previous one loses the flag', async () => {
    const { user, backend } = await renderLanguages();
    await chooseAction(user, 'de', 'Make default language');
    await vi.waitFor(() => expect(backend.languages.find((entry) => entry.code === 'de')?.defaultLanguage).toBe(true));
    await vi.waitFor(() => expect(within(row('de')).getByText('Default')).toBeInTheDocument(), WAIT);
    expect(within(row('en')).queryByText('Default')).toBeNull();
  });

  it('W25.1, W25.3: English and the default language offer no "delete"; "active" cannot be unticked, the reason is '
    + 'shown; an edit of the name is saved', async () => {
    const { user, backend, language } = await renderLanguages();
    const menu = within(await openMenu(user, 'en'));
    expect(menu.getByRole('menuitem', { name: 'Edit' })).toBeInTheDocument();
    expect(menu.queryByRole('menuitem', { name: 'Delete' })).toBeNull();
    expect(menu.queryByRole('menuitem', { name: 'Make default language' })).toBeNull();
    await user.keyboard('{Escape}');
    await chooseAction(user, 'en', 'Edit');
    const dialog = await screen.findByRole('dialog', { name: 'Edit English' });
    const active = within(dialog).getByRole('checkbox', { name: 'Active' });
    expect(active).toBeDisabled();
    expect(active).toHaveAccessibleDescription('English is the fallback language and always stays active.');
    const fallbackDefault = within(dialog).getByRole('checkbox', { name: 'Default language' });
    expect(fallbackDefault).toBeDisabled();
    expect(fallbackDefault).toHaveAccessibleDescription(
      'To change the default language, make another language the default language.');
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

  it('W25.1: with German as default language neither German nor English (still the fallback) offers "delete"',
    async () => {
      const { user } = await renderLanguages({ storedLanguage: 'en' }, (backend) => {
        Object.assign(backend.languages[0] ?? {}, { defaultLanguage: false });
        Object.assign(backend.languages[1] ?? {}, { defaultLanguage: true });
      });
      for (const code of ['de', 'en']) {
        const menu = within(await openMenu(user, code));
        expect(menu.getByRole('menuitem', { name: 'Edit' })).toBeInTheDocument();
        expect(menu.queryByRole('menuitem', { name: 'Delete' })).toBeNull();
        await user.keyboard('{Escape}');
        expect(menuButton(code)).toHaveAttribute('aria-expanded', 'false');
      }
      const menu = within(await openMenu(user, 'en'));
      expect(menu.getByRole('menuitem', { name: 'Make default language' })).toBeInTheDocument();
    });

  it('M1-W0b (A4) W25, W25.3: a shipped language is marked and offers no "delete"; an added one does', async () => {
    const { user } = await renderLanguages({}, addFrench);
    expect(within(row('de')).getByText('Shipped')).toBeInTheDocument();
    expect(within(row('en')).getByText('Shipped')).toBeInTheDocument();
    expect(within(row('fr')).queryByText('Shipped')).toBeNull();
    const german = within(await openMenu(user, 'de'));
    expect(german.getByRole('menuitem', { name: 'Make default language' })).toBeInTheDocument();
    expect(german.queryByRole('menuitem', { name: 'Delete' })).toBeNull();
    await user.keyboard('{Escape}');
    expect(within(await openMenu(user, 'fr')).getByRole('menuitem', { name: 'Delete' })).toBeInTheDocument();
  });

  it('W25.3, M1-W0b (D) Q-I18N-3: a refused deletion shows the server\'s reason until it is dismissed; it follows a '
    + 'language switch', async () => {
    const { user, backend, server } = await renderLanguages({}, addFrench);
    server.on('DELETE', '/api/v1/i18n/languages/fr', () => problemResponse(422, 'RULE', 'An English reason.'));
    await chooseAction(user, 'fr', 'Delete');
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    expect(await screen.findByText('An English reason.')).toBeInTheDocument();
    expect(backend.languages).toHaveLength(3);
    await switchLanguage(server, user, 'Deutsch');
    expect(screen.queryByText('An English reason.')).toBeNull();
    expect(screen.getByText('Die Begründung des Servers liegt in dieser Sprache nicht vor. Bitte versuchen Sie es erneut, um sie zu sehen.')).toBeInTheDocument();
    await switchLanguage(server, user, 'English');
    await user.click(screen.getByRole('button', { name: 'Close message' }));
    expect(screen.queryByText('An English reason.')).toBeNull();
  });

  it('M1-W0b (D) Q-I18N-3, W25.3: the reason of a refused "make default" follows a language switch', async () => {
    const { user, server } = await renderLanguages();
    server.on('PUT', '/api/v1/i18n/languages/de', () => problemResponse(422, 'RULE', 'An English reason.'));
    await chooseAction(user, 'de', 'Make default language');
    expect(await screen.findByText('An English reason.')).toBeInTheDocument();
    await switchLanguage(server, user, 'Deutsch');
    expect(screen.getByText('Die Begründung des Servers liegt in dieser Sprache nicht vor. Bitte versuchen Sie es erneut, um sie zu sehen.')).toBeInTheDocument();
  });

  it('W25.3: an added language can be deleted, with its version as If-Match', async () => {
    const { user, backend, server } = await renderLanguages({}, addFrench);
    await chooseAction(user, 'fr', 'Delete');
    expect(within(await screen.findByRole('alertdialog')).getByText(
      '“Français” and its one translated text will be deleted. This cannot be undone.')).toBeInTheDocument();
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Delete' }));
    await vi.waitFor(() => expect(backend.languages.map((entry) => entry.code)).toEqual(['en', 'de']));
    const [deleted] = server.requestsTo('DELETE', '/api/v1/i18n/languages/fr');
    expect(deleted?.headers.get('If-Match')).toBe('"2"');
  });

  it('W25.1, W25.3: an inactive language is not offered as default; deactivated meanwhile, the server\'s reason is '
    + 'shown and can be dismissed', async () => {
      const { user, backend } = await renderLanguages({}, (languages) => {
        languages.languages.push({ code: 'fr', name: 'Français', active: false, defaultLanguage: false, shipped: false, version: 0 });
      });
      const menu = within(await openMenu(user, 'fr'));
      expect(menu.getByRole('menuitem', { name: 'Delete' })).toBeInTheDocument();
      expect(menu.queryByRole('menuitem', { name: 'Make default language' })).toBeNull();
      await user.keyboard('{Escape}');
      Object.assign(backend.languages[1] ?? {}, { active: false, version: 5 }); // German, deactivated in another tab
      await chooseAction(user, 'de', 'Make default language');
      expect(await screen.findByText('Changed meanwhile.')).toBeInTheDocument();
      expect(within(row('en')).getByText('Default')).toBeInTheDocument();
      await vi.waitFor(() => expect(within(row('de')).getByText('Inactive')).toBeInTheDocument(), WAIT);
      await user.click(screen.getByRole('button', { name: 'Close message' }));
      expect(screen.queryByText('Changed meanwhile.')).toBeNull();
    });

  it('W25.1: "active" and "default language" of another language exclude what the server refuses; a refusal of a '
    + 'change made meanwhile stays at the form', async () => {
    const { user, backend } = await renderLanguages({}, (languages) => {
      languages.languages.push({ code: 'fr', name: 'Français', active: false, defaultLanguage: false, shipped: false, version: 0 });
    });
    await chooseAction(user, 'fr', 'Edit');
    const dialog = await screen.findByRole('dialog', { name: 'Edit Français' });
    const active = within(dialog).getByRole('checkbox', { name: 'Active' });
    const isDefault = within(dialog).getByRole('checkbox', { name: 'Default language' });
    expect(isDefault).toBeDisabled();
    expect(isDefault).toHaveAccessibleDescription('Only an active language can be the default language.');
    await user.click(active);
    expect(isDefault).toBeEnabled();
    await user.click(isDefault);
    expect(active).toBeDisabled();
    expect(active).toHaveAccessibleDescription('The default language always stays active.');
    await user.click(isDefault);
    expect(active).toBeEnabled();
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Discard changes' }));

    await chooseAction(user, 'de', 'Edit');
    const german = await screen.findByRole('dialog', { name: 'Edit Deutsch' });
    Object.assign(backend.languages[1] ?? {}, { defaultLanguage: true, version: 3 }); // made the default elsewhere
    Object.assign(backend.languages[0] ?? {}, { defaultLanguage: false });
    await user.click(within(german).getByRole('checkbox', { name: 'Active' }));
    await user.click(within(german).getByRole('button', { name: 'Save' }));
    await user.click(await within(german).findByRole('button', { name: 'Reload' }));
    await vi.waitFor(() => expect(within(german).getByRole('checkbox', { name: 'Active' })).toBeDisabled());
    expect(within(german).getByRole('checkbox', { name: 'Active' })).toBeChecked();
    expect(within(german).getByRole('checkbox', { name: 'Default language' })).toBeChecked();
    expect(within(german).getByRole('checkbox', { name: 'Default language' })).toBeDisabled();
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

  it('M1-W0b (D) Q-I18N-3, W25.3: the number in the open delete question follows a language switch', async () => {
    const { user, language } = await renderLanguages({}, (backend) => {
      addFrench(backend);
      for (let index = 1; index <= 1200; index += 1) {
        backend.put(`web.many.text${index}`, 'fr', 'x', undefined, 0);
      }
    });
    await chooseAction(user, 'fr', 'Delete');
    const question = await screen.findByRole('alertdialog');
    expect(question).toHaveTextContent('all 1,201 translated texts');
    await language.adoptUser({ ...withPermissions('SETTINGS_ADMIN'), language: 'de' }); // changed in another tab
    await vi.waitFor(() => expect(question).toHaveTextContent('alle 1.201 übersetzten Texte'));
  });
});
