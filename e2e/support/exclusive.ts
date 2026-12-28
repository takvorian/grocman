import { AsyncLocalStorage } from 'node:async_hooks';
import { mkdir, rm } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { expect } from '@playwright/test';

const LONGEST_WAIT_MILLISECONDS = 60_000;

function isTaken(error: unknown): boolean {
  return error instanceof Error && 'code' in error && error.code === 'EEXIST';
}

/** Something of the whole installation that one test at a time may change, whatever process it runs in. */
class Exclusive {
  private readonly lock: string;
  /** Set for everything an action does while it holds the lock. */
  private readonly holding = new AsyncLocalStorage<true>();

  constructor(private readonly what: string, lockName: string) {
    this.lock = fileURLToPath(new URL(`../.auth/${lockName}.lock`, import.meta.url));
  }

  async run<T>(action: () => Promise<T>): Promise<T> {
    if (this.holding.getStore() === true) {
      throw new Error(`Who has the ${this.what} alone already would wait here for its own end`);
    }
    await expect.poll(() => this.take(), {
      message: `another test is done with the ${this.what}`, timeout: LONGEST_WAIT_MILLISECONDS }).toBe(true);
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

const productGroups = new Exclusive('product groups', 'product-groups');
const mailRecipients = new Exclusive('mail recipients', 'mail-recipients');

/**
 * An order names every product group there is (W10.3): one that another test creates between reading and saving is
 * rightly refused (409 `ORDER_MISMATCH`). So whoever creates or orders product groups does it here, one test at a time.
 * Not inside itself, also not through `masterData.productGroup`.
 */
export function withProductGroupsAlone<T>(action: () => Promise<T>): Promise<T> {
  return productGroups.run(action);
}

/** The recipients of mails are one setting, a list that is read, changed and saved as a whole (support/mail.ts). */
export function withMailRecipientsAlone<T>(action: () => Promise<T>): Promise<T> {
  return mailRecipients.run(action);
}

/** Called before the first test: a run that was killed can leave its locks behind. */
export async function releaseAll(): Promise<void> {
  await Promise.all([productGroups.release(), mailRecipients.release()]);
}
