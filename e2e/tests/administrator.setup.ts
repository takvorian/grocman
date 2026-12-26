import { expect, test as setup } from '@playwright/test';
import { Api } from '../support/api';
import { PasswordPage, SignInPage } from '../support/app';
import { releaseProductGroups } from '../support/exclusive';
import { ADMINISTRATOR, ADMINISTRATOR_SESSION } from '../support/stack';
import { loadWebTexts } from '../support/texts';

const UNAUTHORIZED = 401;

/**
 * The only step all tests share. On a fresh installation it is the first sign-in of the bootstrap administrator; on a
 * stack that was kept the password is changed already, and the administrator just signs in.
 */
setup('Q-QA-5 W01.3: the bootstrap administrator chooses a new password at the first sign-in', async ({ page }) => {
  await releaseProductGroups();
  const { username, initialPassword, password } = ADMINISTRATOR;
  const api = new Api(page.request);
  const signIn = await api.send('POST', '/auth/login', { username, password });
  if (signIn.status() === UNAUTHORIZED) {
    const signInPage = new SignInPage(page, await loadWebTexts(api, 'en'));
    await signInPage.open();
    await signInPage.signIn({ username, password: initialPassword });
    await expect(page).toHaveURL(/password/);

    const passwordPage = new PasswordPage(page, await loadWebTexts(api, 'en'));
    await expect(passwordPage.heading).toBeVisible();
    await passwordPage.change(initialPassword, password);
    await expect(passwordPage.heading).toBeHidden();
  }
  expect(await api.get('/me')).toMatchObject({ username, mustChangePassword: false });
  await page.context().storageState({ path: ADMINISTRATOR_SESSION });
});
