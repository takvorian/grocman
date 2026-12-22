import { screen, within } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import type { Router } from 'vue-router';
import { FEATURES } from '@/app/features/registry';
import { renderApp, settle, type AppOptions } from '@/test/app';
import { demoFeature } from '@/test/demo/demoFeature';
import { demoItem, installDemoServer } from '@/test/demo/demoServer';
import { arrivalAt, attributeSet } from '@/test/events';
import { installationSettings, jsonResponse, problemResponse, testUser, type FakeServer } from '@/test/fakeServer';
import {
  BROWSER_COLOR_SCHEME_STORAGE_KEY, COLOR_SCHEME_STORAGE_KEY, DARK_SCHEME_CLASS,
} from '@/shared/composables/useColorScheme';
import {
  DEFAULT_CURRENCY, DEFAULT_TIME_ZONE, DEFAULT_WEEK_START, installationCurrency, installationTimeZone,
  installationWeekStart,
} from '@/shared/format';

const MY_SETTINGS = '/api/v1/me/settings';

function dark(): boolean {
  return document.documentElement.classList.contains(DARK_SCHEME_CLASS);
}

/** Renders the app with a colour scheme stored in this browser before the start. */
async function start(path: string, options: AppOptions & { browserChoice?: string } = {}) {
  const app = await renderApp(path, {
    ...options,
    before: (server) => {
      if (options.browserChoice !== undefined) {
        window.localStorage.setItem(COLOR_SCHEME_STORAGE_KEY, options.browserChoice);
        window.localStorage.setItem(BROWSER_COLOR_SCHEME_STORAGE_KEY, options.browserChoice);
      }
      options.before?.(server);
    },
  });
  return { ...app, user: userEvent.setup() };
}

/**
 * Opens the user menu and waits for the menu itself: its module is loaded with the first click, which under load takes
 * longer than the deadline of a search for its entries.
 */
async function openUserMenu(user: ReturnType<typeof userEvent.setup>): Promise<void> {
  const button = screen.getByRole('button', { name: /User menu/ });
  await user.click(button);
  await attributeSet(button, 'aria-expanded', 'true');
}

async function chooseScheme(user: ReturnType<typeof userEvent.setup>, name: string): Promise<void> {
  await openUserMenu(user);
  const item = screen.getByRole('menuitem', { name });
  await user.click(within(item).getByText(name));
}

async function putBodies(server: { requestsTo(method: string, path: string): Request[] }): Promise<unknown[]> {
  return Promise.all(server.requestsTo('PUT', MY_SETTINGS).map((request) => request.clone().json()));
}

