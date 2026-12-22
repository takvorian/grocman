import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { AccessTokenResponse, MeResponse } from '@/api';
import { DARK_SCHEME_CLASS } from '@/shared/composables/useColorScheme';
import { renderApp, settle } from '@/test/app';
import { jsonResponse, noContent, problemResponse, testUser, type FakeServer } from '@/test/fakeServer';
import { installTokenEndpoints, ISSUED_TOKEN, token } from '@/test/usersServer';
import type * as Uqr from 'uqr';
import { pairingContent, pairingDeadline, serverBaseUrl } from './pairing';

/** What the QR component was asked to encode: the content is checked as it reaches the code (A01.1). */
const encoded = vi.hoisted(() => [] as string[]);
vi.mock('uqr', async (importOriginal) => {
  const original = await importOriginal<typeof Uqr>();
  return { ...original, encode: (...args: Parameters<typeof original.encode>) => {
    encoded.push(String(args[0]));
    return original.encode(...args);
  } };
});

const ME = testUser({ version: 3, language: 'en', email: 'alex@example.org' });
const CURRENT_PASSWORD = 'the-current-one';
const PAIRING_CODE = 'gmp_example-pairing-code';
const PAIRING_LIFETIME_MS = 5 * 60 * 1000;
const HOUR_MS = 60 * 60 * 1000;

/** The server's clock, which may differ from the browser's (fake `Date`) by this much. */
let serverClockAheadMs = 0;

function installProfileServer(server: FakeServer, tokens: Map<number, AccessTokenResponse[]>): void {
  server.on('PATCH', '/api/v1/me', async (request) => {
    const body = await request.json() as Record<string, unknown>;
    const current = server.user as MeResponse;
    if (body.version !== current.version) {
      return problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed meanwhile.');
    }
    const changed: MeResponse = { ...current, version: current.version + 1 };
    if (typeof body.displayName === 'string') {
      changed.displayName = body.displayName;
    }
    if (body.email === null) {
      delete changed.email;
    } else if (typeof body.email === 'string') {
      changed.email = body.email;
    }
    if (typeof body.language === 'string') {
      changed.language = body.language;
    }
    server.user = changed;
    return jsonResponse(changed);
  });
  server.on('PUT', '/api/v1/me/password', async (request) => {
    const body = await request.json() as { currentPassword: string; newPassword: string };
    if (body.currentPassword !== CURRENT_PASSWORD) {
      return problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.',
        { errors: [{ field: 'currentPassword', code: 'WRONG_PASSWORD', message: 'The password is wrong.' }] });
    }
    if (body.newPassword.length < 8) {
      return problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', { errors: [{ field: 'newPassword',
        code: 'PASSWORD_TOO_SHORT', message: 'The password must have at least 8 characters.' }] });
    }
    return noContent();
  });
  server.on('POST', '/api/v1/auth/pairing', () => jsonResponse({ code: PAIRING_CODE,
    expiresAt: new Date(Date.now() + serverClockAheadMs + PAIRING_LIFETIME_MS).toISOString() }));
  installTokenEndpoints(server, /^\/api\/v1\/me\/tokens$/, /^\/api\/v1\/me\/tokens\/(\d+)$/, tokens);
}

async function renderProfile(me: MeResponse = ME) {
  const tokens = new Map([[0, [token(21, 'Pixel phone', { lastUsedAt: '2026-12-18T11:04:00Z' })]]]);
  const app = await renderApp('/profile', { user: me, before: (server) => installProfileServer(server, tokens) });
  await screen.findByRole('rowheader', { name: 'Pixel phone' });
  return { ...app, tokens, user: userEvent.setup() };
}

function section(name: string): HTMLElement {
  return screen.getByRole('region', { name });
}

afterEach(() => {
  vi.useRealTimers();
  serverClockAheadMs = 0;
  encoded.length = 0;
});

