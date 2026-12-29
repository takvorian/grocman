import type { APIRequestContext } from '@playwright/test';
import type { Api } from './api';
import { withMailRecipientsAlone } from './exclusive';
import { isOfATest, type TestUser } from './users';

/** Largest page the catcher is asked for; a user of a test gets a handful. */
const MOST_MAILS = 100;

interface Address {
  Address: string;
}

/** A mail as the catcher answers it (its names begin with capitals). */
interface CaughtMail {
  From: Address;
  To: Address[];
  Subject: string;
  Text: string;
}

export interface Mail {
  from: string;
  to: string[];
  subject: string;
  /** The body, line by line. */
  lines: string[];
}

/** The mail catcher of the stack (`grocman-e2e-mailpit`): reads what the application has sent, and only that. */
export class MailCatcher {
  /** `request` has the address of the catcher as its base. */
  constructor(private readonly request: APIRequestContext) {}

  /** Every mail to this user so far, newest first; to wait for one, ask with `expect.poll` or `expect(…).toPass`. */
  async mailsTo({ email }: Pick<TestUser, 'email'>): Promise<Mail[]> {
    const { messages } = await this.get<{ messages: { ID: string }[] }>('/api/v1/search',
      { query: `to:"${email}"`, limit: MOST_MAILS });
    return await Promise.all(messages.map(async ({ ID }) => {
      const mail = await this.get<CaughtMail>(`/api/v1/message/${ID}`);
      return { from: mail.From.Address, to: mail.To.map(({ Address }) => Address), subject: mail.Subject,
        lines: mail.Text.split(/\r?\n/) };
    }));
  }

  private async get<T>(path: string, params: Record<string, string | number> = {}): Promise<T> {
    const response = await this.request.get(path, { params });
    if (!response.ok()) {
      throw new Error(`The mail catcher answered ${response.status()} to ${path}: ${await response.text()}`);
    }
    return await response.json() as T;
  }
}

/** The sender every mail has (tests/notifications.setup.ts). */
export const MAIL_SENDER = 'grocman@example.org';

/**
 * When the mail that collects all notifications of the day goes out: at the last minute, so that during the tests only
 * those "at once" do. It takes one round, the first after 23:59:00: a notification of a test that waits for its mail
 * just then goes into it, whose subject is the other one. Before and after that round mails go out at once.
 */
export const DAILY_MAIL_TIME = '23:59';

const RECIPIENTS = 'notifications.mailRecipients';
type SettingValue = string | number | boolean | string[];

interface Setting {
  key: string;
  /** Absent as long as the default applies. */
  value?: SettingValue;
  defaultValue?: SettingValue;
  version?: number;
}

/** The settings of the installation about notifications. */
export class NotificationSettings {
  constructor(private readonly administrator: Api) {}

  /** What applies, set or by default. */
  async values(): Promise<ReadonlyMap<string, SettingValue | undefined>> {
    return new Map((await this.list()).map(({ key, value, defaultValue }) => [key, value ?? defaultValue]));
  }

  /** Changes what differs: on a stack that was kept, everything is as it should be already. */
  async set(wanted: Readonly<Record<string, SettingValue>>): Promise<void> {
    const settings = (await this.list()).filter(({ key, value }) => key in wanted && value !== wanted[key])
      .map(({ key, version }) => ({ key, value: wanted[key], version }));
    if (settings.length > 0) {
      await this.administrator.put('/settings', { settings });
    }
  }

  private list(): Promise<Setting[]> {
    return this.administrator.get('/settings');
  }
}

/**
 * Who gets mails (FM-N-2) is a single setting of the installation, a list of users. A test adds its own users and takes
 * them out again at its end (fixture `mailRecipients`), so nobody gets mails for longer than the test needs them.
 */
export class MailRecipients {
  private readonly added = new Set<number>();
  private readonly settings: NotificationSettings;

  constructor(private readonly administrator: Api) {
    this.settings = new NotificationSettings(administrator);
  }

  async add(...users: readonly TestUser[]): Promise<void> {
    users.forEach(({ id }) => this.added.add(id));
    await this.change((recipients) => [...new Set([...recipients, ...users.map(({ id }) => id)])]);
  }

  async removeAdded(): Promise<void> {
    if (this.added.size > 0) {
      await this.change((recipients) => recipients.filter((id) => !this.added.has(id)));
    }
  }

  /**
   * Before all tests: takes out the users of runs that were killed. Everybody else on the list was chosen by an
   * administrator and stays.
   */
  async removeLeftBehind(): Promise<void> {
    const users = await this.administrator.getAll<{ id: number; username: string; email?: string }>('/users');
    const ofTests = new Set(users.filter(isOfATest).map(({ id }) => id));
    await this.change((recipients) => recipients.filter((id) => !ofTests.has(id)));
  }

  /** The numbers of the users on the list. */
  async list(): Promise<number[]> {
    const value = (await this.settings.values()).get(RECIPIENTS);
    return typeof value === 'string' ? value.split(',').filter((id) => id !== '').map(Number) : [];
  }

  private async change(changed: (recipients: number[]) => number[]): Promise<void> {
    await withMailRecipientsAlone(async () => {
      await this.settings.set({ [RECIPIENTS]: changed(await this.list()).join(',') });
    });
  }
}
