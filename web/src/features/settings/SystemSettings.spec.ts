import { screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { renderApp } from '@/test/app';
import { installationSettings, withPermissions } from '@/test/fakeServer';
import { generalSettings, installSettingsServer } from '@/test/settings/settingsServer';

async function openSystem(permission: 'SETTINGS_ADMIN' | 'USER_ADMIN' = 'SETTINGS_ADMIN') {
  const user = userEvent.setup(); // provides the clipboard
  const app = await renderApp('/settings/system', { user: withPermissions(permission),
    before: (server) => {
      installSettingsServer(server, generalSettings());
      server.settings = installationSettings({ 'general.timeZone': 'America/New_York' });
    } });
  return { ...app, user };
}

function shown(): Record<string, string> {
  const terms = [...document.querySelectorAll('dt')].map((term) => term.textContent.trim());
  const values = [...document.querySelectorAll('dd')].map((value) => value.textContent.trim());
  return Object.fromEntries(terms.map((term, index) => [term, values[index] ?? '']));
}

describe('settings: system (W23.1, FM-SET)', () => {
  it('FM-SET: version, database, server time (in the installation\'s time zone) and time zone, read-only', async () => {
    await openSystem();
    expect(await screen.findByRole('heading', { name: 'System', level: 1 })).toBeInTheDocument();
    expect(shown()).toEqual({
      Version: '0.1.0-test',
      Database: 'H2 2.4.240',
      'Server time': '12/18/2026, 06:30 AM (2026-12-18T11:30:00.123456Z)',
      'Time zone': 'Europe/Berlin',
    });
    expect(screen.getByRole('heading', { name: 'Backup' })).toBeInTheDocument();
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument();
  });

  it('FM-SET: "copy as text" puts the information and the browser into the clipboard', async () => {
    const { user } = await openSystem();
    await user.click(await screen.findByRole('button', { name: 'Copy as text' }));
    expect(await screen.findByText(/^The system information has been copied/)).toBeInTheDocument();
    const copied = await navigator.clipboard.readText();
    expect(copied.split('\n').slice(0, 5)).toEqual([
      'GrocMan system information',
      'Version: 0.1.0-test',
      'Database: H2 2.4.240',
      'Server time: 12/18/2026, 06:30 AM (2026-12-18T11:30:00.123456Z)',
      'Time zone: Europe/Berlin',
    ]);
    expect(copied).toMatch(/\nBrowser: .+$/);
  });

  it('FM-SET: when the browser refuses the clipboard, the page says so', async () => {
    const { user } = await openSystem();
    vi.spyOn(navigator.clipboard, 'writeText').mockRejectedValue(new DOMException('denied', 'NotAllowedError'));
    await user.click(await screen.findByRole('button', { name: 'Copy as text' }));
    expect(await screen.findByText(/^The browser did not allow copying/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Close message' }));
    expect(screen.queryByText(/^The browser did not allow copying/)).not.toBeInTheDocument();
  });

  it('Q-SEC-7: without SETTINGS_ADMIN the system tab shows "no access" and reads nothing', async () => {
    const { server } = await openSystem('USER_ADMIN');
    expect(screen.getByRole('heading', { name: 'No access' })).toBeInTheDocument();
    expect(server.requestsTo('GET', '/api/v1/system/info')).toHaveLength(0);
  });
});