describe('profile (W23.5)', () => {
  it('W23.5: "Profile" in the user menu opens the page for every signed-in user', async () => {
    const { router } = await renderApp('/', { user: testUser() });
    const user = userEvent.setup();
    await user.click(screen.getByRole('button', { name: /User menu/ }));
    const item = await screen.findByRole('menuitem', { name: 'Profile' });
    // The end of the navigation itself, not a deadline: the page's module is loaded here for the first time.
    const arrived = new Promise<void>((resolve) => {
      router.afterEach(() => resolve());
    });
    await user.click(within(item).getByText('Profile'));
    await arrived;
    expect(router.currentRoute.value.name).toBe('profile');
    expect(await screen.findByRole('heading', { level: 1, name: 'Profile' })).toBeInTheDocument();
    expect(document.title).toBe('Profile – GrocMan');
  });

  it('W23.5: display name and e-mail are saved with the latest version; the user menu shows the new name',
    async () => {
      const { server, user } = await renderProfile();
      const personal = section('Personal data');
      expect(within(personal).getByLabelText('Display name')).toHaveValue('Alex Example');
      await user.clear(within(personal).getByLabelText('Display name'));
      await user.type(within(personal).getByLabelText('Display name'), 'Alex');
      await user.clear(within(personal).getByLabelText('E-mail'));
      await user.click(within(personal).getByRole('button', { name: 'Save' }));
      expect(await within(personal).findByText('Your data has been saved.')).toBeInTheDocument();
      expect(await server.requestsTo('PATCH', '/api/v1/me')[0]?.json())
        .toEqual({ displayName: 'Alex', email: null, version: 3 });
      expect(screen.getByRole('button', { name: 'User menu of Alex' })).toBeInTheDocument();
    });

  it('M1-W0 (6) Q-I18N-3, W23.5: after a language switch a server field message is not shown in the old language',
    async () => {
      const { server, user } = await renderProfile();
      server.on('PATCH', '/api/v1/me', async (request) => {
        const body = await request.clone().json() as Record<string, unknown>;
        return body.email === 'not-an-address'
          ? problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', { errors: [{ field: 'email', code: 'EMAIL',
            message: 'This is not a valid e-mail address.' }] })
          : jsonResponse({ ...server.user, language: body.language, version: (server.user?.version ?? 0) + 1 });
      });
      const email = within(section('Personal data')).getByLabelText('E-mail');
      await user.clear(email);
      await user.type(email, 'not-an-address');
      await user.click(within(section('Personal data')).getByRole('button', { name: 'Save' }));
      await vi.waitFor(() => expect(email).toHaveAccessibleDescription('This is not a valid e-mail address.'));

      await user.click(within(section('Language and display')).getByRole('radio', { name: 'Deutsch' }));
      expect(await screen.findByRole('heading', { level: 1, name: 'Profil' })).toBeInTheDocument();
      const translated = within(section('Persönliche Daten')).getByLabelText('E-Mail');
      expect(translated).toHaveValue('not-an-address');
      expect(translated).toHaveAttribute('aria-invalid', 'true'); // still marked
      expect(translated).toHaveAccessibleDescription('Bitte prüfen Sie diese Eingabe und speichern Sie erneut.');
      expect(screen.queryByText('This is not a valid e-mail address.')).toBeNull();
      expect(screen.getByText('Bitte korrigieren Sie die markierten Felder.')).toBeInTheDocument();

      await user.click(within(section('Sprache und Darstellung')).getByRole('radio', { name: 'English' }));
      expect(await screen.findByRole('heading', { level: 1, name: 'Profile' })).toBeInTheDocument();
      // back in the language of the answer, the server's own text is shown again
      expect(within(section('Personal data')).getByLabelText('E-mail'))
        .toHaveAccessibleDescription('This is not a valid e-mail address.');
    });

  it('W23.5, W00.3: the language switches at once and is stored; input typed before stays and its save is no conflict',
    async () => {
      const { server, user } = await renderProfile();
      await user.type(within(section('Personal data')).getByLabelText('Display name'), '!');
      const display = section('Language and display');
      await user.click(within(display).getByRole('radio', { name: 'Deutsch' }));
      expect(await screen.findByRole('heading', { level: 1, name: 'Profil' })).toBeInTheDocument();
      expect(await server.requestsTo('PATCH', '/api/v1/me')[0]?.json()).toEqual({ language: 'de', version: 3 });
      const personal = section('Persönliche Daten');
      expect(within(personal).getByLabelText('Anzeigename')).toHaveValue('Alex Example!');
      await user.click(within(personal).getByRole('button', { name: 'Speichern' }));
      expect(await within(personal).findByText('Ihre Daten wurden gespeichert.')).toBeInTheDocument();
      expect(await server.requestsTo('PATCH', '/api/v1/me')[1]?.json())
        .toEqual({ displayName: 'Alex Example!', version: 4 });
    });

  it('Q-I18N-3, W00.3: a language switch keeps input, dirty state and visible messages of both forms, translated',
    async () => {
      const { server, user } = await renderProfile();
      const personal = section('Personal data');
      await user.clear(within(personal).getByLabelText('Display name'));
      await user.type(within(personal).getByLabelText('E-mail'), '-more');
      await user.tab();
      await user.click(within(personal).getByRole('button', { name: 'Save' })); // client rule: nothing is sent
      expect(within(personal).getByText('Please fill in this field.')).toBeInTheDocument();
      const password = section('Password');
      await user.type(within(password).getByLabelText('New password'), 'a-new-password');
      await user.click(within(password).getByLabelText('Current password'));
      await user.tab();
      expect(within(password).getByText('Please fill in this field.')).toBeInTheDocument();

      await user.click(within(section('Language and display')).getByRole('radio', { name: 'Deutsch' }));
      expect(await screen.findByRole('heading', { level: 1, name: 'Profil' })).toBeInTheDocument();
      await vi.waitFor(() => expect(server.requestsTo('PATCH', '/api/v1/me')).toHaveLength(1));
      const translatedPersonal = section('Persönliche Daten');
      const name = within(translatedPersonal).getByLabelText('Anzeigename');
      expect(name).toHaveValue('');
      expect(name).toHaveAccessibleDescription('Bitte füllen Sie dieses Feld aus.');
      expect(within(translatedPersonal).getByLabelText('E-Mail')).toHaveValue('alex@example.org-more');
      const translatedPassword = section('Passwort');
      expect(within(translatedPassword).getByLabelText('Neues Passwort')).toHaveValue('a-new-password');
      expect(within(translatedPassword).getByLabelText('Bisheriges Passwort'))
        .toHaveAccessibleDescription('Bitte füllen Sie dieses Feld aus.');

      await user.type(name, 'Alex');
      await user.click(within(translatedPersonal).getByRole('button', { name: 'Speichern' }));
      expect(await within(translatedPersonal).findByText('Ihre Daten wurden gespeichert.')).toBeInTheDocument();
      expect(await server.requestsTo('PATCH', '/api/v1/me')[1]?.json())
        .toEqual({ displayName: 'Alex', email: 'alex@example.org-more', version: 4 });
    });

  it('W23.5: a change from another tab is a conflict; "reload" shows it', async () => {
    const { server, user } = await renderProfile();
    server.user = { ...ME, displayName: 'Renamed elsewhere', version: 7 };
    const personal = section('Personal data');
    await user.type(within(personal).getByLabelText('Display name'), '!');
    await user.click(within(personal).getByRole('button', { name: 'Save' }));
    expect(await within(personal).findByText(/Someone else has changed this entry/)).toBeInTheDocument();
    await user.click(within(personal).getByRole('button', { name: 'Reload' }));
    await vi.waitFor(() => expect(within(personal).getByLabelText('Display name')).toHaveValue('Renamed elsewhere'));
  });

  it('W23.5, W00.7: a name changed in another tab is not overwritten after a language switch here: 409, "reload"',
    async () => {
      const { server, user } = await renderProfile();
      server.user = { ...ME, displayName: 'Renamed elsewhere', version: 7 }; // another tab
      await user.type(within(section('Personal data')).getByLabelText('Display name'), '!');
      // the switch meets the other tab's version and is saved on top: this tab's user now carries the newer version
      await user.click(within(section('Language and display')).getByRole('radio', { name: 'Deutsch' }));
      await vi.waitFor(() => expect(server.requestsTo('PATCH', '/api/v1/me')).toHaveLength(2));
      const personal = await screen.findByRole('region', { name: 'Persönliche Daten' });
      expect(within(personal).getByLabelText('Anzeigename')).toHaveValue('Alex Example!');
      await user.click(within(personal).getByRole('button', { name: 'Speichern' }));
      expect(await within(personal).findByText(/inzwischen geändert/)).toBeInTheDocument();
      expect(await server.requestsTo('PATCH', '/api/v1/me')[2]?.json()).toEqual({ displayName: 'Alex Example!',
        version: 3 }); // the version the input is based on, not the session's newer one
      expect(server.user?.displayName).toBe('Renamed elsewhere');
      await user.click(within(personal).getByRole('button', { name: 'Neu laden' }));
      await vi.waitFor(() => expect(within(personal).getByLabelText('Anzeigename')).toHaveValue('Renamed elsewhere'));
    });

  it('W23.5, Q-UX-6: the colour scheme applies at once and is stored at the user (one source with the menu)',
    async () => {
      const { server, user } = await renderProfile();
      const display = section('Language and display');
      await user.click(within(display).getByRole('radio', { name: 'Dark' }));
      expect(document.documentElement.classList.contains(DARK_SCHEME_CLASS)).toBe(true);
      await vi.waitFor(() => expect(server.requestsTo('PUT', '/api/v1/me/settings')).toHaveLength(1));
      await user.click(screen.getByRole('button', { name: /User menu/ }));
      const dark = await screen.findByRole('menuitem', { name: 'Dark' });
      expect(dark.querySelector('[aria-current="true"]') ?? dark.closest('[aria-current="true"]')).not.toBeNull();
    });

  it('W23.5, W01.3: password change – mismatch and a wrong current password at the field, then success',
    async () => {
      const { server, user } = await renderProfile();
      const password = section('Password');
      await user.type(within(password).getByLabelText('Current password'), 'wrong-one');
      await user.type(within(password).getByLabelText('New password'), 'a-new-password');
      await user.type(within(password).getByLabelText('Repeat the new password'), 'a-new-passw0rd');
      await user.click(within(password).getByRole('button', { name: 'Change password' }));
      expect(await within(password).findByText('The two new passwords differ.')).toBeInTheDocument();
      expect(server.requestsTo('PUT', '/api/v1/me/password')).toHaveLength(0);

      await user.clear(within(password).getByLabelText('Repeat the new password'));
      await user.type(within(password).getByLabelText('Repeat the new password'), 'a-new-password');
      await user.click(within(password).getByRole('button', { name: 'Change password' }));
      expect(await within(password).findByText('The password is wrong.')).toBeInTheDocument();
      expect(within(password).getByLabelText('Current password')).toHaveAttribute('aria-invalid', 'true');

      await user.clear(within(password).getByLabelText('Current password'));
      await user.type(within(password).getByLabelText('Current password'), CURRENT_PASSWORD);
      await user.click(within(password).getByRole('button', { name: 'Change password' }));
      expect(await within(password).findByText(/Your password has been changed. You have been signed out in your other/))
        .toBeInTheDocument();
      expect(await server.requestsTo('PUT', '/api/v1/me/password')[1]?.json())
        .toEqual({ currentPassword: CURRENT_PASSWORD, newPassword: 'a-new-password' });
      expect(within(password).getByLabelText('Current password')).toHaveValue('');
      expect(within(password).getByLabelText('New password')).toHaveValue('');
    });

  it('W23.5, W00.7, D13: an empty password form sends nothing; the rules are the hint of the new password',
    async () => {
      const { server, user } = await renderProfile();
      const password = section('Password');
      expect(within(password).getByLabelText('New password')).toHaveAccessibleDescription('At least 8 characters and '
        + 'at most 72 bytes – letters such as ä, ö, ü and emoji count as more than one byte; not your user name and not '
        + 'your current password.');
      await user.click(within(password).getByRole('button', { name: 'Change password' }));
      expect(within(password).getAllByText('Please fill in this field.')).toHaveLength(3);
      expect(within(password).getByLabelText('Current password')).toHaveFocus();
      expect(server.requestsTo('PUT', '/api/v1/me/password')).toHaveLength(0);
    });

  it('W23.5, D13: the password rules of the server stand at the new password', async () => {
    const { user } = await renderProfile();
    const password = section('Password');
    await user.type(within(password).getByLabelText('Current password'), CURRENT_PASSWORD);
    await user.type(within(password).getByLabelText('New password'), 'short');
    await user.type(within(password).getByLabelText('Repeat the new password'), 'short');
    await user.click(within(password).getByRole('button', { name: 'Change password' }));
    expect(await within(password).findByText('The password must have at least 8 characters.')).toBeInTheDocument();
  });

  it('W23.5, Q-SEC-3: own tokens are created (shown once) and revoked through /me/tokens', async () => {
    const { server, user, tokens } = await renderProfile();
    await user.click(screen.getByRole('button', { name: 'Create token' }));
    const dialog = await screen.findByRole('dialog', { name: 'New access token' });
    await user.type(within(dialog).getByLabelText('Label'), 'Laptop');
    await user.click(within(dialog).getByRole('button', { name: 'Create token' }));
    const issued = await screen.findByRole('dialog', { name: 'Access token created' });
    expect(within(issued).getByLabelText('Access token “Laptop”')).toHaveValue(ISSUED_TOKEN);
    await user.click(within(issued).getByRole('button', { name: 'Done' }));
    expect(await server.requestsTo('POST', '/api/v1/me/tokens')[0]?.json()).toEqual({ name: 'Laptop' });

    const row = screen.getByRole('rowheader', { name: 'Pixel phone' }).closest('tr') as HTMLElement;
    await user.click(within(row).getByRole('button', { name: 'Actions for Pixel phone' }));
    await user.click(within(await screen.findByRole('menuitem', { name: 'Revoke' })).getByText('Revoke'));
    await user.click(within(await screen.findByRole('alertdialog')).getByRole('button', { name: 'Revoke token' }));
    await vi.waitFor(() => expect(screen.queryByRole('rowheader', { name: 'Pixel phone' })).toBeNull());
    expect(tokens.get(0)?.map((entry) => entry.name)).toEqual(['Laptop']);
  });

  it('W23.5, A01.1: the pairing code is shown as QR code with its validity, then disappears and can be renewed',
    async () => {
      const { server, user } = await renderProfile();
      vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval', 'Date'], now: new Date('2026-12-20T12:00:00Z') });
      const pairing = section('Sign in to the app');
      expect(within(pairing).getByText('No code is shown at the moment.')).toBeInTheDocument();
      await user.click(within(pairing).getByRole('button', { name: 'Show QR code' }));
      const image = await within(pairing).findByRole('img', { name: 'QR code for signing in to the GrocMan app' });
      expect(image.querySelector('path')?.getAttribute('d')).toMatch(/^M\d+ \d+h1v1h-1z/);
      // what is drawn: the code and this server's address as the browser sees it (A01.1)
      expect(encoded.at(-1)).toBe(`grocman:pair?code=${PAIRING_CODE}&server=${encodeURIComponent(window.location.origin)}`);
      expect(within(pairing).getByText('The code expires in 5 minutes.')).toBeInTheDocument();
      // never shown as text, never stored, never in the address
      expect(document.body.textContent).not.toContain(PAIRING_CODE);
      expect(JSON.stringify({ ...window.localStorage })).not.toContain(PAIRING_CODE);

      vi.advanceTimersByTime(4 * 60 * 1000 + 30 * 1000);
      await settle();
      expect(within(pairing).getByText('The code expires in 30 seconds.')).toBeInTheDocument();
      vi.advanceTimersByTime(30 * 1000);
      await settle();
      expect(within(pairing).queryByRole('img')).toBeNull();
      expect(within(pairing).getByText('No code is shown at the moment.')).toBeInTheDocument();

      await user.click(within(pairing).getByRole('button', { name: 'Show QR code' }));
      await within(pairing).findByRole('img');
      await user.click(within(pairing).getByRole('button', { name: 'New QR code' }));
      await vi.waitFor(() => expect(server.requestsTo('POST', '/api/v1/auth/pairing')).toHaveLength(3));
    });

  it('A01.1: with a browser clock far ahead of the server the code still shows its five minutes', async () => {
    const { user } = await renderProfile();
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval', 'Date'], now: new Date('2026-12-20T12:00:00Z') });
    serverClockAheadMs = -HOUR_MS; // the server's expiry lies an hour in this browser's past
    const pairing = section('Sign in to the app');
    await user.click(within(pairing).getByRole('button', { name: 'Show QR code' }));
    await within(pairing).findByRole('img');
    vi.advanceTimersByTime(1000);
    await settle();
    expect(within(pairing).getByRole('img')).toBeInTheDocument();
    expect(within(pairing).getByText('The code expires in 5 minutes.')).toBeInTheDocument();
    vi.advanceTimersByTime(PAIRING_LIFETIME_MS);
    await settle();
    expect(within(pairing).queryByRole('img')).toBeNull();
  });

  it('A01.1: with a browser clock far behind the server the code disappears after five minutes, not later',
    async () => {
      const { user } = await renderProfile();
      vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval', 'Date'], now: new Date('2026-12-20T12:00:00Z') });
      serverClockAheadMs = HOUR_MS; // the expiry would lie 65 minutes ahead by this clock
      const pairing = section('Sign in to the app');
      await user.click(within(pairing).getByRole('button', { name: 'Show QR code' }));
      await within(pairing).findByRole('img');
      expect(within(pairing).getByText('The code expires in 5 minutes.')).toBeInTheDocument();
      vi.advanceTimersByTime(PAIRING_LIFETIME_MS);
      await settle();
      expect(within(pairing).queryByRole('img')).toBeNull();
    });

  it('A01.1: a plausible expiry of the server is kept, an implausible one counts five minutes from receipt', () => {
    const received = Date.parse('2026-12-20T12:00:00Z');
    expect(pairingDeadline('2026-12-20T12:04:58Z', received)).toBe(Date.parse('2026-12-20T12:04:58Z'));
    expect(pairingDeadline('2026-12-20T12:05:04Z', received)).toBe(Date.parse('2026-12-20T12:05:04Z'));
    expect(pairingDeadline('2026-12-20T12:05:06Z', received)).toBe(received + PAIRING_LIFETIME_MS);
    expect(pairingDeadline('2026-12-20T12:00:00Z', received)).toBe(received + PAIRING_LIFETIME_MS);
    expect(pairingDeadline('not a time', received)).toBe(received + PAIRING_LIFETIME_MS);
  });

  it('A01.1: the QR content names the code and the server as the browser sees it, percent-encoded', () => {
    expect(pairingContent('gmp_abc-DEF_1', 'https://grocman.example.org'))
      .toBe('grocman:pair?code=gmp_abc-DEF_1&server=https%3A%2F%2Fgrocman.example.org');
    expect(serverBaseUrl('https://grocman.example.org', '/')).toBe('https://grocman.example.org');
    expect(serverBaseUrl('http://192.0.2.10:8080', '/grocman/')).toBe('http://192.0.2.10:8080/grocman');
  });
});
