import { IMPORT_WAITS_MILLISECONDS, withImportsAlone } from '../support/exclusive';
import { QUICK_AMOUNT_IN_GROCY } from '../grocy/household';
import { GROCY_KEY } from '../support/grocy';
import { goneIn, Household, ownRecords, valuesOf, type ImportedProduct, type Situation } from '../support/household';
import { expectCounted, ImportPage } from '../support/importPage';
import { expect, test } from '../support/test';
import { uniqueMark } from '../support/unique';

/** What the test itself may take, besides waiting for the imports of others. */
const OWN_TIME_MILLISECONDS = 120_000;
const QUICK_AMOUNT_OF_USER = 7;
const QUICK_AMOUNT_BEFORE = 3;

test.describe.configure({ timeout: OWN_TIME_MILLISECONDS + IMPORT_WAITS_MILLISECONDS });

test('Q-QA-5 W26.2 W26.4 FM-IMP-1 FM-IMP-3 FM-IMP-5 D84: another import after Grocy and GrocMan have both '
  + 'changed', async ({
  administrator, app, grocy, masterData, page, t, users,
}) => {
  const user = await users.signedIn({ permissions: ['SETTINGS_ADMIN', 'MASTERDATA_READ'] });
  const mark = uniqueMark();
  const [first, later] = [Household.of(mark), Household.of(mark, 'later')];
  const { renamed, steady, known, gone, added } = ownRecords(mark);
  const jar = await masterData.unit('Jar', 'COUNT');
  await masterData.product(known.name, jar, { quickConsumeAmount: QUICK_AMOUNT_BEFORE });

  /** The products of this test, each name once, with its quick consume amount. */
  async function expectProducts(expected: Record<string, number>): Promise<void> {
    const found = (await administrator.getAll<ImportedProduct>('/products', { q: mark }))
      .filter(({ name }) => name.endsWith(mark));
    expect(found.map(({ name, quickConsumeAmount }) => [name, quickConsumeAmount]).toSorted())
      .toEqual(Object.entries(expected).toSorted());
    const own = found.find(({ name }) => name === known.name);
    // What GrocMan had before keeps its own unit and all the rest that Grocy knows otherwise.
    expect(own).toMatchObject({ stockUnit: { name: jar.name } });
    expect(own).not.toHaveProperty('purchaseUnit');
  }
  const recognised = [known.name];

  await withImportsAlone(async () => {
    const goneBefore = await test.step('import the household as it is at first', async () => {
      const present = await grocy.present();
      const { preview, run } = await grocy.import(first);
      for (const { stages } of [preview, run]) {
        expectCounted(stages, first.counts({ behaviour: 'UPDATE', present, recognised }));
      }
      await expectProducts({ [renamed.name]: QUICK_AMOUNT_IN_GROCY, [steady.name]: QUICK_AMOUNT_IN_GROCY,
        [known.name]: QUICK_AMOUNT_BEFORE, [gone.name]: QUICK_AMOUNT_IN_GROCY });
      const { id } = (await administrator.getAll<ImportedProduct>('/products', { q: mark }))
        .find(({ name }) => name === steady.name) ?? { id: 0 };
      await masterData.change({ id, name: steady.name }, { quickConsumeAmount: QUICK_AMOUNT_OF_USER });
      return goneIn(preview.hints);
    });

    // The product deleted in Grocy.
    const goneNow = goneBefore + 1;

    const importPage = await ImportPage.open(app, grocy);

    await test.step('"leave as they are" adds what is new and changes nothing (W26.2)', async () => {
      await importPage.connect(later.address, GROCY_KEY);
      await importPage.choose('SKIP');
      const situation: Situation = { behaviour: 'SKIP', present: await grocy.present(), recognised,
        changed: [renamed.laterName], addressChanged: true, gone: goneNow };
      await importPage.readPreview(later, situation);
      await importPage.start(later, situation);
      await expectProducts({ [renamed.name]: QUICK_AMOUNT_IN_GROCY, [steady.name]: QUICK_AMOUNT_OF_USER,
        [known.name]: QUICK_AMOUNT_BEFORE, [gone.name]: QUICK_AMOUNT_IN_GROCY, [added.name]: QUICK_AMOUNT_IN_GROCY });
    });

    await test.step('"update" takes the new name and the values of Grocy, and creates nothing twice', async () => {
      await importPage.choose('UPDATE');
      const situation: Situation = { behaviour: 'UPDATE', present: await grocy.present(), recognised,
        changed: [renamed.laterName, steady.name], gone: goneNow };
      await importPage.readPreview(later, situation);
      await importPage.start(later, situation);
      await expectProducts({ [renamed.laterName]: QUICK_AMOUNT_IN_GROCY, [steady.name]: QUICK_AMOUNT_IN_GROCY,
        [known.name]: QUICK_AMOUNT_BEFORE, [gone.name]: QUICK_AMOUNT_IN_GROCY, [added.name]: QUICK_AMOUNT_IN_GROCY });
      const values = (await administrator.getAll<ImportedProduct>('/products', { q: mark })).map(valuesOf);
      expect(values).toContainEqual(later.product(renamed.id));
      expect(values).toContainEqual(later.product(added.id));
    });
  });

  await test.step('the list of the products names each of them once (W04)', async () => {
    await app.navigationLink('web.nav.products').click();
    await expect(app.heading(t('web.products.title'))).toBeVisible();
    await app.field('web.products.search').fill(mark);
    const names = [gone.name, steady.name, renamed.laterName, added.name, known.name];
    await expect(page.getByRole('rowheader')).toHaveText(names);
  });

  await test.step('both imports are in the log under the name of the user (W26.4, FM-IMP-5)', async () => {
    await page.goto('/settings/system/imports');
    const rows = page.getByRole('row').filter({ hasText: user.displayName });
    await expect(rows).toHaveCount(2);
    for (const [index, behaviour] of ['UPDATE', 'SKIP'].entries()) {
      await expect(rows.nth(index).getByRole('cell',
        { name: t(`common.enum.ImportBehaviour.${behaviour}`), exact: true })).toBeVisible();
      await expect(rows.nth(index).getByRole('cell', { name: later.address, exact: true })).toBeVisible();
    }
  });
});