describe('colour scheme at the user (Q-UX-6)', () => {
  it('Q-UX-6: the user\'s stored scheme applies at the start and is copied into the browser', async () => {
    await start('/', { user: testUser(), browserChoice: 'light',
      before: (server) => {
        server.userColorScheme = { value: 'DARK', version: 2 };
      } });
    expect(dark()).toBe(true);
    expect(window.localStorage.getItem(COLOR_SCHEME_STORAGE_KEY)).toBe('dark');
  });

  it('Q-UX-6: a choice is stored at the user (first without, then with the version)', async () => {
    const { server, user } = await start('/', { user: testUser() });
    await chooseScheme(user, 'Dark');
    await vi.waitFor(() => expect(server.userColorScheme).toEqual({ value: 'DARK', version: 0 }));
    await chooseScheme(user, 'Light');
    await vi.waitFor(() => expect(server.userColorScheme).toEqual({ value: 'LIGHT', version: 1 }));
    expect(await putBodies(server)).toEqual([
      { settings: [{ key: 'user.colorScheme', value: 'DARK' }] },
      { settings: [{ key: 'user.colorScheme', value: 'LIGHT', version: 0 }] },
    ]);
    expect(dark()).toBe(false);
  });

  it('Q-UX-6: a change on another device meanwhile (409) is resolved in favour of the latest choice', async () => {
    const { server, user } = await start('/', { user: testUser(),
      before: (fake) => {
        fake.userColorScheme = { value: 'LIGHT', version: 0 };
      } });
    server.userColorScheme = { value: 'SYSTEM', version: 3 }; // another device
    await chooseScheme(user, 'Dark');
    await vi.waitFor(() => expect(server.userColorScheme).toEqual({ value: 'DARK', version: 4 }));
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('Q-UX-6: the next start shows the scheme chosen on another device', async () => {
    await start('/', { user: testUser(), browserChoice: 'dark',
      before: (server) => {
        server.userColorScheme = { value: 'LIGHT', version: 7 };
      } });
    expect(dark()).toBe(false);
    expect(window.localStorage.getItem(COLOR_SCHEME_STORAGE_KEY)).toBe('light');
  });

  it('Q-UX-6: before sign-in the browser\'s choice applies; without the user\'s own choice it stays after sign-in',
    async () => {
      const { server } = await start('/login', { browserChoice: 'dark',
        before: (fake) => {
          fake.settings = installationSettings({ 'general.colorScheme': 'LIGHT' });
        } });
      expect(dark()).toBe(true);
      const user = userEvent.setup();
      server.on('POST', '/api/v1/auth/login', () => {
        server.user = testUser();
        return new Response(JSON.stringify(server.user), { headers: { 'Content-Type': 'application/json' } });
      });
      await user.type(screen.getByLabelText('User name'), 'alex');
      await user.type(screen.getByLabelText('Password'), 'secret');
      await user.click(screen.getByRole('button', { name: 'Sign in' }));
      await vi.waitFor(() => expect(server.requestsTo('GET', MY_SETTINGS)).toHaveLength(1));
      await settle();
      expect(dark()).toBe(true);
      expect(server.requestsTo('PUT', MY_SETTINGS)).toHaveLength(0);
    });

  it('Q-UX-6: without any choice the installation\'s default applies (not stored in the browser)', async () => {
    await start('/', { user: testUser(),
      before: (server) => {
        server.settings = installationSettings({ 'general.colorScheme': 'DARK' });
      } });
    expect(dark()).toBe(true);
    expect(window.localStorage.getItem(COLOR_SCHEME_STORAGE_KEY)).toBeNull();
  });

  it('Q-UX-6: a failed save says so once; the scheme applies in this browser all the same', async () => {
    const { user } = await start('/', { user: testUser(),
      before: (server) => server.on('PUT', MY_SETTINGS, () => problemResponse(500, 'INTERNAL', 'Boom')) });
    await chooseScheme(user, 'Dark');
    expect(await screen.findByText(
      'The colour scheme applies in this browser, but it could not be saved for your other devices.'))
      .toBeInTheDocument();
    expect(dark()).toBe(true);
    expect(window.localStorage.getItem(COLOR_SCHEME_STORAGE_KEY)).toBe('dark');
  });

  it('Q-UX-6: signed out, a choice stays in the browser and nothing is sent', async () => {
    const { server } = await start('/login');
    expect(server.requestsTo('GET', MY_SETTINGS)).toHaveLength(0);
    expect(server.requestsTo('GET', '/api/v1/settings')).toHaveLength(0);
  });
});

describe('colour scheme between users of one browser (Q-UX-6)', () => {
  async function signInAs(server: FakeServer, router: Router, colorScheme: string | null): Promise<void> {
    server.on('POST', '/api/v1/auth/login', () => {
      server.user = testUser({ username: 'admin' });
      server.userColorScheme = colorScheme === null ? { value: null } : { value: colorScheme, version: 0 };
      return jsonResponse(server.user);
    });
    const user = userEvent.setup();
    await user.type(screen.getByLabelText('User name'), 'admin');
    await user.type(screen.getByLabelText('Password'), 'secret');
    const arrived = arrivalAt(router, '/');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));
    await arrived;
    await settle();
  }

  async function signOut(user: ReturnType<typeof userEvent.setup>, router: Router): Promise<void> {
    await openUserMenu(user);
    const arrived = arrivalAt(router, '/login');
    await user.click(within(screen.getByRole('menuitem', { name: 'Sign out' })).getByText('Sign out'));
    await arrived;
    await settle();
    expect(screen.getByRole('button', { name: 'Sign in' })).toBeInTheDocument();
  }

  it('Q-UX-6: the next user without an own scheme does not get the previous user\'s', async () => {
    const { user, server, router } = await start('/', { user: testUser({ username: 'user01' }),
      before: (fake) => {
        fake.userColorScheme = { value: 'DARK', version: 0 };
      } });
    expect(dark()).toBe(true);
    await signOut(user, router);
    expect(dark()).toBe(true); // the sign-in page keeps the last scheme
    await signInAs(server, router, null);
    expect(dark()).toBe(false);
    expect(window.localStorage.getItem(COLOR_SCHEME_STORAGE_KEY)).toBeNull();
  });

  it('Q-UX-6: the next user without an own scheme gets the browser\'s own choice, not the previous user\'s',
    async () => {
      const { user, server, router } = await start('/', { user: testUser({ username: 'user01' }), browserChoice: 'light',
        before: (fake) => {
          fake.userColorScheme = { value: 'DARK', version: 0 };
          fake.settings = installationSettings({ 'general.colorScheme': 'DARK' });
        } });
      expect(dark()).toBe(true);
      await signOut(user, router);
      await signInAs(server, router, null);
      expect(dark()).toBe(false);
      expect(window.localStorage.getItem(COLOR_SCHEME_STORAGE_KEY)).toBe('light');
    });

  it.each([
    [null, 'SYSTEM', false, null],
    [null, 'DARK', true, null],
    ['light', 'DARK', true, 'light'],
    ['dark', 'LIGHT', false, 'dark'],
  ] as const)('M1-W0b (A5) Q-UX-6: the next user with a pending password change gets the scheme of /me (own or the '
    + 'installation\'s default), never the previous user\'s (browser: %s, /me: %s)',
    async (browserChoice, ownScheme, expectedDark, kept) => {
      const { user, server, router } = await start('/', { user: testUser({ username: 'user01' }),
        ...(browserChoice === null ? {} : { browserChoice }),
        before: (fake) => {
          fake.userColorScheme = { value: expectedDark ? 'LIGHT' : 'DARK', version: 0 };
        } });
      expect(dark()).toBe(!expectedDark);
      await signOut(user, router);
      server.on('POST', '/api/v1/auth/login', () => {
        server.user = testUser({ username: 'family', mustChangePassword: true, colorScheme: ownScheme });
        return jsonResponse(server.user);
      });
      await user.type(screen.getByLabelText('User name'), 'family');
      await user.type(screen.getByLabelText('Password'), 'secret');
      const arrived = arrivalAt(router, '/password');
      await user.click(screen.getByRole('button', { name: 'Sign in' }));
      await arrived;
      await settle();
      expect(screen.getByRole('heading', { name: 'Choose a new password' })).toBeInTheDocument();
      expect(dark()).toBe(expectedDark);
      expect(window.localStorage.getItem(COLOR_SCHEME_STORAGE_KEY)).toBe(kept);
      expect(server.requestsTo('GET', MY_SETTINGS)).toHaveLength(1); // only the first user's start
    });

  it('M1-W0b (A5) Q-UX-6: with a pending password change the scheme of /me applies at the start too', async () => {
    await start('/password', { browserChoice: 'light',
      user: testUser({ mustChangePassword: true, colorScheme: 'DARK' }) });
    expect(dark()).toBe(true);
  });

  it('M1-W0b (A5) Q-UX-6: own settings that cannot be read: the scheme of /me applies', async () => {
    await start('/', { user: testUser({ colorScheme: 'DARK' }),
      before: (server) => server.on('GET', MY_SETTINGS, () => problemResponse(500, 'INTERNAL', 'Boom')) });
    expect(dark()).toBe(true);
  });

  it('Q-UX-6: two quick choices end with the later one on the server (saves one after the other)', async () => {
    let releaseFirst: (() => void) | undefined;
    const { server, user } = await start('/', { user: testUser() });
    const original = server.handlerFor('PUT', MY_SETTINGS);
    server.on('PUT', MY_SETTINGS, async (request) => {
      const body = await request.clone().json() as { settings: { value: string }[] };
      if (body.settings[0]?.value === 'DARK') {
        await new Promise<void>((resolve) => {
          releaseFirst = resolve;
        });
      }
      return original(request);
    });
    await chooseScheme(user, 'Dark');
    await vi.waitFor(() => expect(releaseFirst).toBeDefined());
    await chooseScheme(user, 'Light');
    await settle();
    releaseFirst?.();
    await vi.waitFor(() => expect(server.userColorScheme).toEqual({ value: 'LIGHT', version: 1 }));
    expect(await putBodies(server)).toEqual([
      { settings: [{ key: 'user.colorScheme', value: 'DARK' }] },
      { settings: [{ key: 'user.colorScheme', value: 'LIGHT', version: 0 }] },
    ]);
  });
});

