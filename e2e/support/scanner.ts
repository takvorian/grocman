import type { Page } from '@playwright/test';

/**
 * A hand scanner: the page takes keys for a scan only if none comes more than 50 ms after the one before. Keys sent
 * one by one take longer now and then on a busy machine, so the browser gets all of them at once, where the focus is.
 *
 * This shows what becomes of a code that the page has recognised as a scan. It does not show that the timing of a real
 * scanner is recognised, that a field gets back what it had before the scan, or that the Enter at its end presses
 * nothing: keys made by a script type and press nothing anyway.
 */
export async function scan(page: Page, code: string): Promise<void> {
  await page.evaluate((keys) => {
    for (const key of keys) {
      (document.activeElement ?? document.body)
        .dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true }));
    }
  }, Array.from(code).concat('Enter'));
}
