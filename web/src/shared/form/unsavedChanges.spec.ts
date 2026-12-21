import { describe, expect, it } from 'vitest';
import { openConfirmation } from '@/shared/composables/confirmation';
import { setUpApp } from '@/test/app';
import { confirmLeave, trackUnsavedChanges } from './unsavedChanges';

describe('the question about unsaved changes (W00.7)', () => {
  it('W00.7: leaving waits for running saves; a saved change asks nothing, a refused one asks honestly', async () => {
    setUpApp();
    let changed = true;
    let finish: () => void = () => undefined;
    const running = new Promise<void>((resolve) => {
      finish = resolve;
    });
    const remove = trackUnsavedChanges(() => changed, () => running);
    let decided: boolean | undefined;
    const leaving = confirmLeave().then((result) => {
      decided = result;
    });
    await Promise.resolve();
    expect(openConfirmation().value).toBeNull(); // nothing asked while the save runs
    changed = false; // the save succeeded
    finish();
    await leaving;
    expect(decided).toBe(true);
    expect(openConfirmation().value).toBeNull();

    changed = true; // a save that was refused: the change is still unsaved
    const asking = confirmLeave();
    await expect.poll(() => openConfirmation().value).not.toBeNull();
    openConfirmation().value?.answer(false);
    expect(await asking).toBe(false);
    remove();
    expect(await confirmLeave()).toBe(true);
  });

  it('W00.7: a tracker without a settle is asked about at once, as before', async () => {
    setUpApp();
    const remove = trackUnsavedChanges(() => true);
    const asking = confirmLeave();
    await expect.poll(() => openConfirmation().value).not.toBeNull();
    openConfirmation().value?.answer(true);
    expect(await asking).toBe(true);
    remove();
  });
});
