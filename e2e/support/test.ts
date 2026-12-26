import { test as base } from '@playwright/test';
import { Api } from './api';
import { App } from './app';
import { MasterData } from './masterData';
import { ADMINISTRATOR_SESSION, BASE_URL, INSTALLATION_LANGUAGE } from './stack';
import { Texts, type Translate } from './texts';
import { Users } from './users';

interface TestFixtures {
  /** The application in English. */
  app: App;
  /** The English texts by key. */
  t: Translate;
  users: Users;
  masterData: MasterData;
}

interface WorkerFixtures {
  /** The API with the administrator's session: only to prepare and to read back, never in the browser. */
  administrator: Api;
  texts: Texts;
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
});

export { expect } from '@playwright/test';
