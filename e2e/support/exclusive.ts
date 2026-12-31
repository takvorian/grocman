import { AsyncLocalStorage } from 'node:async_hooks';
import { mkdir, rm } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { expect, test } from '@playwright/test';

const SHORT_WAIT_MILLISECONDS = 60_000;
/** The longest an import may take: it reads all of Grocy, and the first one creates everything. */
export const IMPORT_MILLISECONDS = 60_000;
/** Longer than any import, which has the product groups alone until it has ended, and another test before it. */
export const PRODUCT_GROUPS_WAIT_MILLISECONDS = 2 * IMPORT_MILLISECONDS;
/** What a test does with the notifications takes some ten seconds, and every worker can wait for the same. */
export const NOTIFICATIONS_WAIT_MILLISECONDS = 300_000;
/**
 * Who waits is not served in turn, so the last test can have to wait for all others that import: seven, of at most a
 * minute and a half each beside other work, as often as the run repeats every test (`--repeat-each`).
 */
const IMPORTS_WAIT_MILLISECONDS = 600_000;
const importsWait = (): number => IMPORTS_WAIT_MILLISECONDS * test.info().project.repeatEach;

/**
 * Gives a test that imports this time for itself and the time for all it can have to wait for, one after the other;
 * in `test.beforeEach`, because only a run knows how often it repeats its tests. Only one test at a time imports, so
 * the notifications and product groups are waited for as long as without repetitions.
 */
export function leaveTimeForImports(own: number): void {
  test.setTimeout(own + importsWait() + NOTIFICATIONS_WAIT_MILLISECONDS + PRODUCT_GROUPS_WAIT_MILLISECONDS);
}

function isTaken(error: unknown): boolean {
  return error instanceof Error && 'code' in error && error.code === 'EEXIST';
}

/** Something of the whole installation that one test at a time may change, whatever process it runs in. */
class Exclusive {
  private readonly lock: string;
  /** Set for everything an action does while it holds the lock. */
  private readonly holding = new AsyncLocalStorage<true>();

  constructor(private readonly what: string, lockName: string,
    private readonly longestWait: number | (() => number) = SHORT_WAIT_MILLISECONDS) {
    this.lock = fileURLToPath(new URL(`../.auth/${lockName}.lock`, import.meta.url));
  }

  async run<T>(action: () => Promise<T>): Promise<T> {
    if (this.holding.getStore() === true) {
      throw new Error(`Who has the ${this.what} alone already would wait here for its own end`);
    }
    const timeout = typeof this.longestWait === 'number' ? this.longestWait : this.longestWait();
    await expect.poll(() => this.take(), { message: `another test is done with the ${this.what}`, timeout })
      .toBe(true);
    try {
      return await this.holding.run(true, action);
    } finally {
      await this.release();
    }
  }

  async release(): Promise<void> {
    await rm(this.lock, { recursive: true, force: true });
  }

  /** Only one process can create the folder. */
  private async take(): Promise<boolean> {
    try {
      await mkdir(this.lock);
      return true;
    } catch (error) {
      if (isTaken(error)) {
        return false;
      }
      throw error;
    }
  }
}

const productGroups = new Exclusive('product groups', 'product-groups', PRODUCT_GROUPS_WAIT_MILLISECONDS);
const mailRecipients = new Exclusive('mail recipients', 'mail-recipients');
const notifications = new Exclusive('notifications', 'notifications', NOTIFICATIONS_WAIT_MILLISECONDS);
const imports = new Exclusive('imports', 'imports', importsWait);

/**
 * An order names every product group there is (W10.3): one that another test creates between reading and saving is
 * rightly refused (409 `ORDER_MISMATCH`). So whoever creates or orders product groups does it here, one test at a time.
 * Not inside itself, also not through `masterData.productGroup`. The time limit of such a test has to leave room for
 * the wait ({@link PRODUCT_GROUPS_WAIT_MILLISECONDS}).
 */
export function withProductGroupsAlone<T>(action: () => Promise<T>): Promise<T> {
  return productGroups.run(action);
}

/** The recipients of mails are one setting, a list that is read, changed and saved as a whole (support/mail.ts). */
export function withMailRecipientsAlone<T>(action: () => Promise<T>): Promise<T> {
  return mailRecipients.run(action);
}

/**
 * The bell shows the 8 newest notifications of all products and counts all of them. Whoever lets stock become due does
 * it here, from its first booking until all of its notifications are settled: so none of another test comes or goes
 * while a test looks at the bell, however many workers there are. The time limit of such a test has to leave room for
 * the wait ({@link NOTIFICATIONS_WAIT_MILLISECONDS}).
 */
export function withNotificationsAlone<T>(action: () => Promise<T>): Promise<T> {
  return notifications.run(action);
}

/**
 * One import runs at a time in the whole installation, and all of them read from the one address that is saved
 * (support/grocy.ts). Whoever imports does it here, from saving the address until its last import has ended; what it
 * has imported can be read afterwards, as the others change none of it. Each run is besides inside
 * {@link withNotificationsAlone} and {@link withProductGroupsAlone}, because it brings products that are below their
 * minimum stock and creates product groups (`GrocyImports.alone`). Always in this order: imports, notifications,
 * product groups. The time limit of such a test has to leave room for all three ({@link leaveTimeForImports}).
 */
export function withImportsAlone<T>(action: () => Promise<T>): Promise<T> {
  return imports.run(action);
}

/** Called before the first test: a run that was killed can leave its locks behind. */
export async function releaseAll(): Promise<void> {
  await Promise.all([productGroups.release(), mailRecipients.release(), notifications.release(),
    imports.release()]);
}
