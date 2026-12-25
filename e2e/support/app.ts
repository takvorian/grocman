import { expect, type Locator, type Page } from '@playwright/test';
import type { Language, Texts, Translate } from './texts';
import type { TestUser } from './users';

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
