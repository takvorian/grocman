import { App } from '../support/app';
import { expect, test } from '../support/test';
import { uniqueMark, uniqueName } from '../support/unique';

test('Q-QA-5 W00.3: page, navigation and server message follow the language without a reload', async ({ app, masterData, page, users }) => {
  await users.signedIn({ permissions: ['MASTERDATA_READ', 'MASTERDATA_WRITE'], language: 'de' });
  const unit = await masterData.unit('Gram', 'WEIGHT');
  const taken = await masterData.product(uniqueName('Lentils'), unit);
  const german = app.in('de');
  await page.goto('/products/new');
  await expect(german.heading(german.t('web.products.new'))).toBeVisible();
  let reloads = 0;
  page.on('load', () => reloads++);

  await page.getByLabel(german.t('web.products.name'), { exact: true }).fill(taken.name);
  await page.getByLabel(german.t('web.products.amounts.stockUnit'), { exact: true }).selectOption({ label: unit.name });
  await page.getByRole('button', { name: german.t('web.record.create'), exact: true }).click();
  await expect(page.getByText(german.t('server.validation.NAME_NOT_UNIQUE'))).toBeVisible();

  await german.chooseLanguage('en');
  await expect(app.heading(app.t('web.products.new'))).toBeVisible();
  await expect(app.navigationLink('web.nav.products')).toBeVisible();
  await expect(page.locator('html')).toHaveAttribute('lang', 'en');
  const name = page.getByLabel(app.t('web.products.name'), { exact: true });
  await expect(name).toHaveValue(taken.name);
  // The server wrote its message in German: until it is asked again, a text of the page stands for it (Q-I18N-3).
  await expect(page.getByText(app.t('web.form.checkEntry'))).toBeVisible();
  await expect(page.getByText(german.t('server.validation.NAME_NOT_UNIQUE'))).toHaveCount(0);

  await page.getByRole('button', { name: app.t('web.record.create'), exact: true }).click();
  await expect(page.getByText(app.t('server.validation.NAME_NOT_UNIQUE'))).toBeVisible();

  await app.chooseLanguage('de');
  await expect(german.heading(german.t('web.products.new'))).toBeVisible();
  await expect(german.navigationLink('web.nav.products')).toBeVisible();
  expect(reloads).toBe(0);
});

test('Q-QA-5 W00.3: the language chosen survives a reload and a sign-in in another browser', async ({ app, browser, page, texts, users }) => {
  const user = await users.signedIn({ language: 'en' });
  const german = app.in('de');
  await page.goto('/');
  await app.expectStartPage(user);
  await app.chooseLanguage('de');
  await german.expectStartPage(user);

  await page.reload();
  await german.expectStartPage(user);

  await german.signOut(user);
  await german.signInPage.signIn(user);
  await german.expectStartPage(user);

  const otherBrowser = await browser.newContext();
  const other = new App(await otherBrowser.newPage(), texts, 'en');
  await other.signInPage.open();
  await other.signInPage.signIn(user);
  await other.in('de').expectStartPage(user);
  await otherBrowser.close();
});

test('Q-QA-5 W01.1: the sign-in page and its server message follow the language', async ({ app, page }) => {
  const german = app.in('de');
  const nobody = { username: `nobody-${uniqueMark()}`, password: 'not-a-password' };
  await app.signInPage.open();
  await app.chooseLanguage('de');
  await german.signInPage.signIn(nobody);
  await expect(page.getByRole('alert')).toHaveText(german.t('server.error.INVALID_CREDENTIALS'));

  await german.chooseLanguage('en');
  await expect(page.getByRole('alert')).toHaveText(app.t('web.login.failed'));
  await app.signInPage.signIn(nobody);
  await expect(page.getByRole('alert')).toHaveText(app.t('server.error.INVALID_CREDENTIALS'));
});
