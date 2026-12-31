import { test as base } from '@playwright/test';
import { Api } from './api';
import { App } from './app';
import { InstallationClock } from './clock';
import { GrocyImports, SETTLING_MILLISECONDS } from './grocy';
import { MailCatcher, MailRecipients } from './mail';
import { MasterData } from './masterData';
import { ADMINISTRATOR_SESSION, BASE_URL, INSTALLATION_LANGUAGE, MAIL_URL } from './stack';
import { Stock } from './stock';
import { Texts, type Translate } from './texts';
import { Users } from './users';

interface TestFixtures {
  /** The application in English. */
  app: App;
  /** The English texts by key. */
  t: Translate;
  users: Users;
  masterData: MasterData;
  /** Stock booked through the API. */
  stock: Stock;
  /** Imports from the stand-in for Grocy, started or read through the API: inside `withImportsAlone`. */
  grocy: GrocyImports;
  /** The mails the application has sent. */
  mails: MailCatcher;
  /** Who gets mails about notifications: users a test adds are taken out again at its end. */
  mailRecipients: MailRecipients;
}

interface WorkerFixtures {
  /** The API with the administrator's session: only to prepare and to read back, never in the browser. */
  administrator: Api;
  texts: Texts;
  /** Days and times in the time zone of the installation. */
  clock: InstallationClock;
}

/** The `test` of every spec: what a test needs is created by its fixtures under names of its own. */
export const test = base.extend<TestFixtures, WorkerFixtures>({
  administrator: [async ({ playwright }, use) => {
    const request = await playwright.request.newContext({ baseURL: BASE_URL, storageState: ADMINISTRATOR_SESSION });
    await use(new Api(request));
    await request.dispose();
  }, { scope: 'worker' }],
  texts: [async ({ administrator }, use) => {
    await use(await Texts.load(administrator));
  }, { scope: 'worker' }],
  clock: [async ({ administrator }, use) => {
    await use(await InstallationClock.load(administrator));
  }, { scope: 'worker' }],
  app: async ({ page, texts }, use) => {
    await use(new App(page, texts, 'en'));
  },
  t: async ({ texts }, use) => {
    await use(texts.in('en'));
  },
  users: async ({ administrator, playwright, context }, use) => {
    await use(new Users(administrator, playwright.request, context));
  },
  masterData: async ({ administrator, texts }, use) => {
    await use(new MasterData(administrator, texts.in(INSTALLATION_LANGUAGE)));
  },
  stock: async ({ administrator }, use) => {
    await use(new Stock(administrator));
  },
  grocy: [async ({ administrator, stock, t }, use) => {
    const imports = new GrocyImports(administrator, stock, t);
    await use(imports);
    await imports.end();
  }, { timeout: SETTLING_MILLISECONDS }],
  mails: async ({ playwright }, use) => {
    const request = await playwright.request.newContext({ baseURL: MAIL_URL });
    await use(new MailCatcher(request));
    await request.dispose();
  },
  mailRecipients: async ({ administrator }, use) => {
    const recipients = new MailRecipients(administrator);
    await use(recipients);
    await recipients.removeAdded();
  },
});

export { expect } from '@playwright/test';
