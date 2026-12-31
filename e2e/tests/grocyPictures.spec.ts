import { leaveTimeForImports, withImportsAlone } from '../support/exclusive';
import { Household, ownRecords, type ImportedProduct, type Situation } from '../support/household';
import { ImportPage } from '../support/importPage';
import { ProductPage } from '../support/productPage';
import { expect, test } from '../support/test';
import { uniqueMark } from '../support/unique';

/** What the test itself may take, besides waiting for the imports of others. */
const OWN_TIME_MILLISECONDS = 120_000;
/** A picture of one pixel, made for this test. */
const PIXEL = 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8DwHwAFBQIAX8jx0gAAAABJRU5ErkJggg==';

test.beforeEach(() => { leaveTimeForImports(OWN_TIME_MILLISECONDS); });

test('Q-QA-5 FM-IMP-3 FM-IMP-5 FM-P-9 W26.2 W26.4 W04.2: the pictures of the products come from Grocy once, and one of '
  + 'the user stays', async ({ administrator, app, grocy, page, t, users }) => {
  await users.signedIn({ permissions: ['SETTINGS_ADMIN', 'MASTERDATA_READ', 'MASTERDATA_WRITE'] });
  const mark = uniqueMark();
  // Later the files of all pictures are gone from Grocy: an import that fetches one says that it is not there.
  const [first, later] = [Household.of(mark), Household.of(mark, 'later')];
  const { steady, known } = ownRecords(mark);
  const productPage = new ProductPage(app, 'en');
  const picture = t('web.products.picture.alt', [steady.name]);

  /** The file of the picture of the product in GrocMan. */
  async function file(): Promise<number | undefined> {
    return (await administrator.getAll<ImportedProduct>('/products', { q: mark }))
      .find(({ name }) => name === steady.name)?.pictureFileId;
  }

  async function situation(): Promise<Situation> {
    return { behaviour: 'UPDATE', scopes: ['PICTURES'], ...await grocy.before() };
  }

  await withImportsAlone(async () => {
    await grocy.import(first, { behaviour: 'UPDATE', ...await grocy.before() });
    const importPage = await ImportPage.open(app, grocy);

    await test.step('an import of the pictures alone brings them, and names the one Grocy does not have', async () => {
      await importPage.choose('UPDATE', ['PICTURES']);
      const now = await situation();
      await importPage.readPreview(first, now);
      const run = await importPage.start(first, now);
      const [missing] = (await grocy.messages(run.id)).filter(({ code }) => code === 'PICTURE_NOT_FOUND');
      expect(missing).toMatchObject({ recordName: known.name });
      await page.goto(`/settings/system/imports/${run.id}`);
      await expect(app.region('web.import.messages.title').getByRole('row').filter({ hasText: known.name })
        .getByRole('cell', { name: t('server.import.message.PICTURE_NOT_FOUND'), exact: true })).toBeVisible();
      await productPage.open(steady);
      await app.expectPicture(picture);
      await productPage.open(known);
      await expect(page.getByText(t('web.products.picture.none'))).toBeVisible();
    });

    const imported = await file();
    expect(imported).toBeDefined();

    await test.step('another import fetches none of them again and changes nothing', async () => {
      await grocy.import(later, await situation());
      expect(await file()).toBe(imported);
    });

    await test.step('the user chooses another picture (W04.2)', async () => {
      await productPage.open(steady);
      await page.getByLabel(t('web.products.picture.replace'), { exact: true })
        .setInputFiles({ name: `${mark}.png`, mimeType: 'image/png', buffer: Buffer.from(PIXEL, 'base64') });
      await expect.poll(file, { message: 'the product has another picture' }).not.toBe(imported);
      await app.expectPicture(picture);
    });

    await test.step('an import leaves it as it is, and says so', async () => {
      const chosen = await file();
      const { run } = await grocy.import(first, { ...await situation(), picturesOfUser: [steady.name] });
      expect((await grocy.messages(run.id)).map(({ code }) => code)).toContain('PICTURE_OF_USER');
      expect(await file()).toBe(chosen);
      await productPage.open(steady);
      await app.expectPicture(picture);
    });
  });
});
