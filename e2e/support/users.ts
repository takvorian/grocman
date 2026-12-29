import type { APIRequest, BrowserContext } from '@playwright/test';
import { Api } from './api';
import { BASE_URL } from './stack';
import type { Language } from './texts';
import { uniqueMark } from './unique';

export type Permission = 'STOCK_READ' | 'STOCK_BOOK' | 'STOCK_REVERSE' | 'SHOPPING_READ' | 'SHOPPING_WRITE'
  | 'INVENTORY_READ' | 'INVENTORY_WRITE' | 'RECIPE_READ' | 'RECIPE_WRITE' | 'MEALPLAN_READ' | 'MEALPLAN_WRITE'
  | 'MASTERDATA_READ' | 'MASTERDATA_WRITE' | 'KEYS_WRITE' | 'JOURNAL_READ' | 'SETTINGS_ADMIN' | 'USER_ADMIN';

export interface TestUser {
  id: number;
  username: string;
  displayName: string;
  /** At `example.org`: the mail catcher of the stack takes no other. */
  email: string;
  password: string;
}

export interface UserOptions {
  permissions?: readonly Permission[];
  language?: Language;
}

const OF_A_TEST = /^e2e-[0-9a-f]{10}$/;

/** Whether a test has created this user ({@link Users.createNew}): by its user name and the address made of it. */
export function isOfATest({ username, email }: { username: string; email?: string }): boolean {
  return OF_A_TEST.test(username) && email === `${username}@example.org`;
}

/** Creates users of the test alone, each with a role of its own, through the API with the administrator's session. */
export class Users {
  constructor(
    private readonly administrator: Api,
    private readonly apiRequest: APIRequest,
    private readonly context: BrowserContext,
  ) {}

  /** A user as an administrator creates one: the first sign-in forces a new password (W01.3). */
  async createNew({ permissions = [], language = 'en' }: UserOptions = {}): Promise<TestUser> {
    const mark = uniqueMark();
    const user = { username: `e2e-${mark}`, displayName: `Tester ${mark}`, email: `e2e-${mark}@example.org`,
      password: `initial-${uniqueMark()}` };
    const role = await this.administrator.post<{ id: number }>('/roles', { name: `Role ${mark}`, permissions });
    const { id } = await this.administrator.post<{ id: number }>('/users', { ...user, language, roleIds: [role.id] });
    return { ...user, id };
  }

  /** A user who has chosen a password already. */
  async create(options: UserOptions = {}): Promise<TestUser> {
    const created = await this.createNew(options);
    const password = `chosen-${uniqueMark()}`;
    const request = await this.apiRequest.newContext({ baseURL: BASE_URL });
    try {
      const api = new Api(request);
      await api.post('/auth/login', { username: created.username, password: created.password });
      await api.put('/me/password', { currentPassword: created.password, newPassword: password });
    } finally {
      await request.dispose();
    }
    return { ...created, password };
  }

  /** A user whose session the pages of the test have: for every test that is not about signing in. */
  async signedIn(options: UserOptions = {}): Promise<TestUser> {
    const user = await this.create(options);
    // The request context of the browser context shares its cookies.
    await new Api(this.context.request).post('/auth/login', { username: user.username, password: user.password });
    return user;
  }
}
