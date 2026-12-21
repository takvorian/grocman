import { screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { renderApp } from '@/test/app';
import { jsonResponse, LANGUAGES } from '@/test/fakeServer';

const MORE_LANGUAGES = [
  ...LANGUAGES,
  { code: 'fr', name: 'Français', active: true, defaultLanguage: false, shipped: false },
  { code: 'it', name: 'Italiano', active: true, defaultLanguage: false, shipped: false },
];

describe('language switcher (W00.3)', () => {
  it('W00.3: with more than three languages it is a drop-down list that switches the language', async () => {
    const { language } = await renderApp('/login', { before: (server) => {
      server.on('GET', '/api/v1/i18n/languages', () => jsonResponse({
        content: MORE_LANGUAGES, page: 0, size: MORE_LANGUAGES.length, totalElements: MORE_LANGUAGES.length,
      }));
    } });
    expect(screen.queryByRole('radiogroup')).not.toBeInTheDocument();
    const user = userEvent.setup();
    await user.click(screen.getByRole('combobox', { name: 'Language' }));
    await user.click(await screen.findByRole('option', { name: 'Deutsch' }));

    await vi.waitFor(() => expect(language.current).toBe('de'));
    expect(await screen.findByRole('button', { name: 'Anmelden' })).toBeInTheDocument();
  });
});
