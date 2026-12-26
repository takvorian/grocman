import { screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { renderApp, settle } from '@/test/app';
import { titleShown } from '@/test/events';
import { installationSettings, problemResponse, withPermissions, type FakeServer } from '@/test/fakeServer';
import { generalSettings, installSettingsServer, SYSTEM_INFO } from '@/test/settings/settingsServer';

/** The installation runs in New York; `GET /system/info` names the same zone (it is the setting general.timeZone). */
const ZONE = 'America/New_York';
const INFO = { ...SYSTEM_INFO, defaultTimeZone: ZONE };
const LINES = [
  'GrocMan system information',
  'Version: 0.1.0-test',
  'Database: H2 2.4.240',
  'Server time: 12/18/2026, 06:30:00 AM EST (2026-12-18T11:30:00Z)',
  `Time zone: ${ZONE}`,
];

async function openSystem(options: { permission?: 'SETTINGS_ADMIN' | 'USER_ADMIN';
  before?: (server: FakeServer) => void; } = {}) {
  const user = userEvent.setup(); // provides the clipboard
  const app = await renderApp('/settings/system', { user: withPermissions(options.permission ?? 'SETTINGS_ADMIN'),
    before: (server) => {
      installSettingsServer(server, generalSettings(), { systemInfo: INFO });
      server.settings = installationSettings({ 'general.timeZone': ZONE });
      options.before?.(server);
    } });
  return { ...app, user };
}

function shown(): Record<string, string> {
  const terms = [...document.querySelectorAll('dt')].map((term) => term.textContent.trim());
  const values = [...document.querySelectorAll('dd')].map((value) => value.textContent.trim());
  return Object.fromEntries(terms.map((term, index) => [term, values[index] ?? '']));
}

function expectManualCopy(): void {
  const field = screen.getByRole('textbox', { name: 'System information to copy' });
  expect(field).toHaveAttribute('readonly');
  expect((field as HTMLTextAreaElement).value.split('\n').slice(0, LINES.length)).toEqual(LINES);
  expect((field as HTMLTextAreaElement).value).toMatch(/\nBrowser: .+$/);
  expect(field).toHaveFocus();
}

afterEach(() => {
  vi.restoreAllMocks();
});

describe('settings: system (W23.1, FM-SET)', () => {
  it('FM-SET: version, database, server time (to the second, in the installation\'s time zone) and time zone',
    async () => {
      await openSystem();
      expect(await titleShown('System')).toBeInTheDocument();
      await settle();
      expect(shown()).toEqual({
        Version: '0.1.0-test',
        Database: 'H2 2.4.240',
        'Server time': '12/18/2026, 06:30:00 AM EST',
        'Time zone': ZONE,
      });
      expect(screen.getByRole('heading', { name: 'Backup' })).toBeInTheDocument();
      expect(screen.queryByRole('textbox')).not.toBeInTheDocument();
    });

  it('FM-SET: "copy as text" puts the information (ISO time to the second) and the browser into the clipboard',
    async () => {
      const { user } = await openSystem();
      await user.click(await screen.findByRole('button', { name: 'Copy as text' }));
      expect(await screen.findByText(/^The system information has been copied/)).toBeInTheDocument();
      const copied = await navigator.clipboard.readText();
      expect(copied.split('\n').slice(0, LINES.length)).toEqual(LINES);
      expect(copied).toMatch(/\nBrowser: .+$/);
      expect(screen.queryByRole('textbox')).not.toBeInTheDocument();
    });

  it('FM-SET: when the browser refuses the clipboard, the text is shown to be copied by hand', async () => {
    const { user } = await openSystem();
    vi.spyOn(navigator.clipboard, 'writeText').mockRejectedValue(new DOMException('denied', 'NotAllowedError'));
    await user.click(await screen.findByRole('button', { name: 'Copy as text' }));
    expect(await screen.findByText(/^The browser did not allow copying/)).toBeInTheDocument();
    expectManualCopy();
    await user.click(screen.getByRole('button', { name: 'Close message' }));
    expect(screen.queryByText(/^The browser did not allow copying/)).not.toBeInTheDocument();
  });

  it('FM-SET: without a clipboard (plain http in the home network) the text is shown to be copied by hand',
    async () => {
      const { user } = await openSystem();
      vi.spyOn(navigator, 'clipboard', 'get').mockReturnValue(undefined as unknown as Clipboard);
      await user.click(await screen.findByRole('button', { name: 'Copy as text' }));
      expect(await screen.findByText(/^The browser did not allow copying/)).toBeInTheDocument();
      expectManualCopy();
    });

  it('FM-SET: while loading the page says so; a failed load shows a message and can be tried again', async () => {
    let fail = true;
    const { user, server } = await openSystem({ before: (fake) => {
      const answer = fake.handlerFor('GET', '/api/v1/system/info');
      fake.on('GET', '/api/v1/system/info', (request) => (fail
        ? problemResponse(500, 'INTERNAL_ERROR', 'Failed.') : answer(request)));
    } });
    expect(await screen.findByText('The system information could not be loaded.')).toBeInTheDocument();
    expect(screen.queryByText('Loading the system information')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Copy as text' })).toBeDisabled();

    fail = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText('0.1.0-test')).toBeInTheDocument();
    expect(server.requestsTo('GET', '/api/v1/system/info')).toHaveLength(2);
    expect(screen.queryByText('The system information could not be loaded.')).not.toBeInTheDocument();
  });

  it('FM-SET: the page shows its own loading text until the information arrives', async () => {
    let release: (() => void) | undefined;
    await openSystem({ before: (fake) => {
      const answer = fake.handlerFor('GET', '/api/v1/system/info');
      fake.on('GET', '/api/v1/system/info', async (request) => {
        await new Promise<void>((resolve) => {
          release = resolve;
        });
        return answer(request);
      });
    } });
    expect(await screen.findByRole('status')).toHaveTextContent('Loading the system information');
    release?.();
    expect(await screen.findByText('0.1.0-test')).toBeInTheDocument();
  });

  it('Q-SEC-7: without SETTINGS_ADMIN the system tab shows "no access" and reads nothing', async () => {
    const { server } = await openSystem({ permission: 'USER_ADMIN' });
    expect(screen.getByRole('heading', { name: 'No access' })).toBeInTheDocument();
    expect(server.requestsTo('GET', '/api/v1/system/info')).toHaveLength(0);
  });
});
