import { GROCY_KEY } from '../support/grocy';
import { leaveTimeForImports, withImportsAlone } from '../support/exclusive';
import { Household, type ImportScope, type Situation } from '../support/household';
import { ImportPage } from '../support/importPage';
import { expect, test } from '../support/test';
import { uniqueMark } from '../support/unique';

/** What the test itself may take, besides waiting for the imports of others. */
const OWN_TIME_MILLISECONDS = 120_000;

test.beforeEach(() => { leaveTimeForImports(OWN_TIME_MILLISECONDS); });

/**
 * The stand-in has a household of its own behind every address, so no second server is needed: for GrocMan another
 * path is another Grocy like another host.
 */
test('Q-QA-5 FM-IMP-1 D84 W26.2 W26.3: the warning about another address stays until the master data were imported '
  + 'from there', async ({ app, grocy, page, t, users }) => {
  await users.signedIn({ permissions: ['SETTINGS_ADMIN', 'MASTERDATA_READ'] });
  const mark = uniqueMark();
  // The pictures of the second one are there; those of the first one are not.
  const [known, other] = [Household.of(mark, 'later'), Household.of(mark)];
  const changed = t('server.import.message.SOURCE_ADDRESS_CHANGED', [other.address, known.address]);
  const mixed = t('server.import.message.SOURCE_ADDRESSES_MIXED', [other.address]);

  async function situation(scopes: readonly ImportScope[]): Promise<Situation> {
    return { behaviour: 'UPDATE', scopes, ...await grocy.before() };
  }

  await withImportsAlone(async () => {
    await grocy.import(known, await situation(['MASTER_DATA']));
    const importPage = await ImportPage.open(app, grocy);
    await importPage.choose('UPDATE', ['PICTURES']);
    await importPage.readPreview(known, await situation(['PICTURES']));
    await expect(page.getByText(changed)).toBeHidden();

    await test.step('the pictures alone from another address: the preview warns, and so does the run', async () => {
      await importPage.connect(other.address, GROCY_KEY);
      const now = await situation(['PICTURES']);
      await importPage.readPreview(other, now);
      await expect(page.getByText(changed)).toBeVisible();
      const run = await importPage.start(other, now);
      expect((await grocy.messages(run.id)).map(({ text }) => text)).toContain(changed);
    });

    await test.step('after it the warning holds at both addresses', async () => {
      for (const household of [other, known]) {
        await importPage.connect(household.address, GROCY_KEY);
        await importPage.readPreview(household, await situation(['PICTURES']));
        await expect(page.getByText(mixed)).toBeVisible();
      }
    });

    await test.step('an import with the master data ends it', async () => {
      await grocy.import(known, await situation(['MASTER_DATA']));
      await importPage.readPreview(known, await situation(['PICTURES']));
      await expect(page.getByText(mixed)).toBeHidden();
    });
  });
});
