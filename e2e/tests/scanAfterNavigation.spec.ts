import { scan } from '../support/scanner';
import { expect, test } from '../support/test';
import { uniqueBarcode, uniqueName } from '../support/unique';

/**
 * A scan right after a click in the navigation, before the page has been touched: the focus is still on the entry of
 * the navigation, and it is there that the keys arrive. What a simulated scan does not show is said in
 * support/scanner.ts: neither the timing of a real scanner, nor that its Enter does not press the entry again. That is
 * tested in `web/` (`scannerInput.spec.ts`).
 */
test('Q-QA-5 W27.1 W04.4 D88: a page takes a scan right after it was opened from the navigation, or says that it does '
  + 'not', async ({ app, masterData, page, t, users }) => {
  await users.signedIn({ permissions: ['MASTERDATA_READ'] });
  const product = await masterData.product(uniqueName('Cocoa'), await masterData.unit('Bag', 'COUNT'));
  const code = uniqueBarcode();
  await masterData.barcode(product, code);
  const notUsed = page.getByText(t('web.login.scanNotUsed'));
  await page.goto('/');

  await test.step('the labels take it: the product is in the print list (W27.1)', async () => {
    const entry = app.navigationLink('web.nav.labels');
    await entry.click();
    await expect(app.heading(t('web.labels.title'))).toBeVisible();
    const address = page.url();
    await scan(page, code);
    await expect(page.getByText(t('web.labels.add.added', [product.name, 1]))).toBeVisible();
    await expect(app.region('web.labels.list.title').getByRole('row').filter({ hasText: product.name }))
      .toHaveCount(1);
    await expect(notUsed).toBeHidden();
    expect(page.url()).toBe(address);
  });

  await test.step('the units take none: the page says so, never the code, and nothing is pressed (D88)', async () => {
    const entry = app.navigationLink('web.nav.units');
    await entry.click();
    await expect(app.heading(t('web.nav.units'))).toBeVisible();
    await expect(entry).toBeFocused();
    const address = page.url();
    await scan(page, code);
    await expect(notUsed).toBeVisible();
    await expect(page.getByText(code)).toHaveCount(0);
    await expect(entry).toBeFocused();
    expect(page.url()).toBe(address);
  });
});
