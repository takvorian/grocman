import { expect, type Locator, type Page } from '@playwright/test';
import { onlyInOrder } from './patterns';
import type { Language, Texts, Translate } from './texts';
import type { TestUser } from './users';

/**
 * Brings an element into view and waits until the browser has told the page that it scrolled, which it does with the
 * next frame. The menu of a row closes when the table's own region scrolls, as it does sideways to reach the column of
 * the menus: a click in the same frame, faster than any hand, opens a menu that this late event closes at once.
 * Scrolling the page itself never closes it.
 */
async function scrolledTo(element: Locator): Promise<void> {
  await element.scrollIntoViewIfNeeded();
  await element.evaluate(() => new Promise<void>((resolve) => {
    requestAnimationFrame(() => requestAnimationFrame(() => { resolve(); }));
  }));
}

/** Where to look for an element. */
type Scope = Page | Locator;
const OTHER_CONTROLS = ['searchbox', 'combobox', 'checkbox'] as const;
type Credentials = Pick<TestUser, 'username' | 'password'>;

/** The sign-in page (W01), whose texts are those before sign-in. */
export class SignInPage {
  readonly username: Locator;
  readonly password: Locator;
  readonly submit: Locator;

  constructor(private readonly page: Page, t: Translate) {
    this.username = page.getByLabel(t('web.login.username'), { exact: true });
    this.password = page.getByLabel(t('web.login.password'), { exact: true });
    this.submit = page.getByRole('button', { name: t('web.login.submit'), exact: true });
  }

  async open(): Promise<void> {
    await this.page.goto('/login');
  }

  async signIn({ username, password }: Credentials): Promise<void> {
    await this.username.fill(username);
    await this.password.fill(password);
    await this.submit.click();
  }
}

/** The page of the forced password change (W01.3). */
export class PasswordPage {
  readonly heading: Locator;

  constructor(private readonly page: Page, private readonly t: Translate) {
    this.heading = page.getByRole('heading', { level: 1, name: t('web.password.title'), exact: true });
  }

  async change(current: string, chosen: string): Promise<void> {
    await this.field('web.password.current').fill(current);
    await this.field('web.password.new').fill(chosen);
    await this.field('web.password.repeat').fill(chosen);
    await this.page.getByRole('button', { name: this.t('web.password.submit'), exact: true }).click();
  }

  private field(key: string): Locator {
    return this.page.getByLabel(this.t(key), { exact: true });
  }
}

/** The frame around every page (W00.1) in one language; `in` gives the same frame in another one. */
export class App {
  readonly t: Translate;
  readonly signInPage: SignInPage;
  readonly passwordPage: PasswordPage;
  readonly navigation: Locator;

  constructor(readonly page: Page, private readonly texts: Texts, language: Language) {
    this.t = texts.in(language);
    this.signInPage = new SignInPage(page, this.t);
    this.passwordPage = new PasswordPage(page, this.t);
    this.navigation = page.getByRole('navigation', { name: this.t('web.shell.navigation'), exact: true });
  }

  in(language: Language): App {
    return new App(this.page, this.texts, language);
  }

  /** The main heading of the page shown. */
  heading(name: string): Locator {
    return this.page.getByRole('heading', { level: 1, name, exact: true });
  }

  /** The title of the document while the page with this title is shown. */
  documentTitle(key: string): string {
    return this.t('web.login.system.documentTitle', [this.t(key), this.t('common.app.name')]);
  }

  /** The control with this label, on the page or in a part of it; a section may have the same name. */
  field(key: string, within: Scope = this.page, args: readonly string[] = []): Locator {
    const named = { name: this.t(key, args), exact: true };
    return OTHER_CONTROLS.reduce((either, role) => either.or(within.getByRole(role, named)),
      within.getByRole('textbox', named));
  }

  button(key: string, within: Scope = this.page, args: readonly string[] = []): Locator {
    return within.getByRole('button', { name: this.t(key, args), exact: true });
  }

  dialog(key: string, args: readonly string[] = []): Locator {
    return this.page.getByRole('dialog', { name: this.t(key, args), exact: true });
  }

  tab(key: string): Locator {
    return this.page.getByRole('tab', { name: this.t(key) });
  }

  /** The named part of a page: a section, a list. */
  region(key: string, args: readonly string[] = []): Locator {
    return this.page.getByRole('region', { name: this.t(key, args), exact: true });
  }

  /** What a page says about a record for somebody who may not change it; `undefined`: nothing, not even the label. */
  async expectFact(key: string, value: string | undefined): Promise<void> {
    const label = this.page.getByRole('term').filter({ hasText: onlyInOrder([this.t(key)]) });
    // A number and its unit are kept on one line by a space of another kind.
    const read = (terms: Element[]) =>
      terms.map((term) => term.nextElementSibling?.textContent.replaceAll(/\s+/g, ' ').trim());
    await expect.poll(() => label.evaluateAll(read), { message: `what the page says as "${this.t(key)}"` })
      .toEqual(value === undefined ? [] : [value]);
  }

  /** A picture is there once its file has arrived; a broken one stands on the page as well. */
  async expectPicture(name: string): Promise<void> {
    const picture = this.page.getByRole('img', { name, exact: true });
    await expect(picture).toBeVisible();
    await expect.poll(() => picture.evaluate((image: HTMLImageElement) => image.naturalWidth),
      { message: `the picture "${name}" has loaded` }).toBeGreaterThan(0);
  }

  /** The row of a list whose first column says this. */
  row(name: string, within: Scope = this.page): Locator {
    return within.getByRole('row').filter({ has: this.page.getByRole('rowheader', { name, exact: true }) });
  }

  /** An entry of the menu of a row (W00.6). */
  async chooseRowAction(row: string, key: string, within: Scope = this.page): Promise<void> {
    await this.openRowMenu(row, within);
    await this.page.getByRole('menuitem', { name: this.t(key), exact: true }).click();
  }

  /** The menu of a row, which stays open. */
  async openRowMenu(row: string, within: Scope = this.page): Promise<void> {
    const button = within.getByRole('button', { name: this.t('web.list.rowActions', [row]), exact: true });
    await scrolledTo(button);
    await button.click();
  }

  /** An entry of the navigation (W00.2). */
  navigationLink(key: string): Locator {
    return this.navigation.getByRole('link', { name: this.t(key), exact: true });
  }

  /** The start page greets the user: signed in, and nothing else stands in the way. */
  async expectStartPage({ displayName }: TestUser): Promise<void> {
    await expect(this.page.getByText(this.t('web.home.welcome', [displayName]))).toBeVisible();
  }

  /** A choice of the language switcher (W00.3), which stands on the sign-in page too. */
  languageChoice(language: Language): Locator {
    return this.page.getByRole('radiogroup', { name: this.t('web.login.language'), exact: true })
      .getByRole('radio', { name: this.texts.nameOf(language), exact: true });
  }

  async chooseLanguage(language: Language): Promise<void> {
    await this.languageChoice(language).check();
  }

  async signOut({ displayName }: TestUser): Promise<void> {
    await this.page.getByRole('button', { name: this.t('web.shell.userMenu', [displayName]), exact: true }).click();
    await this.page.getByRole('menuitem', { name: this.t('web.shell.signOut'), exact: true }).click();
    await expect(this.signInPage.submit).toBeVisible();
  }
}
