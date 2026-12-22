import { describe, expect, it, vi } from 'vitest';
import { setUpApp, type TestApp } from '@/test/app';
import { jsonResponse, LANGUAGES, testUser } from '@/test/fakeServer';
import { appI18n } from '@/shared/i18n';
import { LANGUAGE_STORAGE_KEY } from './language';

const t = (key: string) => appI18n.global.t(key);

/** Like the session store at start: the languages first, then the texts. */
async function start(app: TestApp, user: Parameters<TestApp['language']['start']>[0]): Promise<void> {
  await app.language.loadLanguages();
  await app.language.start(user);
}

async function choose(app: TestApp, code: string): Promise<void> {
  (await app.language.prepare(code))();
}

describe('language store (W00.3, Q-I18N-3)', () => {
  it('W00.3: without user and browser choice the server default applies; only sign-in texts', async () => {
    const app = setUpApp();
    const { language } = app;
    await start(app, null);
    expect(language.current).toBe('en');
    expect(language.languages.map((entry) => entry.code)).toEqual(['de', 'en']);
    expect(t('web.login.submit')).toBe('Sign in');
    expect(t('common.app.name')).toBe('GrocMan');
    expect(t('web.nav.stock')).toBe('web.nav.stock');
    expect(document.documentElement.lang).toBe('en');
  });

  it('W00.3: the browser choice wins over the default, the user language over both', async () => {
    const app = setUpApp({ storedLanguage: 'de' });
    await start(app, null);
    expect(app.language.current).toBe('de');
    expect(t('web.login.submit')).toBe('Anmelden');

    const second = setUpApp({ storedLanguage: 'de', user: testUser() });
    await start(second, testUser({ language: 'en' }));
    expect(second.language.current).toBe('en');
    expect(t('web.nav.stock')).toBe('Stock');
  });

  it('N1: before sign-in the browser languages come after the stored choice, best match among the active ones',
    async () => {
      vi.spyOn(window.navigator, 'languages', 'get').mockReturnValue(['fr-FR', 'de-AT', 'en']);
      const app = setUpApp();
      expect(app.language.current).toBe('de'); // built-in texts and server texts agree from the first paint
      await start(app, null);
      expect(app.language.current).toBe('de');
      expect(t('web.login.submit')).toBe('Anmelden');

      const stored = setUpApp({ storedLanguage: 'en' });
      await start(stored, null);
      expect(stored.language.current).toBe('en');
    });

  it('N1: signed in, the browser follows the user language; with a pending password change the browser choice wins',
    async () => {
      const app = setUpApp({ storedLanguage: 'de', user: testUser() });
      await start(app, testUser({ language: 'en' }));
      expect(window.localStorage.getItem(LANGUAGE_STORAGE_KEY)).toBe('en');

      const pending = setUpApp({ storedLanguage: 'de', user: testUser({ mustChangePassword: true }) });
      await start(pending, testUser({ language: 'en', mustChangePassword: true }));
      expect(pending.language.current).toBe('de');
      expect(window.localStorage.getItem(LANGUAGE_STORAGE_KEY)).toBe('de');
    });

  it('N5: the document language is the displayed one from the start, built-in texts included', () => {
    document.documentElement.lang = 'en';
    setUpApp({ storedLanguage: 'de' });
    expect(document.documentElement.lang).toBe('de');
  });

  it('an inactive or unknown language is skipped', async () => {
    const app = setUpApp({ storedLanguage: 'fr' });
    await start(app, testUser({ language: 'xx' }));
    expect(app.language.current).toBe('en');
  });

  it('Q-I18N-3: texts are revalidated with the ETag and taken from the cache on 304', async () => {
    const app = setUpApp();
    await start(app, null);
    await choose(app, 'de');
    await choose(app, 'en');
    const requests = app.server.requestsTo('GET', '/api/v1/i18n/en');
    expect(requests.map((request) => request.headers.get('If-None-Match'))).toEqual([null, '"en-false-1"']);
    expect(t('web.login.submit')).toBe('Sign in');
    expect(requests.every((request) => new URL(request.url).searchParams.get('scope') === 'web')).toBe(true);
  });

  it('Q-I18N-3: after sign-in all texts, after sign-out only the sign-in texts again', async () => {
    const app = setUpApp();
    const { language, server } = app;
    await start(app, null);
    server.user = testUser();
    await language.adoptUser(testUser({ language: 'de' }));
    expect(language.current).toBe('de');
    expect(t('web.nav.stock')).toBe('Bestand');

    await language.adoptUser(testUser());
    expect(language.current).toBe('de');

    server.user = null;
    await language.forgetUser();
    expect(t('web.nav.stock')).toBe('web.nav.stock');
    expect(t('web.login.submit')).toBe('Anmelden');
  });

  it('W00.3, F2: a choice is loaded first and shown only when switched, then remembered in the browser', async () => {
    const app = setUpApp();
    await start(app, null);
    const switchLanguage = await app.language.prepare('de');
    expect(appI18n.global.locale.value).toBe('en');
    expect(window.localStorage.getItem(LANGUAGE_STORAGE_KEY)).toBeNull();
    switchLanguage();
    expect(appI18n.global.locale.value).toBe('de');
    expect(window.localStorage.getItem(LANGUAGE_STORAGE_KEY)).toBe('de');
  });

  it('F1: the built-in texts stay underneath the server texts, also for a language without built-in texts', async () => {
    const app = setUpApp();
    app.server.on('GET', '/api/v1/i18n/languages', () => jsonResponse({
      content: [...LANGUAGES, { code: 'fr', name: 'Français', active: true, defaultLanguage: false, shipped: false }],
      page: 0, size: 3, totalElements: 3,
    }));
    app.server.on('GET', '/api/v1/i18n/fr', () => jsonResponse({ 'web.login.submit': 'Se connecter' }));
    await start(app, null);
    await choose(app, 'fr');
    expect(t('web.login.submit')).toBe('Se connecter');
    expect(t('web.login.system.retry')).toBe('Try again');
  });

  it('W25.5: refresh reloads languages and the shown texts; a language no longer active gives way to the default',
    async () => {
      const app = setUpApp({ user: testUser() });
      const { language, server } = app;
      await start(app, testUser({ language: 'de' }));
      server.on('GET', '/api/v1/i18n/de', () => jsonResponse({ 'web.nav.stock': 'Vorrat' }, { headers: { ETag: '"2"' } }));
      const french = { code: 'fr', name: 'Français', active: true, defaultLanguage: false, shipped: false };
      server.on('GET', '/api/v1/i18n/languages', () => jsonResponse({
        content: [...LANGUAGES, french], page: 0, size: 3, totalElements: 3,
      }));
      await language.refresh();
      expect(language.current).toBe('de');
      expect(t('web.nav.stock')).toBe('Vorrat');
      expect(language.languages.map((entry) => entry.code)).toEqual(['de', 'en', 'fr']);
      const requests = server.requestsTo('GET', '/api/v1/i18n/de');
      expect(requests.at(-1)?.headers.get('If-None-Match')).toBe('"de-true-1"');

      // German deactivated: the default language (English) is shown
      server.on('GET', '/api/v1/i18n/languages', () => jsonResponse({
        content: [LANGUAGES[1], french], page: 0, size: 2, totalElements: 2,
      }));
      await language.refresh();
      expect(language.current).toBe('en');
      expect(t('web.nav.stock')).toBe('Stock');
    });

  it('W25.5: overlapping refreshes – the latest wins even when an earlier answer comes late; texts only skip the '
    + 'languages', async () => {
    const app = setUpApp({ user: testUser() });
    const { language, server } = app;
    await start(app, testUser({ language: 'de' }));
    const languageRequests = server.requestsTo('GET', '/api/v1/i18n/languages').length;
    let releaseFirst: () => void = () => undefined;
    let answers = 0;
    server.on('GET', '/api/v1/i18n/de', async () => {
      answers += 1;
      if (answers === 1) {
        await new Promise<void>((resolve) => {
          releaseFirst = resolve;
        });
        return jsonResponse({ 'web.nav.stock': 'Alt' }, { headers: { ETag: '"old"' } });
      }
      return jsonResponse({ 'web.nav.stock': 'Neu' }, { headers: { ETag: '"new"' } });
    });
    const first = language.refresh({ languages: false });
    await vi.waitFor(() => expect(answers).toBe(1));
    await language.refresh({ languages: false });
    expect(t('web.nav.stock')).toBe('Neu');
    releaseFirst();
    await first;
    expect(t('web.nav.stock')).toBe('Neu');
    expect(server.requestsTo('GET', '/api/v1/i18n/languages')).toHaveLength(languageRequests);
  });

  it('F1: before the server answered, the built-in texts of the stored or browser language are shown', () => {
    setUpApp({ storedLanguage: 'de' });
    expect(t('web.login.system.unreachable')).toBe('Der Server ist nicht erreichbar.');
    setUpApp();
    expect(t('web.login.system.unreachable')).toBe('The server cannot be reached.');
  });
});
