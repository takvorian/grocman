import { describe, expect, it } from 'vitest';
import { setUpApp } from '@/test/app';
import { testUser } from '@/test/fakeServer';
import { appI18n } from '@/shared/i18n';
import { LANGUAGE_STORAGE_KEY } from './language';

const t = (key: string) => appI18n.global.t(key);

describe('language store (W00.3, Q-I18N-3)', () => {
  it('W00.3: without user and browser choice the server default applies; only sign-in texts', async () => {
    const { language } = setUpApp();
    await language.start(null);
    expect(language.current).toBe('en');
    expect(language.languages.map((entry) => entry.code)).toEqual(['de', 'en']);
    expect(t('web.login.submit')).toBe('Sign in');
    expect(t('common.app.name')).toBe('GrocMan');
    expect(t('web.nav.stock')).toBe('web.nav.stock');
    expect(document.documentElement.lang).toBe('en');
  });

  it('W00.3: the browser choice wins over the default, the user language over both', async () => {
    const { language } = setUpApp({ storedLanguage: 'de' });
    await language.start(null);
    expect(language.current).toBe('de');
    expect(t('web.login.submit')).toBe('Anmelden');

    const second = setUpApp({ storedLanguage: 'de', user: testUser() });
    await second.language.start(testUser({ language: 'en' }));
    expect(second.language.current).toBe('en');
    expect(t('web.nav.stock')).toBe('Stock');
  });

  it('an inactive or unknown language is skipped', async () => {
    const { language } = setUpApp({ storedLanguage: 'fr' });
    await language.start(testUser({ language: 'xx' }));
    expect(language.current).toBe('en');
  });

  it('Q-I18N-3: texts are revalidated with the ETag and taken from the cache on 304', async () => {
    const { language, server } = setUpApp();
    await language.start(null);
    await language.choose('de');
    await language.choose('en');
    const requests = server.requestsTo('GET', '/api/v1/i18n/en');
    expect(requests.map((request) => request.headers.get('If-None-Match'))).toEqual([null, '"en-false-1"']);
    expect(t('web.login.submit')).toBe('Sign in');
    expect(requests.every((request) => new URL(request.url).searchParams.get('scope') === 'web')).toBe(true);
  });

  it('Q-I18N-3: after sign-in all texts, after sign-out only the sign-in texts again', async () => {
    const { language, server } = setUpApp();
    await language.start(null);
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

  it('W00.3: a choice is shown at once and remembered in the browser', async () => {
    const { language } = setUpApp();
    await language.start(null);
    await language.choose('de');
    expect(appI18n.global.locale.value).toBe('de');
    expect(window.localStorage.getItem(LANGUAGE_STORAGE_KEY)).toBe('de');
  });
});
