import { Api } from '../support/api';
import { BASE_URL } from '../support/stack';
import { expect, test } from '../support/test';
import { uniqueMark } from '../support/unique';

const OK = 200;
const UNAUTHORIZED = 401;
const FORBIDDEN = 403;
const ME = '/api/v1/me';

test('Q-QA-5 W01.3: the first sign-in forces a new password, which then replaces the old one', async ({
  app, page, t, users,
}) => {
  const user = await users.createNew();
  const chosen = { ...user, password: `chosen-${uniqueMark()}` };
  await app.signInPage.open();
  await app.signInPage.signIn(user);
  await expect(app.passwordPage.heading).toBeVisible();

  await page.goto('/');
  await expect(app.passwordPage.heading).toBeVisible();

  await app.passwordPage.change(user.password, chosen.password);
  await app.expectStartPage(user);

  await app.signOut(user);
  await app.signInPage.signIn(user);
  await expect(page.getByRole('alert')).toHaveText(t('server.error.INVALID_CREDENTIALS'));

  await app.signInPage.signIn(chosen);
  await app.expectStartPage(user);
});

test('Q-QA-5 W01.2: a wrong password and an unknown user get the same message and no session', async ({
  app, page, t, users,
}) => {
  const user = await users.create();
  const wrong = [
    { ...user, password: 'not-the-password' }, { username: `nobody-${uniqueMark()}`, password: user.password }];
  for (const credentials of wrong) {
    await app.signInPage.open();
    await app.signInPage.signIn(credentials);
    await expect(page.getByRole('alert')).toHaveText(t('server.error.INVALID_CREDENTIALS'));
    await expect(app.signInPage.password).toHaveValue('');
    expect((await page.request.get(ME)).status()).toBe(UNAUTHORIZED);
  }

  await page.goto('/');
  await expect(app.signInPage.submit).toBeVisible();
});

test('Q-QA-5 W00.1: signing out ends the session in the browser and on the server', async ({
  app, page, playwright, users,
}) => {
  const user = await users.create();
  await app.signInPage.open();
  await app.signInPage.signIn(user);
  await app.expectStartPage(user);
  const copy = await playwright.request.newContext({
    baseURL: BASE_URL, storageState: await page.context().storageState() });
  expect((await copy.get(ME)).status()).toBe(OK);

  await app.signOut(user);

  expect((await copy.get(ME)).status()).toBe(UNAUTHORIZED);
  await copy.dispose();
  await page.goto('/');
  await expect(app.signInPage.submit).toBeVisible();
});

test('Q-QA-5 W00.2: a page without permission is not offered and shows "no access"', async ({
  app, page, t, users,
}) => {
  await users.signedIn({ permissions: ['MASTERDATA_READ'] });
  await page.goto('/');
  await expect(app.navigationLink('web.nav.products')).toBeVisible();
  await expect(app.navigationLink('web.nav.settings')).toHaveCount(0);

  await page.goto('/products/new');
  await expect(app.heading(t('web.noAccess.title'))).toBeVisible();
  await expect(page).toHaveURL('/products/new');

  const refused = await new Api(page.request).send('POST', '/products', { name: `Refused ${uniqueMark()}` });
  expect(refused.status()).toBe(FORBIDDEN);
});
