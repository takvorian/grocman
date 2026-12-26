import { mkdir, rm } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { expect } from '@playwright/test';

const LOCK = fileURLToPath(new URL('../.auth/product-groups.lock', import.meta.url));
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
  await expect.poll(take, { message: 'another test is done with the product groups', timeout: LONGEST_WAIT_MILLISECONDS }).toBe(true);
  try {
    return await action();
  } finally {
    await rm(LOCK, { recursive: true });
  }
}

/** A run that was killed can leave its lock behind; called before the first test. */
export async function releaseProductGroups(): Promise<void> {
  await rm(LOCK, { recursive: true, force: true });
}
