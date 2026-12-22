import { screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { renderApp } from '@/test/app';
import { LANGUAGE_STORAGE_KEY } from '@/app/stores/language';
import { jsonResponse, noContent, problemResponse, testUser } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';

const PENDING = testUser({ mustChangePassword: true, displayName: 'Administrator' });

async function fillIn(current: string, next: string, repeated: string): Promise<void> {
  const user = userEvent.setup();
  await user.type(screen.getByLabelText('Current password'), current);
  await user.type(screen.getByLabelText('New password'), next);
  await user.type(screen.getByLabelText('Repeat the new password'), repeated);
  await user.click(screen.getByRole('button', { name: 'Change password' }));
}

describe('forced password change (W01.3, Q-SEC-8)', () => {
  it('W01.3: after the first sign-in only the password page opens, also by direct URL', async () => {
    const { router } = await renderApp('/settings', { user: PENDING });
    expect(router.currentRoute.value.name).toBe('passwordChange');
    expect(screen.getByRole('heading', { name: 'Choose a new password' })).toBeInTheDocument();
    expect(screen.queryByRole('navigation', { name: 'Navigation' })).not.toBeInTheDocument();

    await router.push('/');
    expect(router.currentRoute.value.name).toBe('passwordChange');
  });

  it('H3: the language can be switched on the password page; it is stored at the user after the change',
    async () => {
      const { server, router } = await renderApp('/password', { user: PENDING });
      server.on('PATCH', '/api/v1/me', async (request) => {
        if (server.user?.mustChangePassword === true) {
          return problemResponse(403, 'PASSWORD_CHANGE_REQUIRED', 'Change it first.'); // the server's allow-list
        }
        const body = (await request.json()) as { language: string };
        server.user = { ...PENDING, mustChangePassword: false, language: body.language, version: 2 };
        return jsonResponse(server.user);
      });
      server.on('PUT', '/api/v1/me/password', () => {
        server.user = { ...PENDING, mustChangePassword: false, version: 1 };
        return noContent();
      });
      await userEvent.setup().click(screen.getByRole('radio', { name: 'Deutsch' }));
      expect(await screen.findByRole('heading', { name: 'Neues Passwort wählen' })).toBeInTheDocument();
      expect(document.title).toBe('Neues Passwort wählen – GrocMan');
      expect(server.requestsTo('PATCH', '/api/v1/me')).toHaveLength(0);

      const user = userEvent.setup();
      await user.type(screen.getByLabelText('Bisheriges Passwort'), 'development');
      await user.type(screen.getByLabelText('Neues Passwort'), 'a-new-password-1');
      await user.type(screen.getByLabelText('Neues Passwort wiederholen'), 'a-new-password-1');
      await user.click(screen.getByRole('button', { name: 'Passwort ändern' }));

      await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('home'));
      expect(await server.requestsTo('PATCH', '/api/v1/me')[0]?.json()).toEqual({ language: 'de', version: 1 });
      expect(await screen.findByText(/^Willkommen/)).toBeInTheDocument();
    });

  it('N1: a language chosen on the password page survives a reload and is stored at the user after the change',
    async () => {
      // The reload: the language was chosen before, so only the browser knows it; the server still has English.
      const { server, router } = await renderApp('/password', { user: PENDING, storedLanguage: 'de' });
      expect(await screen.findByRole('heading', { name: 'Neues Passwort wählen' })).toBeInTheDocument();
      server.on('PATCH', '/api/v1/me', async (request) => {
        const body = (await request.json()) as { language: string };
        server.user = { ...PENDING, mustChangePassword: false, language: body.language, version: 2 };
        return jsonResponse(server.user);
      });
      server.on('PUT', '/api/v1/me/password', () => {
        server.user = { ...PENDING, mustChangePassword: false, version: 1 };
        return noContent();
      });
      const user = userEvent.setup();
      await user.type(screen.getByLabelText('Bisheriges Passwort'), 'development');
      await user.type(screen.getByLabelText('Neues Passwort'), 'a-new-password-1');
      await user.type(screen.getByLabelText('Neues Passwort wiederholen'), 'a-new-password-1');
      await user.click(screen.getByRole('button', { name: 'Passwort ändern' }));

      await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('home'));
      expect(await server.requestsTo('PATCH', '/api/v1/me')[0]?.json()).toEqual({ language: 'de', version: 1 });
      expect(window.localStorage.getItem(LANGUAGE_STORAGE_KEY)).toBe('de');
    });

  it('H3, F2: if the language cannot be stored after the change, the password is changed and a message says so',
    async () => {
      const { server, router } = await renderApp('/password', { user: PENDING });
      server.on('PATCH', '/api/v1/me', () => problemResponse(500, 'INTERNAL_ERROR', 'Internal error.'));
      server.on('PUT', '/api/v1/me/password', () => {
        server.user = { ...PENDING, mustChangePassword: false };
        return noContent();
      });
      await userEvent.setup().click(screen.getByRole('radio', { name: 'Deutsch' }));
      await screen.findByRole('heading', { name: 'Neues Passwort wählen' });
      const user = userEvent.setup();
      await user.type(screen.getByLabelText('Bisheriges Passwort'), 'development');
      await user.type(screen.getByLabelText('Neues Passwort'), 'a-new-password-1');
      await user.type(screen.getByLabelText('Neues Passwort wiederholen'), 'a-new-password-1');
      await user.click(screen.getByRole('button', { name: 'Passwort ändern' }));

      await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('home'));
      expect(await screen.findByText('Die Sprache konnte nicht geändert werden. Bitte noch einmal versuchen.'))
        .toBeInTheDocument();
    });

  it('W01.3: signing in as administrator with a pending change leads to the password page first', async () => {
    const { router, server } = await renderApp('/login?redirect=/no-such-page');
    server.on('POST', '/api/v1/auth/login', () => {
      server.user = PENDING;
      return jsonResponse(PENDING);
    });
    const user = userEvent.setup();
    await user.type(screen.getByLabelText('User name'), 'admin');
    await user.type(screen.getByLabelText('Password'), 'development');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));

    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('passwordChange'));
    expect(router.currentRoute.value.query).toEqual({ redirect: '/no-such-page' });
  });

  it('W01.3: the new password is set and the requested page opens', async () => {
    const { router, server } = await renderApp('/?view=1', { user: PENDING });
    server.on('PUT', '/api/v1/me/password', async (request) => {
      expect(await request.json()).toEqual({ currentPassword: 'development', newPassword: 'a-long-password' });
      server.user = testUser();
      return noContent();
    });

    await fillIn('development', 'a-long-password', 'a-long-password');

    await vi.waitFor(() => expect(router.currentRoute.value.fullPath).toBe('/?view=1'));
    expect(await screen.findByRole('heading', { name: 'Start' })).toBeInTheDocument();
  });

  it('the repetition must match before anything is sent', async () => {
    const { server } = await renderApp('/password', { user: PENDING });
    await fillIn('development', 'a-long-password', 'another-password');
    expect(screen.getByText('The two new passwords differ.')).toBeInTheDocument();
    expect(server.requestsTo('PUT', '/api/v1/me/password')).toHaveLength(0);
  });

  it('D13: the password rules of the server are shown at the fields', async () => {
    const { server } = await renderApp('/password', { user: PENDING });
    server.on('PUT', '/api/v1/me/password', () => problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', {
      errors: [
        { field: 'currentPassword', code: 'WRONG_PASSWORD', message: 'The password is wrong.' },
        { field: 'newPassword', code: 'PASSWORD_TOO_SHORT', message: 'The password must have at least 8 characters.' },
      ],
    }));

    await fillIn('wrong', 'short', 'short');

    expect(await screen.findByText('The password is wrong.')).toBeInTheDocument();
    expect(screen.getByText('The password must have at least 8 characters.')).toBeInTheDocument();
    expect(screen.getByLabelText('New password')).toHaveAttribute('aria-describedby',
      'password-new-hint password-new-errors');
    expect(screen.queryByText('Invalid input.')).not.toBeInTheDocument();
  });

  it('W01.3, W00.7: an empty form sends nothing; each empty field says so and the first one gets the focus',
    async () => {
      const { server } = await renderApp('/password', { user: PENDING });
      const user = userEvent.setup();
      await user.click(screen.getByRole('button', { name: 'Change password' }));
      for (const label of ['Current password', 'New password', 'Repeat the new password']) {
        expect(screen.getByLabelText(label)).toHaveAttribute('aria-invalid', 'true');
        expect(screen.getByLabelText(label)).toHaveAccessibleDescription(expect.stringContaining(
          'Please fill in this field.'));
      }
      expect(screen.getByLabelText('Current password')).toHaveFocus();
      expect(server.requestsTo('PUT', '/api/v1/me/password')).toHaveLength(0);

      await user.type(screen.getByLabelText('Current password'), 'development');
      await user.click(screen.getByRole('button', { name: 'Change password' }));
      expect(screen.getByLabelText('Current password')).not.toHaveAttribute('aria-invalid');
      expect(screen.getByLabelText('New password')).toHaveFocus();
      expect(screen.queryByText('The two new passwords differ.')).toBeNull();
      expect(server.requestsTo('PUT', '/api/v1/me/password')).toHaveLength(0);
    });

  it('W01.3, D13: the rules of the server are shown at the new password before anything is typed', async () => {
    await renderApp('/password', { user: PENDING });
    expect(screen.getByLabelText('New password')).toHaveAccessibleDescription('At least 8 characters and at most 72 '
      + 'bytes – letters such as ä, ö, ü and emoji count as more than one byte; not your user name and not your current '
      + 'password.');
    await userEvent.setup().click(screen.getByRole('radio', { name: 'Deutsch' }));
    expect(await screen.findByLabelText('Neues Passwort')).toHaveAccessibleDescription('Mindestens 8 Zeichen und '
      + 'höchstens 72 Byte – Buchstaben wie ä, ö, ü und Emojis zählen als mehr als ein Byte; nicht Ihr Benutzername und '
      + 'nicht Ihr bisheriges Passwort.');
  });

  it('other failures are reported above the button', async () => {
    const { server } = await renderApp('/password', { user: PENDING });
    server.on('PUT', '/api/v1/me/password', () => Promise.reject(new TypeError('offline')));
    await fillIn('development', 'a-long-password', 'a-long-password');
    expect(await screen.findByText('The password could not be changed. Please try again.')).toBeInTheDocument();

    server.on('PUT', '/api/v1/me/password', () => problemResponse(409, 'CONCURRENT_MODIFICATION', 'Changed.'));
    await userEvent.setup().click(screen.getByRole('button', { name: 'Change password' }));
    expect(await screen.findByText('Changed.')).toBeInTheDocument();
  });

  it('W01.3: the only other way out is signing out', async () => {
    const { router, server } = await renderApp('/password', { user: PENDING });
    await userEvent.setup().click(screen.getByRole('button', { name: 'Sign out' }));
    await vi.waitFor(() => expect(router.currentRoute.value.name).toBe('login'));
    expect(server.requestsTo('POST', '/api/v1/auth/logout')).toHaveLength(1);
    expect(server.user).toBeNull();
  });

  it('without a pending change the password page forwards to the start page', async () => {
    const { router } = await renderApp('/password', { user: testUser() });
    expect(router.currentRoute.value.name).toBe('home');
  });

  it('M1-W0b (D) Q-I18N-3, W01.3: the server\'s reasons follow a language switch, at the fields and above the button',
    async () => {
      const { server } = await renderApp('/password', { user: PENDING });
      const user = userEvent.setup();
      server.on('PUT', '/api/v1/me/password', () => problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', {
        errors: [{ field: 'newPassword', code: 'PASSWORD_TOO_SHORT', message: 'An English field message.' }] }));
      await fillIn('development', 'a-long-password', 'a-long-password');
      expect(await screen.findByText('An English field message.')).toBeInTheDocument();
      await switchLanguage(server, user, 'Deutsch');
      expect(screen.queryByText('An English field message.')).toBeNull();
      expect(screen.getByLabelText('Neues Passwort')).toHaveAttribute('aria-invalid', 'true');
      server.on('PUT', '/api/v1/me/password', () => problemResponse(409, 'CONCURRENT_MODIFICATION', 'Ein Grund.'));
      await user.click(screen.getByRole('button', { name: 'Passwort ändern' }));
      expect(await screen.findByText('Ein Grund.')).toBeInTheDocument();
      await switchLanguage(server, user, 'English');
      expect(screen.queryByText('Ein Grund.')).toBeNull();
      expect(screen.getByText(/^The reason given by the server is not available in this language\./)).toBeInTheDocument();
    });
});
