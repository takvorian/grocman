import { screen } from '@testing-library/vue';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { renderApp, settle } from '@/test/app';
import { routeIs } from '@/test/events';
import { jsonResponse, problemResponse, testUser } from '@/test/fakeServer';
import { switchLanguage } from '@/test/languageSwitch';
import { LANGUAGE_STORAGE_KEY } from '@/app/stores/language';
import { reportedMissingKeys } from '@/shared/i18n';

async function signIn(username: string, password: string): Promise<void> {
  const user = userEvent.setup();
  await user.type(screen.getByLabelText('User name'), username);
  await user.type(screen.getByLabelText('Password'), password);
  await user.click(screen.getByRole('button', { name: 'Sign in' }));
}

afterEach(() => {
  vi.useRealTimers();
});

describe('sign-in (W01)', () => {
  it('W01.1: user name, password, stay signed in, language switcher and the APK link; only sign-in texts', async () => {
    const { router, server } = await renderApp('/');
    expect(router.currentRoute.value.name).toBe('login');
    expect(screen.getByRole('heading', { name: 'GrocMan' })).toBeInTheDocument();
    expect(screen.getByText('Grocery Management System')).toBeInTheDocument();
    expect(screen.getByLabelText('User name')).toHaveAttribute('autocomplete', 'username');
    expect(screen.getByLabelText('Password')).toHaveAttribute('type', 'password');
    expect(screen.getByLabelText('Stay signed in')).not.toBeChecked();
    expect(screen.getByRole('radiogroup', { name: 'Language' })).toBeInTheDocument();
    const apk = screen.getByRole('link', { name: 'Download the Android app' });
    expect(apk).toHaveAttribute('href', '/download/grocman.apk');
    expect(apk).not.toHaveAttribute('download'); // H8: the server decides how the file is delivered
    expect(document.title).toBe('Sign in – GrocMan');
    expect(server.requestsTo('GET', '/api/v1/i18n/en')).toHaveLength(1);
    expect(reportedMissingKeys()).toEqual(new Set());
  });

  it('W01.1: signs in and opens the originally requested page', async () => {
    const { router, server } = await renderApp('/no-such-page?x=1');
    expect(router.currentRoute.value.query).toEqual({ redirect: '/no-such-page?x=1' });
    server.on('POST', '/api/v1/auth/login', async (request) => {
      const body = (await request.json()) as { rememberMe: boolean };
      server.user = testUser({ displayName: 'Alex' });
      expect(body.rememberMe).toBe(true);
      return jsonResponse(server.user);
    });

    await userEvent.setup().click(screen.getByLabelText('Stay signed in'));
    await signIn('alex', 'secret');

    await routeIs(router, (route) => expect(route.fullPath).toBe('/no-such-page?x=1'));
    expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument();
  });

  it('W01.2: a failure does not reveal whether user name or password was wrong', async () => {
    const { server, router } = await renderApp('/login');
    server.on('POST', '/api/v1/auth/login', () => problemResponse(401, 'INVALID_CREDENTIALS',
      'The user name or the password is wrong.'));

    await signIn('alex', 'wrong');

    expect(await screen.findByRole('alert')).toHaveTextContent('The user name or the password is wrong.');
    expect(screen.getByLabelText('Password')).toHaveValue('');
    expect(router.currentRoute.value.name).toBe('login');
  });

  it('W01.2, Q-SEC-4: the lock-out shows the waiting time of the answer in the chosen language', async () => {
    const { server } = await renderApp('/login', { storedLanguage: 'de' });
    server.on('POST', '/api/v1/auth/login', () => problemResponse(429, 'LOGIN_LOCKED', 'Gesperrt.',
      { headers: { 'Retry-After': '300' } }));
    const user = userEvent.setup();

    await user.type(screen.getByLabelText('Benutzername'), 'alex');
    await user.type(screen.getByLabelText('Passwort'), 'wrong');
    await user.click(screen.getByRole('button', { name: 'Anmelden' }));

    expect(await screen.findByRole('alert'))
      .toHaveTextContent('Zu viele Fehlversuche. Sie können sich in 5 Minuten wieder anmelden.');
  });

  it('L5, W01.2: the remaining waiting time counts down and the lock message goes when the time is up', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval', 'Date'], now: new Date('2026-12-19T10:00:00Z') });
    const { server } = await renderApp('/login');
    server.on('POST', '/api/v1/auth/login', () => problemResponse(429, 'LOGIN_LOCKED', 'Locked.',
      { headers: { 'Retry-After': '65' } }));
    await signIn('alex', 'wrong');
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('You can sign in again in 2 minutes.');

    await vi.advanceTimersByTimeAsync(6_000);
    expect(screen.getByRole('alert')).toHaveTextContent('You can sign in again in 59 seconds.');
    await vi.advanceTimersByTimeAsync(49_000);
    expect(screen.getByRole('alert')).toHaveTextContent('You can sign in again in 10 seconds.');

    await vi.advanceTimersByTimeAsync(10_000);
    await settle();
    expect(screen.queryByRole('alert')).toBeNull();
    expect(vi.getTimerCount()).toBe(0);
  });

  it('N7, L5: leaving the sign-in page while locked stops the countdown', async () => {
    vi.useFakeTimers({ toFake: ['setInterval', 'clearInterval', 'Date'], now: new Date('2026-12-19T10:00:00Z') });
    const { server, view } = await renderApp('/login');
    server.on('POST', '/api/v1/auth/login', () => problemResponse(429, 'LOGIN_LOCKED', 'Locked.',
      { headers: { 'Retry-After': '300' } }));
    await signIn('alex', 'wrong');
    await screen.findByRole('alert');
    expect(vi.getTimerCount()).toBe(1);

    view.unmount();
    expect(vi.getTimerCount()).toBe(0);
  });

  it('a server that cannot be reached is reported', async () => {
    const { server } = await renderApp('/login');
    server.on('POST', '/api/v1/auth/login', () => Promise.reject(new TypeError('offline')));
    await signIn('alex', 'secret');
    expect(await screen.findByRole('alert'))
      .toHaveTextContent('The server cannot be reached. Please try again later.');
  });

  it('W00.7: field errors of the server stand at the field', async () => {
    const { server } = await renderApp('/login');
    server.on('POST', '/api/v1/auth/login', () => problemResponse(400, 'VALIDATION_FAILED', 'Invalid input.', {
      errors: [{ field: 'username', code: 'SIZE', message: 'At most 200 characters.' }],
    }));
    await signIn('a'.repeat(5), 'secret');
    expect(await screen.findByText('At most 200 characters.')).toBeInTheDocument();
    expect(screen.getByLabelText('User name')).toHaveAttribute('aria-describedby', 'login-username-errors');
  });

  it('W01.1, W00.3: the language switcher works before sign-in and the choice is remembered', async () => {
    const { language } = await renderApp('/login');
    await userEvent.setup().click(screen.getByRole('radio', { name: 'Deutsch' }));

    expect(await screen.findByRole('button', { name: 'Anmelden' })).toBeInTheDocument();
    expect(screen.getByRole('radio', { name: 'Deutsch' })).toBeChecked();
    expect(document.title).toBe('Anmelden – GrocMan');
    expect(screen.getByLabelText('Benutzername')).toBeInTheDocument();
    expect(language.current).toBe('de');
    expect(document.documentElement.lang).toBe('de');
    expect(window.localStorage.getItem(LANGUAGE_STORAGE_KEY)).toBe('de');
  });

  it('F2: a language whose texts cannot be loaded is not switched to, and a message says so', async () => {
    const { language, server } = await renderApp('/login');
    server.on('GET', '/api/v1/i18n/de', () => problemResponse(500, 'INTERNAL', 'Error.'));
    await userEvent.setup().click(screen.getByRole('radio', { name: 'Deutsch' }));
    await settle();

    expect(await screen.findByText('The language could not be changed. Please try again.')).toBeInTheDocument();
    expect(language.current).toBe('en');
    expect(screen.getByRole('radio', { name: 'English' })).toBeChecked();
    expect(screen.getByRole('radio', { name: 'Deutsch' })).not.toBeChecked();
    expect(window.localStorage.getItem(LANGUAGE_STORAGE_KEY)).toBeNull();
  });

  it('a signed-in user who opens the sign-in page goes to the start page', async () => {
    const { router } = await renderApp('/login', { user: testUser() });
    expect(router.currentRoute.value.name).toBe('home');
  });

  it('M1-W0b (D) Q-I18N-3, W01.2: after a language switch the server\'s reason is replaced, and back it is', async () => {
    const { server } = await renderApp('/login');
    const user = userEvent.setup();
    server.on('POST', '/api/v1/auth/login', () => problemResponse(400, 'VALIDATION_FAILED', 'An English reason.', {
      errors: [{ field: 'username', code: 'SIZE', message: 'An English field message.' }] }));
    await signIn('alex', 'secret');
    expect(await screen.findByText('An English field message.')).toBeInTheDocument();
    await switchLanguage(server, user, 'Deutsch');
    expect(screen.queryByText(/An English/)).toBeNull();
    expect(screen.getByRole('alert')).toHaveTextContent('Die Anmeldung ist fehlgeschlagen. Bitte noch einmal versuchen.');
    await switchLanguage(server, user, 'English');
    expect(screen.getByText('An English reason.')).toBeInTheDocument();
    expect(screen.getByText('An English field message.')).toBeInTheDocument();
    expect(reportedMissingKeys()).toEqual(new Set());
  });
});
