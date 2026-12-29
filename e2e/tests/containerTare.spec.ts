import type { Locator } from '@playwright/test';
import { Api } from '../support/api';
import type { App } from '../support/app';
import { EntryTable } from '../support/entryTable';
import { numberIn } from '../support/formats';
import { JournalPage } from '../support/journalPage';
import type { ContainerType, MasterData, NamedRecord, Unit } from '../support/masterData';
import type { Purchase, Stock } from '../support/stock';
import { StockPage } from '../support/stockPage';
import { expect, test } from '../support/test';
import { uniqueName } from '../support/unique';

const [BEFORE, AFTER, OWN] = [120, 135.5, 90];

interface TareUse {
  following: number;
  ownTare: number;
}

interface Prepared {
  type: ContainerType;
  product: NamedRecord;
  unit: Unit;
  shelf: NamedRecord;
}

/** The amounts tell the entries apart: with the tare of the type, with a tare of its own, without one. */
const [FOLLOWING, WITH_OWN, WITHOUT] = [2, 3, 4];

/** A container type, and a product with an entry of each kind in it. */
async function entriesIn(masterData: MasterData, stock: Stock): Promise<Prepared> {
  const [unit, shelf, type] = await Promise.all([masterData.unit('Portion', 'COUNT'), masterData.location('Shelf'),
    masterData.containerType('Tin', BEFORE)]);
  const product = await masterData.product(uniqueName('Soup'), unit);
  const purchase: Omit<Purchase, 'amount'> = { unit, location: shelf, containerType: type };
  await stock.purchase(product, { ...purchase, amount: FOLLOWING });
  await stock.purchase(product, { ...purchase, amount: WITH_OWN, tareWeight: OWN });
  await stock.purchase(product, { ...purchase, amount: WITHOUT, leaveEmpty: ['TARE_WEIGHT'] });
  return { type, product, unit, shelf };
}

/** The container type beside its list (W08.4), found as a user does. */
async function openType(app: App, { name }: NamedRecord): Promise<Locator> {
  await app.page.goto('/');
  await app.navigationLink('web.nav.locations').click();
  const types = app.page.getByRole('group', { name: app.t('web.locations.containerType.title'), exact: true });
  await app.field('web.locations.search', types).fill(name);
  await types.getByRole('link', { name, exact: true }).click();
  const panel = app.region('web.locations.containerType.heading', [name]);
  await expect(app.field('web.locations.containerType.tareWeight', panel)).toHaveValue(numberIn('de', BEFORE));
  return panel;
}

/** The table of stock entries (W06.6), read anew, shows the container type and these tares. */
async function expectTares(app: App, { type, product, unit, shelf }: Prepared, following: number): Promise<void> {
  const stockPage = new StockPage(app, 'de', product, unit);
  await app.page.goto('/');
  await stockPage.open();
  await stockPage.filterByLocation(shelf);
  const table = new EntryTable(app, 'de', stockPage);
  await table.open();
  const tares = [[FOLLOWING, numberIn('de', following)], [WITH_OWN, numberIn('de', OWN)], [WITHOUT, '']] as const;
  await table.expectEntries(tares.map(([amount]) => ({ amount, location: shelf })));
  for (const [amount, tare] of tares) {
    const entry = { amount, location: shelf };
    await expect(await table.cell(entry, 'containerType')).toHaveText(type.name);
    await expect(await table.cell(entry, 'tareWeight')).toHaveText(tare);
  }
}

test('Q-QA-5 W08.4 W06.6 W21.2 FM-CT-1 FM-CT-2 D76: a changed tare goes into the entries that have it when the user '
  + 'says so, never into those with a tare of their own or none, and is no booking', async ({
  administrator, app, masterData, page, stock, users,
}) => {
  await users.signedIn({ permissions: ['MASTERDATA_READ', 'MASTERDATA_WRITE', 'STOCK_READ', 'STOCK_BOOK',
    'JOURNAL_READ'], language: 'de' });
  const german = app.in('de');
  const { t } = german;
  const prepared = await entriesIn(masterData, stock);
  const { type, product } = prepared;
  await expectTares(german, prepared, BEFORE);
  const panel = await openType(german, type);

  await test.step('saving asks first, and says how many entries follow and how many keep theirs', async () => {
    await german.field('web.locations.containerType.tareWeight', panel).fill(numberIn('de', AFTER));
    await german.button('web.form.save', panel).click();
    const question = page.getByRole('alertdialog', { name: t('web.locations.tare.title'), exact: true });
    const { following, ownTare } = await administrator.get<TareUse>(`/container-types/${type.id}/tare-use`);
    expect([following, ownTare]).toEqual([1, 2]);
    for (const line of [t('web.locations.tare.change', [numberIn('de', BEFORE), numberIn('de', AFTER)]),
      t('web.locations.tare.following', [following]), t('web.locations.tare.own', [ownTare])]) {
      await expect(question.getByText(line, { exact: true })).toBeVisible();
    }
    expect(await administrator.get(`/container-types/${type.id}`)).toMatchObject({ tareWeight: BEFORE });
    await german.button('web.locations.tare.follow', question).click();
    await expect(question).toBeHidden();
    await expect.poll(() => administrator.get(`/container-types/${type.id}`)).toMatchObject({ tareWeight: AFTER });
  });

  await test.step('only the entry that had the tare of the type has the new one (FM-CT-2, W06.6)', async () => {
    await expectTares(german, prepared, AFTER);
  });

  await test.step('the journal holds the purchases and nothing else (W21.2)', async () => {
    await page.goto(`/products/${product.id}?tab=journal`);
    await page.getByRole('link', { name: t('web.products.journal.open'), exact: true }).click();
    await expect(page).toHaveURL(`/journal?productId=${product.id}`);
    const journal = new JournalPage(german, 'de');
    await expect(journal.rows('PURCHASE', product)).toHaveCount(3);
    await journal.expectNumber(3);
  });
});

test('Q-QA-5 W08.4 W06.6 D76: a user who may not book is told that the entries keep their tare, and is not '
  + 'asked', async ({
  administrator, app, masterData, page, stock, users,
}) => {
  await users.signedIn({ permissions: ['MASTERDATA_READ', 'MASTERDATA_WRITE', 'STOCK_READ'], language: 'de' });
  const german = app.in('de');
  const prepared = await entriesIn(masterData, stock);
  const { type } = prepared;
  const panel = await openType(german, type);
  const tare = german.field('web.locations.containerType.tareWeight', panel);
  await expect(tare).toHaveAccessibleDescription(german.t('web.locations.containerType.tareHint'));
  await tare.fill(numberIn('de', AFTER));
  await german.button('web.form.save', panel).click();
  await expect.poll(() => administrator.get(`/container-types/${type.id}`)).toMatchObject({ tareWeight: AFTER });
  await expect(page.getByRole('alertdialog')).toHaveCount(0);

  await test.step('nor does the server let the entries follow for this user (403)', async () => {
    const { version, name } = await administrator.get<ContainerType>(`/container-types/${type.id}`);
    const refused = await new Api(page.request).send('PUT', `/container-types/${type.id}`,
      { name, version, active: true, tareWeight: BEFORE, stockEntriesFollow: true });
    expect(refused.status()).toBe(403);
    expect(await administrator.get(`/container-types/${type.id}`)).toMatchObject({ tareWeight: AFTER });
  });

  await test.step('another user, who may open the table of entries, finds every tare as it was (W06.6)', async () => {
    await users.signedIn({ permissions: ['STOCK_READ', 'STOCK_BOOK'], language: 'de' });
    await expectTares(german, prepared, BEFORE);
  });
});
