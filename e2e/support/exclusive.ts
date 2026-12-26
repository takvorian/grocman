import { AsyncLocalStorage } from 'node:async_hooks';
import { mkdir, rm } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { expect } from '@playwright/test';

const LOCK = fileURLToPath(new URL('../.auth/product-groups.lock', import.meta.url));
/** Set for everything an action does while it holds the lock. */
const holding = new AsyncLocalStorage<true>();
const LONGEST_WAIT_MILLISECONDS = 60_000;

function isTaken(error: unknown): boolean {
  return error instanceof Error && 'code' in error && error.code === 'EEXIST';
}

/** Only one process can create the folder. */
async function take(): Promise<boolean> {
  try {
    await mkdir(LOCK);
    return true;
  } catch (error) {
    if (isTaken(error)) {
      return false;
    }
    throw error;
  }
}

/**
 * An order names every product group there is (W10.3): one that another test creates between reading and saving is
 * rightly refused (409 `ORDER_MISMATCH`). So whoever creates or orders product groups does it here, one test at a time.
 */
export async function withProductGroupsAlone<T>(action: () => Promise<T>): Promise<T> {
  if (holding.getStore() === true) {
    throw new Error('withProductGroupsAlone inside itself (also through masterData.productGroup) '
      + 'would wait for its own end');
  }
  await expect.poll(take, {
    message: 'another test is done with the product groups', timeout: LONGEST_WAIT_MILLISECONDS }).toBe(true);
  try {
    return await holding.run(true, action);
  } finally {
    await releaseProductGroups();
  }
}

/** Also called before the first test: a run that was killed can leave its lock behind. */
export async function releaseProductGroups(): Promise<void> {
  await rm(LOCK, { recursive: true, force: true });
}