describe('installation settings in the client (Q-NF-5)', () => {
  it('Q-NF-5: time zone, currency and week start come from the server and the formatters use them', async () => {
    await renderApp('/demo', { user: testUser(), features: [...FEATURES, demoFeature],
      before: (server) => {
        server.settings = installationSettings({ 'general.timeZone': 'America/New_York', 'general.currency': 'USD',
          'general.weekStart': 'MONDAY' });
        server.views.set('demo.items', { version: 0, content: { columns: { updatedAt: true } } });
        installDemoServer(server, [demoItem(1, { price: 2.5, updatedAt: '2026-12-18T03:30:00Z' })]);
      } });
    const row = (await screen.findAllByRole('row'))[1] as HTMLElement;
    await vi.waitFor(() => expect(within(row).getByText('$2.50')).toBeInTheDocument());
    expect(within(row).getByText('12/17/2026, 10:30 PM')).toBeInTheDocument();
    expect(installationTimeZone.value).toBe('America/New_York');
    expect(installationCurrency.value).toBe('USD');
    expect(installationWeekStart.value).toBe('MONDAY');
  });

  it('Q-NF-5: a setting without stored value (never set or reset) applies the server\'s default', async () => {
    await start('/', { user: testUser(),
      before: (server) => {
        server.settings = installationSettings({ 'general.weekStart': 'SUNDAY' }).map((setting) => {
          if (setting.key !== 'general.currency') {
            return setting;
          }
          const unset = { ...setting, defaultValue: 'CHF' };
          delete unset.value;
          return unset;
        });
      } });
    expect(installationCurrency.value).toBe('CHF');
    expect(installationWeekStart.value).toBe('SUNDAY');
  });

  it('Q-NF-5: after sign-out the documented defaults apply again', async () => {
    const { user } = await start('/', { user: testUser(),
      before: (server) => {
        server.settings = installationSettings({ 'general.timeZone': 'Asia/Tokyo', 'general.currency': 'JPY',
          'general.weekStart': 'SUNDAY' });
      } });
    expect(installationTimeZone.value).toBe('Asia/Tokyo');
    await openUserMenu(user);
    await user.click(within(screen.getByRole('menuitem', { name: 'Sign out' })).getByText('Sign out'));
    await vi.waitFor(() => expect(installationTimeZone.value).toBe(DEFAULT_TIME_ZONE));
    expect(installationCurrency.value).toBe(DEFAULT_CURRENCY);
    expect(installationWeekStart.value).toBe(DEFAULT_WEEK_START);
  });

  it('Q-NF-5: settings that cannot be read leave the defaults; the start goes on', async () => {
    await start('/', { user: testUser(),
      before: (server) => {
        server.on('GET', '/api/v1/settings', () => problemResponse(500, 'INTERNAL', 'Boom'));
        server.on('GET', MY_SETTINGS, () => problemResponse(500, 'INTERNAL', 'Boom'));
      } });
    expect(screen.getByRole('heading', { name: 'Start' })).toBeInTheDocument();
    expect(installationTimeZone.value).toBe(DEFAULT_TIME_ZONE);
  });

  it('Q-NF-5: with a pending password change no setting is read (the server would refuse)', async () => {
    const { server } = await start('/password', { user: testUser({ mustChangePassword: true }) });
    expect(server.requestsTo('GET', '/api/v1/settings')).toHaveLength(0);
    expect(server.requestsTo('GET', MY_SETTINGS)).toHaveLength(0);
  });
});
